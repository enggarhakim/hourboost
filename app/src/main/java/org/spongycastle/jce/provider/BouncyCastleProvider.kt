package org.spongycastle.jce.provider

import java.security.Provider

/**
 * Gives JavaSteam the few Bouncy Castle algorithms it asks for, under the name "SC".
 *
 * On Android, JavaSteam looks for a class with exactly this name before it falls back to replacing
 * the provider "BC". Replacing that one is not safe, because Android itself needs it, for example
 * for the key store behind every TLS connection. This provider leaves it alone.
 */
class BouncyCastleProvider : Provider(NAME, 1.0, "Bouncy Castle algorithms for JavaSteam") {

    init {
        put("Cipher.RSA", "$BASE.asymmetric.rsa.CipherSpi\$NoPadding")
        put("Cipher.AES", "$BASE.symmetric.AES\$ECB")
        put("MessageDigest.SHA-1", "$BASE.digest.SHA1\$Digest")
        put("Mac.HmacSHA1", "$BASE.digest.SHA1\$HashMac")
    }

    companion object {
        const val NAME = "SC"
        private const val BASE = "org.bouncycastle.jcajce.provider"
    }
}
