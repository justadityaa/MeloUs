# Shared playback regression test plan

Status: candidate, not yet verified. Use the same test APK on two Android devices, preferably on different networks, and authorized playable tracks. Record app version, server, network, room role, track IDs and timestamps. Do not publish private room codes or chat logs.

| Scenario | Expected result |
| --- | --- |
| Create a new room and join | Participant control enabled by default; both devices show same track. |
| Guest selects track B while host plays A | Both switch to B and converge on the same playback state. |
| Host selects track C | Both switch to C. |
| Guest pauses, then resumes | Both pause and resume. |
| Host pauses, then guest resumes | Both resume the same track. |
| Either listener seeks | Both converge to the requested position. |
| Rapid alternating track selection | Both converge on the latest server-accepted track; no obsolete track resumes. |
| Slow buffering on either device | Track and play state converge after buffering; no indefinite wait. |
| Guest reconnects after network loss | Guest adopts current room state with controls still enabled. |
| Host reconnects after guest changes track | Verify room state does not revert to an obsolete host track. |
| Lock screen or switch apps | Playback and room synchronization remain functional where supported. |
| Disable participant control | Guest commands are rejected according to room permissions. |

Before merging: Android compilation and existing automated tests must pass; record two-device results. Investigate guest-to-host relay and buffer acknowledgements if divergence persists. This candidate changes the Android client, not the external room server. No scenario above is claimed to have passed yet.
