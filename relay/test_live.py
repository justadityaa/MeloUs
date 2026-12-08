import asyncio
import json
import unittest
import os
import urllib.request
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
        url = os.environ["MELOUS_LIVE_URL"]
        with urllib.request.urlopen("https://melous-relay.onrender.com/health", timeout=30) as res:
            self.assertEqual(res.status, 200)
            print("PASS live HTTPS health", flush=True)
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
            for a,b,direction in [(h,g,"host -> guest"),(g,h,"guest -> host")]:
                await send(a,"playback_action",{"action":"change_track","track_info":track,"queue":[track]})
                self.assertEqual((await expect(b,"sync_playback","change_track"))["track_info"],track)
                for action,pos in [("play",100),("pause",500),("seek",12000)]:
                    await send(a,"playback_action",{"action":action,"position":pos})
                    self.assertEqual((await expect(b,"sync_playback",action))["position"],pos)
                    print("PASS", direction, action, flush=True)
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

if __name__ == "__main__":
    unittest.main()
