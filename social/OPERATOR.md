# MeloUs beta: operator review and deletion

Use only for the owner-controlled project `melous-68f73`. This does not create paid services or install a moderation backend. Never paste or commit service account credentials. Use a trusted local machine, the minimum necessary IAM permissions, and Google Cloud Application Default Credentials (ADC). Do not run the operator on a public CI runner. Install dependencies with npm install in social/. Verify the latest rules tests and publish that exact rules revision before using this tool against production. The processing tombstone must deny client writes before erasure begins.

## Read-only review
```sh
npm run operator -- requests --project melous-68f73
npm run operator -- reports --project melous-68f73
```
Lists up to 100 entries. Review reports manually; a report alone does not prove abuse. Do not expose reporters or automate punishment. There is no moderation notification or appeal interface yet. For a verified abuse case, the project owner may use Firebase Authentication's disable-user controls after appropriate review.

## Account removal
Confirm the authentic in-app deletion request and the retention policy with the requester. First inspect the plan:
```sh
npm run operator -- erase --project melous-68f73 --uid EXACT_UID
```
Only after review and confirmation, the operator can explicitly execute:
```sh
npm run operator -- erase --project melous-68f73 --uid EXACT_UID --apply --confirm-uid EXACT_UID
```
Never use the example placeholder as a real UID. This is irreversible. The script claims the request, disables authentication, revokes refresh tokens, removes the account's social profile, owned username reservations, avatar, presence, friendships and own private records, then deletes the Firebase Auth user. The request is replaced by a minimal completed tombstone. If a step fails, the request remains processing and an authorized operator can resume with the same exact UID. Do not cancel processing manually. The other participant's stored conversation history, including sender ID and text, and other users' private records/reports are retained. Firebase backups and any independently retained copies need their own retention review. The live listening relay is unchanged. The script has not been run on production or used to delete any account; test with disposable accounts before offering the feature publicly.
