import unittest
from push import target_for
class PushPolicyTest(unittest.TestCase):
    def test_only_verified_sender_and_other_member(self):
        thread={"members":["alice","bob"]}
        msg={"sender":"alice","text":"secret","roomCode":"ABCDEFGH"}
        recipient,data=target_for(thread,msg,"alice","alice_bob","x")
        self.assertEqual(recipient,"bob")
        self.assertEqual(data,{"kind":"melous_private_message","account":"bob","thread":"alice_bob","message":"x","invitation":"true"})
        self.assertIsNone(target_for(thread,msg,"bob","alice_bob","x"))
        self.assertIsNone(target_for(thread,msg,"eve","alice_bob","x"))
        self.assertIsNone(target_for(thread,msg,"alice","wrong","x"))
        self.assertIsNone(target_for(thread,msg,"alice","alice_bob","../x"))
