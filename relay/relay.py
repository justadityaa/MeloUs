"""MeloUs JSON WebSocket relay prototype. Run one process behind TLS."""
import asyncio
import json
import os
import secrets
import time
from websockets.asyncio.server import serve

ROOMS = {}
SESSIONS = {}
PENDING = {}
LOCK = asyncio.Lock()
TTL = 300
MAX_ROOMS = 200
MAX_MEMBERS = 8
MAX_QUEUE = 500
MAX_PENDING = 8

def now():
    return int(time.time() * 1000)

def user(name, ws):
    return {"id": secrets.token_hex(12), "token": secrets.token_urlsafe(32),
            "name": str(name).strip()[:48], "ws": ws, "room": None,
            "offline": None}

async def emit(ws, kind, payload=None):
    if ws is not None:
        try:
            await asyncio.wait_for(ws.send(json.dumps({"type": kind, "payload": payload},
                                                       separators=(",", ":"))), 2)
        except (Exception, asyncio.TimeoutError):
            pass

async def error(ws, code, message):
    await emit(ws, "error", {"code": code, "message": message})

def who(u):
    return {"user_id": u["id"], "username": u["name"]}

def state(room):
    pos = room["position"] + (max(0, now() - room["updated"]) if room["playing"] else 0)
    track = room["track"]
    if track and track.get("duration", 0) > 0:
        pos = min(pos, track["duration"])
    return {"room_code": room["code"], "host_id": room["host"],
            "users": [{**who(u), "is_host": u["id"] == room["host"],
                       "is_connected": u["ws"] is not None} for u in room["members"].values()],
            "current_track": track, "is_playing": room["playing"], "position": pos,
            "last_update": now(), "volume": room["volume"], "queue": room["queue"],
            "allow_participant_control": True}

async def broadcast(room, kind, payload, exclude=None):
    await asyncio.gather(*(emit(u["ws"], kind, payload) for u in room["members"].values()
                           if u["id"] != exclude and u["ws"] is not None))

async def remove(u):
    room = ROOMS.get(u["room"])
    SESSIONS.pop(u["token"], None)
    if not room or u["id"] not in room["members"]:
        return
    room["members"].pop(u["id"], None)
    room["ready"].discard(u["id"])
    u["room"] = None
    if not room["members"]:
        ROOMS.pop(room["code"], None)
        for k, pending in list(PENDING.items()):
            if pending["room"] == room["code"]:
                PENDING.pop(k, None)
                await emit(pending["ws"], "join_rejected", {"reason": "Room closed"})
        return
    await broadcast(room, "user_left", who(u))
    if room["host"] == u["id"]:
        new = next(iter(room["members"].values()))
        room["host"] = new["id"]
        await broadcast(room, "host_changed", {"new_host_id": new["id"], "new_host_name": new["name"]})
    await buffer_check(room)

async def buffer_check(room):
    if not room["track"]:
        return
    active = {u["id"] for u in room["members"].values() if u["ws"] is not None}
    waiting = active - room["ready"]
    if not waiting:
        await broadcast(room, "buffer_complete", {"track_id": room["track"]["id"]})
    else:
        await broadcast(room, "buffer_wait", {"track_id": room["track"]["id"], "waiting_for": list(waiting)})

def track_ok(t):
    return (isinstance(t, dict) and all(isinstance(t.get(k), str) and len(t[k]) <= 2048
            for k in ("id", "title", "artist")) and bool(t["id"])
            and type(t.get("duration")) is int and 0 <= t["duration"] <= 86400000)

async def playback(room, u, p):
    a = p.get("action")
    if a not in {"play","pause","seek","change_track","skip_next","skip_prev",
                 "sync_queue","queue_add","queue_remove","queue_clear","set_volume"}:
        return await error(u["ws"], "invalid_action", "Unsupported playback action")
    pos = p.get("position", state(room)["position"])
    if type(pos) is not int or not 0 <= pos <= 86400000:
        return await error(u["ws"], "invalid_action", "Invalid position")
    if "queue" in p and p["queue"] is not None:
        if not isinstance(p["queue"], list) or len(p["queue"]) > MAX_QUEUE or not all(map(track_ok, p["queue"])):
            return await error(u["ws"], "invalid_action", "Invalid queue")
    if a in {"change_track","queue_add"} and not track_ok(p.get("track_info")):
        return await error(u["ws"], "invalid_action", "Invalid track")
    if a == "set_volume":
        volume = p.get("volume")
        if type(volume) not in (int,float) or not 0 <= volume <= 1:
            return await error(u["ws"], "invalid_action", "Invalid volume")
    # Both approved host and guest are authorized; never echo commands to the sender.
    room["position"], room["updated"] = pos, now()
    if a == "play":
        room["playing"] = True
    elif a == "pause":
        room["playing"] = False
    elif a == "change_track":
        room["track"], room["playing"], room["position"] = p["track_info"], False, 0
        room["ready"] = {u["id"]}
        room["queue"] = p.get("queue") or [room["track"]]
    elif a == "sync_queue":
        room["queue"] = p.get("queue") or []
    elif a == "queue_add":
        if len(room["queue"]) >= MAX_QUEUE:
            return await error(u["ws"], "queue_full", "Queue limit reached")
        room["queue"].insert(0 if p.get("insert_next") else len(room["queue"]), p["track_info"])
    elif a == "queue_remove":
        room["queue"] = [t for t in room["queue"] if t["id"] != p.get("track_id")]
    elif a == "queue_clear":
        room["queue"] = []
    elif a == "set_volume":
        room["volume"] = volume
    elif a in ("skip_next", "skip_prev"):
        ids = [t["id"] for t in room["queue"]]
        current = (room["track"] or {}).get("id")
        if current in ids:
            idx = ids.index(current) + (1 if a == "skip_next" else -1)
            if 0 <= idx < len(ids):
                room["track"], room["position"], room["playing"] = room["queue"][idx], 0, True
                room["ready"] = {u["id"]}
    await broadcast(room, "sync_playback", {**p, "server_time": now()}, exclude=u["id"])

async def handle(ws):
    if getattr(getattr(ws, "request", None), "path", None) == "/push":
        from push import handle_push
        await handle_push(ws)
        return
    u = None
    rate = []
    try:
        async for raw in ws:
            async with LOCK:
                rate = [t for t in rate if time.monotonic() - t < 1]
                if len(rate) >= 40:
                    await error(ws, "rate_limit", "Too many messages")
                    continue
                rate.append(time.monotonic())
                try:
                    msg = json.loads(raw)
                    kind, p = msg["type"], msg.get("payload") or {}
                    if not isinstance(kind,str) or not isinstance(p,dict):
                        raise ValueError()
                except (ValueError, TypeError, KeyError, UnicodeError):
                    await error(ws, "invalid_message", "Expected JSON envelope")
                    continue
                room = ROOMS.get(u["room"]) if u else None
                if kind == "ping":
                    await emit(ws, "pong")
                elif kind == "create_room":
                    if room and u["id"] in room["members"]:
                        if room["host"] == u["id"]:
                            await emit(ws, "room_created", {"room_code": room["code"], **who(u), "session_token": u["token"]})
                        else:
                            await error(ws, "already_joined", "Leave current room first")
                        continue
                    if len(ROOMS) >= MAX_ROOMS:
                        await error(ws, "capacity", "Server capacity reached")
                        continue
                    u = user(p.get("username",""), ws)
                    if not u["name"]:
                        await error(ws, "invalid_username", "Enter a username")
                        continue
                    code = secrets.token_hex(4).upper()
                    while code in ROOMS:
                        code = secrets.token_hex(4).upper()
                    u["room"] = code
                    room = {"code": code, "host": u["id"], "members": {u["id"]: u}, "track": None,
                            "playing": False, "position": 0, "updated": now(), "queue": [],
                            "ready": set(), "volume": 1.0, "suggestions": {}}
                    ROOMS[code], SESSIONS[u["token"]] = room, u
                    await emit(ws, "room_created", {"room_code": code, **who(u), "session_token": u["token"]})
                elif kind == "join_room":
                    if room and u["id"] in room["members"]:
                        await emit(ws, "join_approved", {"room_code": room["code"], **who(u), "session_token": u["token"], "state": state(room)})
                        continue
                    target = ROOMS.get(str(p.get("room_code","")).upper())
                    if not target:
                        await emit(ws, "join_rejected", {"reason": "Room not found"})
                        continue
                    if u and u["id"] in PENDING:
                        continue
                    if len(target["members"]) >= MAX_MEMBERS or sum(x["room"] == target["code"] for x in PENDING.values()) >= MAX_PENDING:
                        await emit(ws, "join_rejected", {"reason": "Room full"})
                        continue
                    u = user(p.get("username",""), ws)
                    if not u["name"]:
                        await emit(ws, "join_rejected", {"reason": "Invalid username"})
                        continue
                    u["room"] = target["code"]
                    PENDING[u["id"]] = u
                    await emit(target["members"][target["host"]]["ws"], "join_request", who(u))
                elif kind == "reconnect":
                    if room and u["id"] in room["members"]:
                        await error(ws, "already_joined", "Already connected")
                        continue
                    token = p.get("session_token")
                    old = SESSIONS.get(token) if isinstance(token,str) else None
                    if not old or old["room"] not in ROOMS or (old["offline"] is not None and time.monotonic()-old["offline"] > TTL):
                        await error(ws, "session_not_found", "Session expired")
                        continue
                    previous = old["ws"]
                    old["ws"], old["offline"] = ws, None
                    u = old
                    if previous is not None and previous is not ws:
                        asyncio.create_task(previous.close(1000, "Reconnected"))
                    room = ROOMS[u["room"]]
                    await emit(ws, "reconnected", {"room_code": room["code"], **who(u),
                                                   "is_host": u["id"] == room["host"], "state": state(room)})
                    await broadcast(room, "user_reconnected", who(u), exclude=u["id"])
                elif not room or u["id"] not in room["members"] or u["ws"] is not ws:
                    await error(ws, "not_in_room", "Join and obtain approval first")
                elif kind == "leave_room":
                    await remove(u)
                    u = None
                elif kind == "playback_action":
                    await playback(room, u, p)
                elif kind == "request_sync":
                    await emit(ws, "sync_state", state(room))
                elif kind == "buffer_ready":
                    if room["track"] and p.get("track_id") == room["track"]["id"]:
                        room["ready"].add(u["id"])
                        await buffer_check(room)
                elif kind == "chat":
                    message = p.get("message")
                    if isinstance(message,str) and 0 < len(message) <= 2000:
                        await broadcast(room, "chat", {**who(u), "message": message, "timestamp": now()})
                elif kind == "suggest_track":
                    if track_ok(p.get("track_info")) and len(room["suggestions"]) < 100:
                        sid = secrets.token_hex(8)
                        suggestion = {"suggestion_id": sid, "from_user_id": u["id"], "from_username": u["name"], "track_info": p["track_info"]}
                        room["suggestions"][sid] = suggestion
                        await emit(room["members"][room["host"]]["ws"], "suggestion_received", suggestion)
                elif u["id"] != room["host"]:
                    await error(ws, "not_host", "Room administration requires host")
                elif kind in {"approve_join","reject_join"}:
                    target = PENDING.get(str(p.get("user_id")))
                    if not target or target["room"] != room["code"]:
                        continue
                    PENDING.pop(target["id"], None)
                    if kind == "reject_join" or len(room["members"]) >= MAX_MEMBERS:
                        await emit(target["ws"], "join_rejected", {"reason": str(p.get("reason") or "Not approved")[:200]})
                        continue
                    room["members"][target["id"]] = target
                    SESSIONS[target["token"]] = target
                    await emit(target["ws"], "join_approved", {"room_code": room["code"], **who(target),
                              "session_token": target["token"], "state": state(room)})
                    await broadcast(room, "user_joined", who(target), exclude=target["id"])
                elif kind == "update_room_settings":
                    await broadcast(room, "room_settings_changed", {"allow_participant_control": True})
                elif kind == "kick_user":
                    target = room["members"].get(str(p.get("user_id")))
                    if target and target is not u:
                        await emit(target["ws"], "kicked", {"reason": str(p.get("reason") or "Removed")[:200]})
                        await remove(target)
                elif kind == "transfer_host":
                    target = room["members"].get(str(p.get("new_host_id")))
                    if target and target["ws"] is not None:
                        room["host"] = target["id"]
                        await broadcast(room, "host_changed", {"new_host_id": target["id"], "new_host_name": target["name"]})
                elif kind in {"approve_suggestion","reject_suggestion"}:
                    sid = str(p.get("suggestion_id"))
                    suggestion = room["suggestions"].pop(sid, None)
                    if suggestion:
                        await broadcast(room, "suggestion_approved" if kind == "approve_suggestion" else "suggestion_rejected",
                                        {"suggestion_id": sid, "track_info": suggestion["track_info"], "reason": p.get("reason")})
                else:
                    await error(ws, "invalid_message", "Unknown command")
    finally:
        async with LOCK:
            if u and u["ws"] is ws:
                PENDING.pop(u["id"], None)
                room = ROOMS.get(u["room"])
                if room and u["id"] in room["members"]:
                    u["ws"], u["offline"] = None, time.monotonic()
                    await broadcast(room, "user_disconnected", who(u), exclude=u["id"])
                    await buffer_check(room)

async def reap():
    while True:
        await asyncio.sleep(15)
        async with LOCK:
            for u in list(SESSIONS.values()):
                if u["offline"] is not None and time.monotonic() - u["offline"] > TTL:
                    await remove(u)

async def health(connection, request):
    if request.path == "/health":
        return connection.respond(200, "MeloUs relay healthy\n")
    return None

async def main():
    async with serve(handle, "0.0.0.0", int(os.getenv("PORT", "7860")), max_size=262144, max_queue=16, process_request=health):
        await reap()

if __name__ == "__main__":
    asyncio.run(main())
