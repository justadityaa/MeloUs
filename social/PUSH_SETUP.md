# MeloUs private push (deployment not automatic)
FCM data messages contain only recipient UID, thread ID, message ID and invitation flag. The client checks the active account before posting; local Firestore alerts and FCM share deduplication. No service-account key belongs in Android or GitHub. Android force-stop, disabled notification permission, missing Play services or OEM restrictions can prevent delivery.
  
The Firestore-triggered function is intentionally not deployed by CI. The owner must authorize a Blaze billing plan before deploying Cloud Functions; FCM itself is free, but function and database usage can incur charges. Check the Firestore region and set a matching function region before production deployment. Publish the tested rules and deploy the function with an authorized Firebase CLI session from social/:
```
npm --prefix functions install
firebase deploy --project melous-68f73 --only firestore:rules,functions:privateMessagePush
```
Use two signed-beta accounts/devices to check foreground, background, screen locked, app process killed (not force-stopped), token rotation, sign-out, blocked friends and invitation routing. CI only verifies rule and routing policy tests plus Android build; it does not verify FCM delivery. The previous local-only alert remains a fallback. No billing change or deployment is performed by this commit.
