package com.offlinevideocall.data.signaling.model

import org.json.JSONObject

/**
 * JSON-based signaling protocol exchanged over the local encrypted TCP socket.
 *
 * Every message is a flat JSON object: `{"type": "...", ...fields}`. The [KeyExchange]
 * message is the *only* message sent in cleartext (it carries a public ECDH key, which is
 * public by design). All other messages are AES-256-GCM encrypted before transmission and
 * wrapped in an [Encrypted] envelope on the wire.
 */
sealed class SignalingMessage(val type: SignalingType) {

    abstract fun toJson(): JSONObject

    /** Handshake: carries this peer's ephemeral ECDH public key (Base64) + device name. */
    data class KeyExchange(val publicKeyBase64: String, val deviceName: String) :
        SignalingMessage(SignalingType.KEY_EXCHANGE) {
        override fun toJson() = base().apply {
            put("publicKey", publicKeyBase64)
            put("deviceName", deviceName)
        }
    }

    data class CallRequest(val callerName: String) : SignalingMessage(SignalingType.CALL_REQUEST) {
        override fun toJson() = base().apply { put("callerName", callerName) }
    }

    data object CallAccept : SignalingMessage(SignalingType.CALL_ACCEPT) {
        override fun toJson() = base()
    }

    data object CallReject : SignalingMessage(SignalingType.CALL_REJECT) {
        override fun toJson() = base()
    }

    data class SdpOffer(val sdp: String) : SignalingMessage(SignalingType.SDP_OFFER) {
        override fun toJson() = base().apply { put("sdp", sdp) }
    }

    data class SdpAnswer(val sdp: String) : SignalingMessage(SignalingType.SDP_ANSWER) {
        override fun toJson() = base().apply { put("sdp", sdp) }
    }

    data class IceCandidate(
        val sdpMid: String,
        val sdpMLineIndex: Int,
        val candidate: String,
    ) : SignalingMessage(SignalingType.ICE_CANDIDATE) {
        override fun toJson() = base().apply {
            put("sdpMid", sdpMid)
            put("sdpMLineIndex", sdpMLineIndex)
            put("candidate", candidate)
        }
    }

    data object CallEnd : SignalingMessage(SignalingType.CALL_END) {
        override fun toJson() = base()
    }

    data object ConnectionLost : SignalingMessage(SignalingType.CONNECTION_LOST) {
        override fun toJson() = base()
    }

    data object Heartbeat : SignalingMessage(SignalingType.HEARTBEAT) {
        override fun toJson() = base()
    }

    protected fun base(): JSONObject = JSONObject().put("type", type.name)

    companion object {
        /** Parses a decrypted JSON object back into a typed [SignalingMessage]. */
        fun fromJson(json: JSONObject): SignalingMessage {
            return when (SignalingType.valueOf(json.getString("type"))) {
                SignalingType.KEY_EXCHANGE -> KeyExchange(
                    publicKeyBase64 = json.getString("publicKey"),
                    deviceName = json.optString("deviceName", "Unknown"),
                )
                SignalingType.CALL_REQUEST -> CallRequest(json.optString("callerName", "Unknown"))
                SignalingType.CALL_ACCEPT -> CallAccept
                SignalingType.CALL_REJECT -> CallReject
                SignalingType.SDP_OFFER -> SdpOffer(json.getString("sdp"))
                SignalingType.SDP_ANSWER -> SdpAnswer(json.getString("sdp"))
                SignalingType.ICE_CANDIDATE -> IceCandidate(
                    sdpMid = json.getString("sdpMid"),
                    sdpMLineIndex = json.getInt("sdpMLineIndex"),
                    candidate = json.getString("candidate"),
                )
                SignalingType.CALL_END -> CallEnd
                SignalingType.CONNECTION_LOST -> ConnectionLost
                SignalingType.HEARTBEAT -> Heartbeat
            }
        }
    }
}

enum class SignalingType {
    KEY_EXCHANGE,
    CALL_REQUEST,
    CALL_ACCEPT,
    CALL_REJECT,
    SDP_OFFER,
    SDP_ANSWER,
    ICE_CANDIDATE,
    CALL_END,
    CONNECTION_LOST,
    HEARTBEAT,
}
