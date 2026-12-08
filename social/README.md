# MeloUs 2.0 — social foundation (development only)

The previous working Android APK and deployed room relay are unchanged. This branch adds a separate Firebase-backed social data foundation, not a finished login or chat UI.

## Architecture
- Firebase Authentication: Google Sign-In via Android Credential Manager; optional verified email/password via Firebase, never write raw passwords or Google credentials into our database or logs. Require authenticated session before home in 2.0; explicit sign-out, account recovery and deletion.
- Permanent MeloUs ID: Firebase UID (display/copy exactly; not a secret or credential). Public profile stores display name, unique lowercase username, bio. Atomic transaction reserves username and creates profile; username is immutable in this first rules prototype. Exact lookup only, no directory enumeration.
- Friends: directed requests, only recipient accepts; either removes. Private per-owner nicknames and block lists. Both directions must be checked. Blocking prevents new messages and new requests. Existing history remains readable by its participants. Client should use sorted UID pair for thread ID.
- Private DMs: Firestore messages under two-member threads, only accepted friends send, only participants read; server timestamps; no password or email fields. Transport/storage security is not end-to-end encryption.
- PFP, username changes, unread/seen, typing, presence, push notifications, listening invitations, deletion cleanup and moderation are later implementation tasks. Presence must be opt-in. Avoid large untrusted uploads; choose verified storage with a free-tier budget before implementing profile pictures.
- Do not publish publicly before rules tests, access and abuse review, retention/deletion and privacy policy, and two-device integration testing.

## Required setup
Create a NEW Firebase project owned by Rajdor Aditya, enable Google auth and email/password if desired, create Firestore in locked mode, register the exact release and debug Android package IDs and signing fingerprints. Existing original-app Firebase analytics configuration is NOT a valid MeloUs authentication project. Never commit service account credentials or private keys. No paid plan without approval. Firebase Storage currently requires Blaze billing, so profile image hosting is intentionally deferred.
Run emulator tests from this directory: npm install, npm run test:rules. No live project needed. Never deploy untested rules to an existing project. Production provisioning and Android SDK wiring are still pending.

## Social beta expansion
This revision adds bounded 128px JPEG avatars (maximum 24 KiB in separate Firestore documents, no paid Storage), opt-in approximate recent activity shared only with accepted friends, private one-per-target report records (no moderation operator workflow yet), and structured listening invitations in DMs. Invitation opens the existing room screen with the code prefilled; joining requires explicit user action and a live room. The relay protocol is unchanged. The owner must publish the revised tested Firestore rules before these new features can work in production. Account deletion cleanup, full message pagination, and physical two-device verification remain outstanding.

## Conversation history and deletion requests
Chats now have a separate conversation tab, retain read-only access after removing a friend, and load older messages in pages of 100. Blocked accounts cannot send new messages under the rules.
The client submits a private, cancellable deletion request under deletionRequests/{uid}. This is not automatic account erasure. A trusted project operator must review the queue and implement/verify an authorized cleanup procedure before calling this feature complete. Do not delete the Auth record alone: this leaves orphaned profile data. Operator review must account for username reservation, avatars, presence, friendship links, private subcollections, reports, shared chat retention, revoked sessions and backup retention. No client may set a request to completed. No service account credentials are included. The UI discloses the pending state and the absence of end-to-end encryption.

## Owner operations
See OPERATOR.md for manual report review and explicit, default-read-only account deletion tooling. The operator is not hosted, no production deletion has been executed, and a reviewed user-originated request plus explicit UID confirmation are required for erasure. Production must use the tested lock-aware rules before execution.
