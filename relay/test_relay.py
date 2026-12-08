import asyncio
import json
import unittest
from websockets.asyncio.client import connect
from websockets.asyncio.server import serve
import relay

async def send(ws, kind, payload=None):
    await ws.send(json.dumps({"type":kind,"payload":payload}).encode())

async def expect(ws, kind, action=None):
    async with asyncio.timeout(3):
        while True:
            m=json.loads(await ws.recv())
            if m["type"]==kind and (action is None or m["payload"].get("action")==action):
                return m["payload"]
            if m["type"]=="error" and kind!="error":
                raise AssertionError(m)

class RelayTest(unittest.IsolatedAsyncioTestCase):
    async def test_two_way(self):
        async with serve(relay.handle, "127.0.0.1", 0) as server:
            url=f"ws://127.0.0.1:{server.sockets[0].getsockname()[1]}"
            async with connect(url) as h, connect(url) as g, connect(url) as stranger:
                await send(h,"create_room",{"username":"Host"})
                room=await expect(h,"room_created")
                await send(g,"join_room",{"room_code":room["room_code"],"username":"Guest"})
                req=await expect(h,"join_request")
                await send(g,"playback_action",{"action":"play"})
                self.assertEqual((await expect(g,"error"))["code"],"not_in_room")
                await send(h,"approve_join",{"user_id":req["user_id"]})
                guest=await expect(g,"join_approved")
                self.assertTrue(guest["state"]["allow_participant_control"])
                await send(h,"update_room_settings",{"allow_participant_control":False})
                self.assertTrue((await expect(g,"room_settings_changed"))["allow_participant_control"])
                track={"id":"a","title":"Track A","artist":"Test","duration":180000}
                for a,b in [(h,g),(g,h)]:
                    await send(a,"playback_action",{"action":"change_track","track_info":track,"queue":[track]})
                    self.assertEqual((await expect(b,"sync_playback","change_track"))["track_info"],track)
                    for action,pos in [("play",100),("pause",500),("seek",12000)]:
                        await send(a,"playback_action",{"action":action,"position":pos})
                        self.assertEqual((await expect(b,"sync_playback",action))["position"],pos)
                await send(stranger,"playback_action",{"action":"pause"})
                self.assertEqual((await expect(stranger,"error"))["code"],"not_in_room")
                await send(g,"chat",{"message":"hello"})
                self.assertEqual((await expect(h,"chat"))["message"],"hello")
                await g.close()
                async with connect(url) as g2:
                    await send(g2,"reconnect",{"session_token":guest["session_token"]})
                    state=(await expect(g2,"reconnected"))["state"]
                    self.assertTrue(state["allow_participant_control"])
                    self.assertEqual(state["position"],12000)
                    await send(g2,"playback_action",{"action":"play","position":12000})
                    self.assertEqual((await expect(h,"sync_playback","play"))["position"],12000)
                    await send(g2,"leave_room")
                await send(h,"leave_room")

    async def test_exact_track_changes_and_reconnect(self):
        async with serve(relay.handle, "127.0.0.1", 0) as server:
            url=f"ws://127.0.0.1:{server.sockets[0].getsockname()[1]}"
            async with connect(url) as host, connect(url) as guest:
                await send(host,"create_room",{"username":"Host"})
                room=await expect(host,"room_created")
                await send(guest,"join_room",{"room_code":room["room_code"],"username":"Guest"})
                request=await expect(host,"join_request")
                await send(host,"approve_join",{"user_id":request["user_id"]})
                joined=await expect(guest,"join_approved")
                tracks=[{"id":i,"title":"Track "+i,"artist":"Test","duration":180000} for i in ("a","b","c","d")]
                queue=[tracks[2],tracks[0],tracks[3],tracks[1]]
                # Absolute track identity wins over independent next/previous order.
                for sender,receiver,track in [(host,guest,tracks[0]),(host,guest,tracks[3]),
                    (guest,host,tracks[2]),(host,guest,tracks[1]),(host,guest,tracks[0])]:
                    await send(sender,"playback_action",{"action":"change_track","track_info":track,"queue":queue})
                    await send(sender,"playback_action",{"action":"play","position":0})
                    received=await expect(receiver,"sync_playback","change_track")
                    self.assertEqual(received["track_info"]["id"],track["id"])
                    self.assertEqual([t["id"] for t in received["queue"]],[t["id"] for t in queue])
                    self.assertEqual((await expect(receiver,"sync_playback","play"))["position"],0)
                    await send(receiver,"buffer_ready",{"track_id":track["id"]})
                    self.assertEqual((await expect(receiver,"buffer_complete"))["track_id"],track["id"])
                    await send(receiver,"request_sync")
                    sync=await expect(receiver,"sync_state")
                    self.assertEqual(sync["current_track"]["id"],track["id"])
                    self.assertTrue(sync["is_playing"])
                await send(host,"playback_action",{"action":"change_track","track_info":tracks[3],"queue":queue})
                await send(host,"playback_action",{"action":"pause","position":9876})
                await expect(guest,"sync_playback","change_track")
                await expect(guest,"sync_playback","pause")
                await guest.close()
                async with connect(url) as reconnected:
                    await send(reconnected,"reconnect",{"session_token":joined["session_token"]})
                    state=(await expect(reconnected,"reconnected"))["state"]
                    self.assertEqual(state["current_track"]["id"],"d")
                    self.assertFalse(state["is_playing"])
                    self.assertEqual(state["position"],9876)
                    self.assertEqual([t["id"] for t in state["queue"]],["c","a","d","b"])
                    await send(reconnected,"leave_room")
                await send(host,"leave_room")

if __name__ == "__main__":
    unittest.main()
