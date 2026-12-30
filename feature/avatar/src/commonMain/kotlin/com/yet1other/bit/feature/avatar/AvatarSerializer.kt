package com.yet1other.bit.feature.avatar

import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.AvatarSeed
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** An avatar in saved state, as the 3 bytes of its seed (ADR-055 §3). */
object AvatarSerializer : KSerializer<Avatar> {
    override val descriptor = PrimitiveSerialDescriptor("com.yet1other.bit.Avatar", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: Avatar) = encoder.encodeInt(AvatarSeed.of(value).bits)

    // Any nickname: a letter is valid here, also while the person has not typed one yet.
    override fun deserialize(decoder: Decoder): Avatar =
        AvatarSeed(decoder.decodeInt()).avatarOrNull(nickname = "?")
            ?: throw SerializationException("not an avatar of this version")
}
