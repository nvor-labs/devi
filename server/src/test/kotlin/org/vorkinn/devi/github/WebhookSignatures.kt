package org.vorkinn.devi.github

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

const val SECRET = "webhook-secret"

/** The X-Hub-Signature-256 header GitHub sends with [body]. */
fun sign(body: String, secret: String = SECRET): String {
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
    return "sha256=" + mac.doFinal(body.toByteArray()).toHexString()
}
