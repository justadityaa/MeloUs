'use strict';
const {initializeApp}=require('firebase-admin/app');
const {getFirestore}=require('firebase-admin/firestore');
const {getMessaging}=require('firebase-admin/messaging');
const {onDocumentCreated}=require('firebase-functions/v2/firestore');
const {pushTarget}=require('./policy.cjs');
initializeApp();
exports.privateMessagePush=onDocumentCreated({
  document:'threads/{threadId}/messages/{messageId}',
  maxInstances:2, retry:true
},async event=>{
  const db=getFirestore(), message=event.data?.data();
  if (!message) return;
  const age=Date.now()-(message.createdAt?.toMillis?.() || 0);
  if (age>86400000 || age < -300000) return;
  const {threadId,messageId}=event.params;
  const thread=(await db.doc('threads/'+threadId).get()).data();
  const target=pushTarget(thread,message,threadId,messageId);
  if (!target) return;
  const {sender,recipient,data}=target;
  const [a,b,blockA,blockB,f1,f2]=await db.getAll(
    db.doc('deletionRequests/'+sender),db.doc('deletionRequests/'+recipient),
    db.doc('privateUsers/'+sender+'/blocks/'+recipient),
    db.doc('privateUsers/'+recipient+'/blocks/'+sender),
    db.doc('friendships/'+sender+'_'+recipient),db.doc('friendships/'+recipient+'_'+sender));
  if ([a,b].some(d=>d.exists && d.get('status')!=='pending') || blockA.exists || blockB.exists ||
    ![f1,f2].some(d=>d.get('status')==='accepted')) return;
  const devices=await db.collection('privateUsers/'+recipient+'/pushDevices').orderBy('updatedAt','desc').limit(20).get();
  const records=devices.docs.filter(d=>typeof d.get('token')==='string' && d.get('token').length>=20 &&
    Date.now()-(d.get('updatedAt')?.toMillis?.()||0)<30*86400000);
  const unique=[...new Map(records.map(d=>[d.get('token'),d])).values()];
  if(!unique.length) return;
  const result=await getMessaging().sendEachForMulticast({
    tokens:unique.map(d=>d.get('token')),data,
    android:{priority:'high',ttl:86400000,restrictedPackageName:'echo.music.iad1tya.debug'}
  });
  let transient=false;
  for(let i=0;i<result.responses.length;i++){
    const r=result.responses[i]; if(r.success) continue;
    const code=r.error?.code;
    if(code==='messaging/registration-token-not-registered'||code==='messaging/invalid-registration-token'){
      const d=unique[i],token=d.get('token');
      await db.runTransaction(async tx=>{const fresh=await tx.get(d.ref);if(fresh.get('token')===token)tx.delete(d.ref);});
    } else transient=true;
  }
  if(transient) throw new Error('Push delivery had transient failures');
});
