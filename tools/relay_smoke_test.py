"""Single disposable room; test relay delivery, not Android audio playback."""
import asyncio
import gzip
import json
import time
import uuid
import urllib.request

import websockets
from google.protobuf.json_format import MessageToDict, ParseDict
import listentogether_pb2 as pb

TYPES = {
    "create_room": "CreateRoomPayload", "join_room": "JoinRoomPayload",
    "approve_join": "ApproveJoinPayload", "update_room_settings": "UpdateRoomSettingsPayload",
    "playback_action": "PlaybackActionPayload", "buffer_ready": "BufferReadyPayload",
    "room_created": "RoomCreatedPayload", "join_request": "JoinRequestPayload",
    "join_approved": "JoinApprovedPayload", "user_joined": "UserJoinedPayload",
    "room_settings_changed": "UpdateRoomSettingsPayload", "sync_playback": "PlaybackActionPayload",
    "buffer_wait": "BufferWaitPayload", "buffer_complete": "BufferCompletePayload",
    "error": "ErrorPayload", "sync_state": "SyncStatePayload",
}

class Client:
    def __init__(self, socket, role):
        self.socket, self.role, self.proto = socket, role, False

    async def send(self, kind, payload=None):
        print(f"{self.role} SEND {kind} {((payload or {}).get('action', ''))}", flush=True)
        if self.proto:
            raw = b""
            if payload is not None:
                msg = ParseDict(payload, getattr(pb, TYPES[kind])())
                raw = msg.SerializeToString()
            data = pb.Envelope(type=kind, payload=raw).SerializeToString()
        else:
            data = json.dumps({"type": kind, **({"payload": payload} if payload is not None else {})}, separators=(",", ":"))
        await self.socket.send(data)

    async def receive(self):
        raw = await self.socket.recv()
        if isinstance(raw, str):
            raw = raw.encode()
        if raw.startswith(b"{"):
            message = json.loads(raw)
            kind, payload = message["type"], message.get("payload") or {}
        else:
            self.proto = True
            env = pb.Envelope.FromString(raw)
            kind = env.type
            body = gzip.decompress(env.payload) if env.compressed else env.payload
            payload = {}
            if kind in TYPES:
                obj = getattr(pb, TYPES[kind]).FromString(body)
                payload = MessageToDict(obj, preserving_proto_field_name=True)
        print(f"{self.role} RECV {kind} {payload.get('action', '')}", flush=True)
        if kind == "error":
            raise RuntimeError(f"{self.role}: relay error {payload.get('code')}: {payload.get('message')}")
        return kind, payload

    async def expect(self, kind, predicate=lambda p: True, timeout=12):
        async with asyncio.timeout(timeout):
            while True:
                got, payload = await self.receive()
                if got == kind and predicate(payload):
                    return payload

async def main():
    with urllib.request.urlopen("https://raw.githubusercontent.com/EchoMusicApp/Echo-Music/refs/heads/main/app/server.json", timeout=10) as response:
        url = json.load(response)["serverUrl"]
    print("Testing configured relay:", url, flush=True)
    tag = uuid.uuid4().hex[:8]
    async with websockets.connect(url, open_timeout=15) as hs, websockets.connect(url, open_timeout=15) as gs:
        host, guest = Client(hs, "host"), Client(gs, "guest")
        await host.send("create_room", {"username": "MeloUs-CI-H-" + tag})
        created = await host.expect("room_created")
        await host.send("update_room_settings", {"allow_participant_control": True})
        await guest.send("join_room", {"room_code": created["room_code"], "username": "MeloUs-CI-G-" + tag})
        request = await host.expect("join_request")
        await host.send("approve_join", {"user_id": request["user_id"]})
        approved = await guest.expect("join_approved")
        print("Guest permission on join:", approved.get("state", {}).get("allow_participant_control", False), flush=True)
        await host.send("update_room_settings", {"allow_participant_control": True})
        track = {"id": "MeloUs-CI-" + tag, "title": "CI test metadata", "artist": "CI", "duration": 180000}
        await host.send("playback_action", {"action": "change_track", "track_info": track, "queue": [track]})
        await guest.expect("sync_playback", lambda p: p.get("action") == "change_track")
        await host.send("buffer_ready", {"track_id": track["id"]})
        await guest.send("buffer_ready", {"track_id": track["id"]})
        for sender, recipient, action, pos in [(host, guest, "play", 1200), (guest, host, "pause", 2300), (guest, host, "play", 3400), (guest, host, "seek", 12500), (host, guest, "pause", 13000)]:
            await sender.send("playback_action", {"action": action, "position": pos})
            receive_task = asyncio.create_task(recipient.expect("sync_playback", lambda p: p.get("action") == action and int(p.get("position", -1)) == pos))
            async def watch_sender():
                while True:
                    await sender.receive()
            sender_task = asyncio.create_task(watch_sender())
            try:
                finished, _ = await asyncio.wait({receive_task, sender_task}, return_when=asyncio.FIRST_COMPLETED)
                for task in finished:
                    task.result()
            finally:
                for task in (receive_task, sender_task):
                    if not task.done():
                        task.cancel()
                await asyncio.gather(receive_task, sender_task, return_exceptions=True)
            print(f"PASS {sender.role} -> {recipient.role}: {action}", flush=True)
        await guest.send("leave_room")
        await host.send("leave_room")
    print("PASS two-way relay protocol; Android playback still requires device tests.", flush=True)

if __name__ == "__main__":
    asyncio.run(main())
