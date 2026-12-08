# MeloUs relay prototype

Independent WebSocket JSON room relay for the existing Android client. Both approved participants may send playback actions. Host approval and moderation remain enforced. Audio is not hosted or proxied. Room data is in memory and expires after disconnection; a process restart loses rooms.

Run locally: `pip install -r requirements.txt`, then `python relay.py`. Test: `python -m unittest -v test_relay`. The service listens on PORT (default 7860); deploy one instance behind HTTPS/WSS using the included Dockerfile. No production endpoint is provisioned by this branch. Before switching Android defaults: configure a hosted WSS endpoint, expose the existing server selector, verify full Android protocol compatibility (including room code entry, buffering, skip, queue, reconnect, security and playback loops), run two-device tests. Production limits, logging, abuse protection, durability and monitoring need further review. Do not put credentials into the repo.

This prototype uses JSON binary or text input and JSON text output, with no protobuf negotiation. The Android client already starts in JSON. Original streaming services and app branding are unchanged.

## Render free beta deployment
Connect the GitHub repository and choose branch `feature/melous-relay`, Docker runtime, root directory `relay`, Free instance, health check `/health`. Use the service’s actual HTTPS hostname as `wss://<hostname>/ws` on both phones. Do not use a guessed hostname. Free hosting can sleep or restart, losing in-memory rooms. No paid resources required for initial beta if eligible. Verify health and live two-client relay before accepting the Android build.
