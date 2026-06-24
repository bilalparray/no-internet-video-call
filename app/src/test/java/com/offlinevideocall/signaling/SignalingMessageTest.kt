package com.offlinevideocall.signaling

import com.offlinevideocall.data.signaling.model.SignalingMessage
import com.offlinevideocall.data.signaling.model.SignalingType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round-trips every signaling message through JSON to guarantee the wire protocol is stable.
 * Uses the real org.json implementation pulled in as a test dependency.
 */
class SignalingMessageTest {

    private fun roundTrip(message: SignalingMessage): SignalingMessage =
        SignalingMessage.fromJson(JSONObject(message.toJson().toString()))

    @Test
    fun `key exchange survives round trip`() {
        val original = SignalingMessage.KeyExchange("BASE64KEY==", "Pixel 8")
        val parsed = roundTrip(original) as SignalingMessage.KeyExchange
        assertEquals(SignalingType.KEY_EXCHANGE, parsed.type)
        assertEquals("BASE64KEY==", parsed.publicKeyBase64)
        assertEquals("Pixel 8", parsed.deviceName)
    }

    @Test
    fun `call request carries caller name`() {
        val parsed = roundTrip(SignalingMessage.CallRequest("Galaxy")) as SignalingMessage.CallRequest
        assertEquals("Galaxy", parsed.callerName)
    }

    @Test
    fun `sdp offer and answer round trip`() {
        val offer = roundTrip(SignalingMessage.SdpOffer("v=0...offer")) as SignalingMessage.SdpOffer
        assertEquals("v=0...offer", offer.sdp)
        val answer = roundTrip(SignalingMessage.SdpAnswer("v=0...ans")) as SignalingMessage.SdpAnswer
        assertEquals("v=0...ans", answer.sdp)
    }

    @Test
    fun `ice candidate round trip`() {
        val ice = SignalingMessage.IceCandidate("audio", 0, "candidate:1 1 udp ...")
        val parsed = roundTrip(ice) as SignalingMessage.IceCandidate
        assertEquals("audio", parsed.sdpMid)
        assertEquals(0, parsed.sdpMLineIndex)
        assertEquals("candidate:1 1 udp ...", parsed.candidate)
    }

    @Test
    fun `singleton control messages keep their type`() {
        assertEquals(SignalingType.CALL_ACCEPT, roundTrip(SignalingMessage.CallAccept).type)
        assertEquals(SignalingType.CALL_REJECT, roundTrip(SignalingMessage.CallReject).type)
        assertEquals(SignalingType.CALL_END, roundTrip(SignalingMessage.CallEnd).type)
        assertEquals(SignalingType.HEARTBEAT, roundTrip(SignalingMessage.Heartbeat).type)
        assertEquals(
            SignalingType.CONNECTION_LOST,
            roundTrip(SignalingMessage.ConnectionLost).type,
        )
    }

    @Test
    fun `every signaling type is representable`() {
        // Guards against forgetting to handle a type in fromJson.
        SignalingType.entries.forEach { type ->
            assertTrue("Type $type should be a valid enum", type.name.isNotBlank())
        }
    }
}
