# MeloUs private push (deployment not automatic)
FCM data messages contain only recipient UID, thread ID, message ID and invitation flag. The client checks the active account before posting; local Firestore alerts and FCM share deduplication. No service-account key belongs in Android or GitHub. Android force-stop, disabled notification permission, missing Play services or OEM restrictions can prevent delivery.
  
The Firestore-triggered function is intentionally not deployed by CI. The owner must authorize a Blaze billing plan before deploying Cloud Functions; FCM itself is free, but function and database usage can incur charges. Check the Firestore region and set a matching function region before production deployment. Publish the tested rules and deploy the function with an authorized Firebase CLI session from social/:
```
npm --prefix functions install
firebase deploy --project melous-68f73 --only firestore:rules,functions:privateMessagePush
```
Use two signed-beta accounts/devices to check foreground, background, screen locked, app process killed (not force-stopped), token rotation, sign-out, blocked friends and invitation routing. CI only verifies rule and routing policy tests plus Android build; it does not verify FCM delivery. The previous local-only alert remains a fallback. No billing change or deployment is performed by this commit.


## Free Render alternative (no Blaze upgrade)
The optional /push WebSocket dispatcher verifies the sender's Firebase ID token, reads the actual message and its thread, checks friendship/block/deletion state, and sends only a generic data message to the other member. Android enqueues dispatch after a committed message. Existing Firestore local alerts still work. Only activate one trusted sender path. The free Render service may sleep; delivery is best effort, not a guaranteed SLA. Sender retries are bounded. No credential is embedded in the APK.
  
The currently deployed relay uses branch feature/melous-relay. Do not switch its branch or deploy untested changes. After CI passes, review and deploy the relay change, publish updated Firestore rules and configure the environment variable MELOUS_FIREBASE_SERVICE_ACCOUNT through the Render dashboard using a dedicated least-privilege server credential authorized for Firebase Auth token verification, Firestore access and FCM sending in melous-68f73. Never paste the key into chat or commit it. This change alone does not configure the running service or publish rules.
