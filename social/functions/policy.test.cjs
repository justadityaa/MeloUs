'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const {pushTarget}=require('./policy.cjs');
test('targets only the other thread member without exposing content',()=>{
  const t=pushTarget({members:['alice','bob']},{sender:'alice',text:'private',roomCode:'ABCDEFGH'},'alice_bob','abc');
  assert.equal(t.recipient,'bob');
  assert.deepEqual(t.data,{kind:'melous_private_message',account:'bob',thread:'alice_bob',message:'abc',invitation:'true'});
  assert.equal(pushTarget({members:['alice','bob']},{sender:'eve'},'alice_bob','abc'),null);
  assert.equal(pushTarget({members:['alice','alice']},{sender:'alice'},'alice_alice','abc'),null);
  assert.equal(pushTarget({members:['alice','bob']},{sender:'alice'},'wrong','abc'),null);
});
