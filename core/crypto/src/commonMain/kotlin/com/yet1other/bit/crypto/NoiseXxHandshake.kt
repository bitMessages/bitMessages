package com.yet1other.bit.crypto

/**
 * `Noise_XX_25519_ChaChaPoly_SHA256` (Noise spec rev. 34, ADR-004): one handshake, a pure state machine.
 *
 * ```
 * -> e
 * <- e, ee, s, es
 * -> s, se
 * ```
 *
 * Ephemeral keys are passed in, so tests can fix them; production passes [X25519.generate]. A handshake takes the one
 * it is given for itself: when it is over, by message 3 or by a failure, or [destroy]ed, the private key is zeroed with
 * all that was mixed from it. Each payload of a written message is produced by a function of the handshake hash right
 * before the payload is encrypted, so the payload can sign that hash (ADR-029); [HandshakeStep.Read.hashBeforePayload]
 * gives the reader the same value.
 */
class NoiseXxHandshake
private constructor(
    val role: NoiseRole,
    private val local: KeyPair,
    private val symmetric: SymmetricState,
) {
    constructor(
        role: NoiseRole,
        local: KeyPair,
        prologue: ByteArray,
    ) : this(role, local, SymmetricState(PROTOCOL_NAME).apply { mixHash(prologue) })

    private var ephemeral: KeyPair? = null
    private var remoteEphemeral: ByteArray? = null
    private var remoteStatic: ByteArray? = null
    private var message = 0
    private var failed = false

    /** No secret of this handshake is left in it. */
    var isErased = false
        private set

    /** For tests: the arrays that hold secrets now. */
    internal val secrets: List<ByteArray>
        get() = listOfNotNull(ephemeral?.privateKey) + symmetric.secrets

    /** The peer's static key once a message carrying it was read (message 2 for the initiator, 3 for the responder). */
    val remoteStaticKey: ByteArray?
        get() = remoteStatic?.copyOf()

    /** True when it is this side's turn to write. */
    val canWrite: Boolean
        get() = !failed && message < 3 && isMine(message)

    /**
     * The same handshake at the same point, with secrets of its own: the end of one leaves the other as it is. A failed
     * read ends a handshake, so a message that may be forged is read on a copy. Never write on both.
     */
    fun copy(): NoiseXxHandshake =
        NoiseXxHandshake(role, local, symmetric.copy()).also {
            it.ephemeral = ephemeral?.let { own -> KeyPair(own.privateKey.copyOf(), own.publicKey) }
            it.remoteEphemeral = remoteEphemeral
            it.remoteStatic = remoteStatic
            it.message = message
            it.failed = failed
            it.isErased = isErased
        }

    fun writeMessage(ephemeral: KeyPair, payload: (hashBeforePayload: ByteArray) -> ByteArray): HandshakeStep {
        if (!canWrite) return fail(HandshakeFailure.State)
        return try {
            val out = ArrayList<ByteArray>()
            when (message) {
                0 -> { // initiator: e
                    writeEphemeral(ephemeral, out)
                }
                1 -> { // responder: e, ee, s, es
                    writeEphemeral(ephemeral, out)
                    symmetric.mixDh(this.ephemeral!!, remoteEphemeral!!)
                    out += symmetric.encryptAndHash(local.publicKey)
                    symmetric.mixDh(local, remoteEphemeral!!)
                }
                2 -> { // initiator: s, se
                    ephemeral.privateKey.fill(0) // not needed any more
                    out += symmetric.encryptAndHash(local.publicKey)
                    symmetric.mixDh(local, remoteEphemeral!!)
                }
            }
            out += symmetric.encryptAndHash(payload(symmetric.handshakeHash()))
            message++
            HandshakeStep.Write(out.concat(), resultIfDone())
        } catch (e: Exception) {
            fail(HandshakeFailure.Crypto)
        }
    }

    fun readMessage(bytes: ByteArray): HandshakeStep {
        if (failed || message >= 3 || isMine(message)) return fail(HandshakeFailure.State)
        return try {
            var at = 0
            fun take(n: Int): ByteArray {
                if (bytes.size - at < n) throw MalformedHandshake()
                return bytes.copyOfRange(at, at + n).also { at += n }
            }
            when (message) {
                0 -> { // responder reads: e
                    readEphemeral(take(DH_LEN))
                }
                1 -> { // initiator reads: e, ee, s, es
                    readEphemeral(take(DH_LEN))
                    symmetric.mixDh(ephemeral!!, remoteEphemeral!!)
                    remoteStatic =
                        symmetric.decryptAndHash(take(DH_LEN + ChaChaPoly.TAG_SIZE))
                            ?: return fail(HandshakeFailure.Decrypt)
                    symmetric.mixDh(ephemeral!!, remoteStatic!!)
                }
                2 -> { // responder reads: s, se
                    remoteStatic =
                        symmetric.decryptAndHash(take(DH_LEN + ChaChaPoly.TAG_SIZE))
                            ?: return fail(HandshakeFailure.Decrypt)
                    symmetric.mixDh(ephemeral!!, remoteStatic!!)
                }
            }
            val hashBeforePayload = symmetric.handshakeHash()
            val payload =
                symmetric.decryptAndHash(bytes.copyOfRange(at, bytes.size)) ?: return fail(HandshakeFailure.Decrypt)
            message++
            HandshakeStep.Read(payload, hashBeforePayload, resultIfDone())
        } catch (e: MalformedHandshake) {
            fail(HandshakeFailure.Malformed)
        } catch (e: Exception) {
            fail(HandshakeFailure.Crypto)
        }
    }

    /** Ends the handshake and zeroes its secrets, not those of a [copy]. The identity key stays: it is the caller's. */
    fun destroy() {
        failed = true
        forget()
    }

    /** Our ephemeral private key and the keys mixed so far. */
    private fun forget() {
        isErased = true
        ephemeral?.privateKey?.fill(0)
        symmetric.destroy()
    }

    private fun writeEphemeral(e: KeyPair, out: MutableList<ByteArray>) {
        ephemeral = e
        out += e.publicKey
        symmetric.mixHash(e.publicKey)
    }

    private fun readEphemeral(e: ByteArray) {
        remoteEphemeral = e
        symmetric.mixHash(e)
    }

    private fun resultIfDone(): HandshakeResult? {
        if (message < 3) return null
        val (initiatorToResponder, responderToInitiator) = symmetric.split()
        val keys =
            if (role == NoiseRole.Initiator) {
                TransportKeys(send = initiatorToResponder, receive = responderToInitiator)
            } else {
                TransportKeys(send = responderToInitiator, receive = initiatorToResponder)
            }
        // What is left here gives the same two keys again.
        forget()
        return HandshakeResult(remoteStatic!!, keys, symmetric.handshakeHash())
    }

    /** Message 0 and 2 are the initiator's, message 1 the responder's. */
    private fun isMine(index: Int) = (index % 2 == 0) == (role == NoiseRole.Initiator)

    private fun fail(reason: HandshakeFailure): HandshakeStep.Failed {
        destroy()
        return HandshakeStep.Failed(reason)
    }

    private class MalformedHandshake : Exception()

    companion object {
        const val PROTOCOL_NAME = "Noise_XX_25519_ChaChaPoly_SHA256"
        const val DH_LEN = 32
    }
}

private fun List<ByteArray>.concat(): ByteArray {
    val out = ByteArray(sumOf { it.size })
    var at = 0
    for (part in this) {
        part.copyInto(out, at)
        at += part.size
    }
    return out
}
