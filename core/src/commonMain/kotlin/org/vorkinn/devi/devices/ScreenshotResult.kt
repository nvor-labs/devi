package org.vorkinn.devi.devices

import kotlin.io.encoding.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** What came of asking for a picture of a tablet's screen. */
@Serializable
sealed interface ScreenshotResult {
    /** What the screen shows, as a [png]. */
    @Serializable
    class Taken(@Serializable(with = Base64Serializer::class) val png: ByteArray) : ScreenshotResult

    /** There is no picture. The [reason] is meant to be shown. */
    @Serializable data class Refused(val reason: String) : ScreenshotResult
}

/** As JSON otherwise has a number for each byte, which is about three times as long. */
private object Base64Serializer : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("org.vorkinn.devi.Base64", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))

    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())
}
