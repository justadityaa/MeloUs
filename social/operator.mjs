// Run only from a trusted project operator's machine with Application Default Credentials.
// This script never runs in CI, never asks for passwords, and is read-only without --apply.
import { initializeApp, applicationDefault } from 'firebase-admin/app';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import { getAuth } from 'firebase-admin/auth';

const PROJECT = 'melous-68f73';
const [action, ...args] = process.argv.slice(2);
const flag = name => {
  const i = args.indexOf(name);
  return i < 0 ? undefined : args[i + 1];
};
if (flag('--project') !== PROJECT) throw new Error('Explicit --project melous-68f73 is required.');
if (!['requests','reports','erase'].includes(action)) throw new Error('Use requests, reports, or erase.');
if (process.env.FIRESTORE_EMULATOR_HOST || process.env.FIREBASE_AUTH_EMULATOR_HOST)
  throw new Error('Production operator must not mix emulator and production credentials.');
const app = initializeApp({ credential: applicationDefault(), projectId: PROJECT });
const db = getFirestore(app);
const auth = getAuth(app);
const apply = args.includes('--apply');
const ts = () => FieldValue.serverTimestamp();

async function listRequests() {
  const snap = await db.collection('deletionRequests').where('status','in',['pending','processing']).limit(100).get();
  console.log(JSON.stringify(snap.docs.map(d=>({uid:d.id,status:d.get('status'),requested:d.get('createdAt')?.toDate()?.toISOString()})),null,2));
}
async function listReports() {
  const snap = await db.collectionGroup('reports').limit(100).get();
  console.log(JSON.stringify(snap.docs.filter(d=>d.ref.path.split('/').length===4 && d.ref.path.startsWith('privateUsers/'))
    .map(d=>({reporter:d.ref.parent.parent.id,target:d.id,category:d.get('category'),created:d.get('createdAt')?.toDate()?.toISOString()})),null,2));
}
async function deleteIfOwned(ref, uid) {
  await db.runTransaction(async t=>{
    const doc = await t.get(ref);
    if (doc.exists && doc.get('uid') === uid) t.delete(ref);
  });
}
async function purgeQuery(query) {
  while (true) {
    const snap = await query.limit(200).get();
    if (snap.empty) break;
    const batch = db.batch();
    for (const doc of snap.docs) batch.delete(doc.ref);
    await batch.commit();
  }
}
async function erase(uid) {
  if (!uid || !/^[A-Za-z0-9_-]{1,128}$/.test(uid)) throw new Error('Valid --uid is required.');
  const request = db.collection('deletionRequests').doc(uid);
  const current = await request.get();
  if (!current.exists || !['pending','processing'].includes(current.get('status'))) throw new Error('No eligible user-originated deletion request.');
  const profile = db.collection('profiles').doc(uid);
  const plan = {project:PROJECT, uid, request:current.get('status'), apply,
    remove:['Firebase Auth account and sessions','profile','username reservations owned by this UID','avatar','presence','friendships','own private subcollections'],
    retain:['other participants shared message history including sender UID','other users private records and reports','minimal deletion tombstone']};
  console.log(JSON.stringify(plan,null,2));
  if (!apply) return;
  if (flag('--confirm-uid') !== uid) throw new Error('Explicit --confirm-uid matching --uid required.');
  // Claim only an existing request. Once processing, production rules must deny client writes.
  await db.runTransaction(async t=>{
    const d=await t.get(request);
    if (!d.exists || !['pending','processing'].includes(d.get('status'))) throw new Error('Request cancelled or no longer eligible.');
    if (d.get('status')==='pending') t.update(request,{status:'processing',startedAt:ts()});
  });
  const ignoreMissingAuth = async action => {
    try { await action(); } catch(e) { if(e.code !== 'auth/user-not-found') throw e; }
  };
  await ignoreMissingAuth(()=>auth.updateUser(uid,{disabled:true}));
  await ignoreMissingAuth(()=>auth.revokeRefreshTokens(uid));
  await purgeQuery(db.collection('friendships').where('sender','==',uid));
  await purgeQuery(db.collection('friendships').where('recipient','==',uid));
  // Free only reservations that still belong to the account. Never delete another user's name.
  const names = await db.collection('usernames').where('uid','==',uid).get();
  for (const d of names.docs) await deleteIfOwned(d.ref,uid);
  await db.recursiveDelete(db.collection('privateUsers').doc(uid));
  const batch=db.batch();
  batch.delete(profile);
  batch.delete(db.collection('avatars').doc(uid));
  batch.delete(db.collection('presence').doc(uid));
  await batch.commit();
  await ignoreMissingAuth(()=>auth.deleteUser(uid));
  // Preserve tombstone to prevent stale authentication tokens recreating data.
  await request.set({status:'completed',completedAt:ts()});
  console.log('Account cleanup complete. Shared conversation history and other users private records retained.');
}
if (action==='requests') await listRequests();
if (action==='reports') await listReports();
if (action==='erase') await erase(flag('--uid'));
