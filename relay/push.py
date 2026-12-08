"""Optional free-tier FCM dispatcher. Never accepts message content or recipient from clients."""
import asyncio
import json
import os
import time
from collections import OrderedDict
from datetime import datetime, timezone

PROJECT = "melous-68f73"
PACKAGE = "echo.music.iad1tya.debug"
LIMIT = asyncio.Semaphore(4)
RECENT = OrderedDict()
APP = None

def safe_id(value, maximum):
    return isinstance(value, str) and 0 < len(value) <= maximum and "/" not in value

def target_for(thread, message, sender, thread_id, message_id):
    members = thread.get("members")
    if not isinstance(members, list) or len(members) != 2 or not all(safe_id(x,128) for x in members):
        return None
    if members[0] == members[1] or "_".join(members) != thread_id or sender not in members:
        return None
    if message.get("sender") != sender or not safe_id(message_id,128):
        return None
    recipient = next(x for x in members if x != sender)
    return recipient, {"kind":"melous_private_message","account":recipient,"thread":thread_id,
                       "message":message_id,"invitation":str(isinstance(message.get("roomCode"),str)).lower()}

def get_app():
    global APP
    import firebase_admin
    from firebase_admin import credentials
    if APP is None:
        key = json.loads(os.environ["MELOUS_FIREBASE_SERVICE_ACCOUNT"])
        if key.get("project_id") != PROJECT:
            raise ValueError("Wrong project")
        try:
            APP = firebase_admin.get_app("melous-push")
        except ValueError:
            APP = firebase_admin.initialize_app(credentials.Certificate(key), {"projectId":PROJECT}, name="melous-push")
    return APP

def dispatch(token, thread_id, message_id):
    from firebase_admin import auth, firestore, messaging
    app = get_app()
    claims = auth.verify_id_token(token, app=app, check_revoked=True)
    sender = claims.get("uid")
    if not safe_id(sender,128):
        return "denied"
    db = firestore.client(app=app)
    thread_ref = db.collection("threads").document(thread_id)
    thread = thread_ref.get().to_dict() or {}
    message = thread_ref.collection("messages").document(message_id).get().to_dict() or {}
    target = target_for(thread, message, sender, thread_id, message_id)
    if not target:
        return "denied"
    created = message.get("createdAt")
    if not isinstance(created, datetime) or not -300 <= (datetime.now(timezone.utc)-created).total_seconds() <= 600:
        return "denied"
    recipient, data = target
    for uid in (sender,recipient):
        deletion = db.collection("deletionRequests").document(uid).get()
        if deletion.exists and deletion.to_dict().get("status") != "pending":
            return "denied"
    if any(db.collection("privateUsers").document(a).collection("blocks").document(b).get().exists
           for a,b in ((sender,recipient),(recipient,sender))):
        return "denied"
    if not any((db.collection("friendships").document(a+"_"+b).get().to_dict() or {}).get("status")=="accepted"
               for a,b in ((sender,recipient),(recipient,sender))):
        return "denied"
    devices = db.collection("privateUsers").document(recipient).collection("pushDevices").order_by(
        "updatedAt", direction=firestore.Query.DESCENDING).limit(20).stream()
    tokens = []
    for snap in devices:
        d = snap.to_dict() or {}
        t, updated = d.get("token"), d.get("updatedAt")
        if isinstance(t,str) and 20<=len(t)<=4096 and isinstance(updated,datetime) and (datetime.now(timezone.utc)-updated).total_seconds() < 30*86400 and t not in tokens:
            tokens.append(t)
    if not tokens:
        return "sent"
    response = messaging.send_each_for_multicast(messaging.MulticastMessage(
        tokens=tokens, data=data, android=messaging.AndroidConfig(priority="high", restricted_package_name=PACKAGE)), app=app)
    # Retry transient errors; recipient-side deduplication prevents repeated alerts.
    if any(not r.success and not isinstance(r.exception, messaging.UnregisteredError) for r in response.responses):
        return "retry"
    return "sent"

async def handle_push(ws):
    if not os.environ.get("MELOUS_FIREBASE_SERVICE_ACCOUNT"):
        await ws.send(json.dumps({"status":"unavailable"}))
        return
    if LIMIT.locked():
        await ws.send(json.dumps({"status":"retry"}))
        return
    async with LIMIT:
        try:
            raw = await asyncio.wait_for(ws.recv(),10)
            if len(raw)>12000:
                return
            p = json.loads(raw)
            if not isinstance(p,dict):
                return
            token,thread_id,message_id = p.get("token"),p.get("thread"),p.get("message")
            if not isinstance(token,str) or not 20<=len(token)<=8192 or not safe_id(thread_id,257) or not safe_id(message_id,128):
                await ws.send(json.dumps({"status":"denied"}))
                return
            # Do not log credentials or message data. No global music relay lock is held.
            status = await asyncio.to_thread(dispatch,token,thread_id,message_id)
            await ws.send(json.dumps({"status":status}))
        except Exception:
            try:
                await ws.send(json.dumps({"status":"retry"}))
            except Exception:
                pass
