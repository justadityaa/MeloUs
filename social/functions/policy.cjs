'use strict';
function pushTarget(thread, message, threadId, messageId) {
  const members = thread?.members;
  if (!Array.isArray(members) || members.length !== 2 || members.some(x => typeof x !== 'string' || !x || x.includes('/')) ||
      members[0] === members[1] || members.join('_') !== threadId ||
      typeof messageId !== 'string' || !messageId || messageId.includes('/') ||
      !members.includes(message?.sender)) return null;
  return {recipient: members.find(x => x !== message.sender), sender: message.sender,
    data: {kind:'melous_private_message',account:members.find(x => x !== message.sender),
      thread:threadId,message:messageId,invitation:String(typeof message.roomCode === 'string')}};
}
module.exports={pushTarget};
