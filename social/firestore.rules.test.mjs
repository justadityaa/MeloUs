import { before, after, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, writeBatch, serverTimestamp, collection, getDocs } from 'firebase/firestore';
let env;
const db = uid => env.authenticatedContext(uid).firestore();
const user = (d,uid) => doc(d,'profiles',uid);
const name = (d,n) => doc(d,'usernames',n);
const friend = (d,a,b) => doc(d,'friendships',a+'_'+b);
async function register(uid,n) {
  const d=db(uid), b=writeBatch(d);
  b.set(user(d,uid),{username:n,displayName:uid,bio:'',createdAt:serverTimestamp()});
  b.set(name(d,n),{uid});
  return b.commit();
}
before(async()=> {
  env=await initializeTestEnvironment({projectId:'demo-melous-social',firestore:{rules:readFileSync('firestore.rules','utf8')}});
  await env.clearFirestore();
});
after(async()=>env?.cleanup());
test('identity, consent, private nicknames, chat isolation and blocking',async()=>{
  await assertSucceeds(register('alice','alice_music'));
  await assertSucceeds(register('bob','bob_music'));
  await assertSucceeds(register('eve','eve_music'));
  await assertFails(register('clone','alice_music'));
  const a=db('alice'), b=db('bob'), e=db('eve');
  await assertFails(getDoc(user(env.unauthenticatedContext().firestore(),'alice')));
  await assertFails(getDocs(collection(a,'profiles')));
  await assertFails(updateDoc(user(e,'alice'),{displayName:'Imposter'}));
  await assertSucceeds(getDoc(name(a,'bob_music')));
  await assertFails(setDoc(friend(a,'alice','bob'),{sender:'alice',recipient:'bob',status:'accepted',createdAt:serverTimestamp()}));
  await assertSucceeds(setDoc(friend(a,'alice','bob'),{sender:'alice',recipient:'bob',status:'pending',createdAt:serverTimestamp()}));
  await assertFails(updateDoc(friend(a,'alice','bob'),{status:'accepted'}));
  await assertFails(getDoc(friend(e,'alice','bob')));
  const th=d=>doc(d,'threads','alice_bob');
  const msg=(d,id)=>doc(d,'threads','alice_bob','messages',id);
  await assertFails(setDoc(th(a),{members:['alice','bob'],createdAt:serverTimestamp()}));
  await assertSucceeds(updateDoc(friend(b,'alice','bob'),{status:'accepted'}));
  await assertSucceeds(setDoc(th(a),{members:['alice','bob'],createdAt:serverTimestamp()}));
  await assertSucceeds(setDoc(msg(a,'one'),{sender:'alice',text:'Hello!',createdAt:serverTimestamp()}));
  await assertSucceeds(getDoc(msg(b,'one')));
  await assertFails(getDoc(msg(e,'one')));
  await assertFails(setDoc(msg(b,'spoof'),{sender:'alice',text:'spoof',createdAt:serverTimestamp()}));
  const nick=d=>doc(d,'privateUsers','alice','nicknames','bob');
  await assertSucceeds(setDoc(nick(a),{nickname:'Music buddy'}));
  await assertFails(getDoc(nick(b)));
  await assertSucceeds(setDoc(doc(b,'privateUsers','bob','blocks','alice'),{createdAt:serverTimestamp()}));
  await assertFails(setDoc(msg(a,'blocked'),{sender:'alice',text:'blocked',createdAt:serverTimestamp()}));
});
