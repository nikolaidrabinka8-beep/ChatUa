package com.chatua.app.data

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Сквозное шифрование секретных чатов: у каждого телефона пара ключей ECDH (P-256).
 * Публичный ключ лежит в профиле, закрытый не покидает телефон. Общий ключ AES-GCM
 * выводится из ECDH, сервер видит только шифртекст «ENC1:…».
 */
class SecretCrypto(context: Context) {
    private val prefs = context.getSharedPreferences("secret_keys", Context.MODE_PRIVATE)

    private fun load(): Pair<ByteArray, ByteArray> {
        val priv = prefs.getString("priv", null)
        val pub = prefs.getString("pub", null)
        if (priv != null && pub != null) return Base64.decode(priv, Base64.NO_WRAP) to Base64.decode(pub, Base64.NO_WRAP)
        val gen = KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }
        val kp = gen.generateKeyPair()
        prefs.edit()
            .putString("priv", Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
            .putString("pub", Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP))
            .apply()
        return kp.private.encoded to kp.public.encoded
    }

    /** Мой публичный ключ (base64) для публикации в профиле. */
    fun publicKey(): String = Base64.encodeToString(load().second, Base64.NO_WRAP)

    private val keyCache = HashMap<String, SecretKeySpec>()

    private fun sharedKey(peerPublicB64: String): SecretKeySpec = synchronized(keyCache) {
        keyCache.getOrPut(peerPublicB64) {
            val kf = KeyFactory.getInstance("EC")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(load().first))
            val pub = kf.generatePublic(X509EncodedKeySpec(Base64.decode(peerPublicB64, Base64.NO_WRAP)))
            val ka = KeyAgreement.getInstance("ECDH").apply { init(priv); doPhase(pub, true) }
            SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(ka.generateSecret()), "AES")
        }
    }

    fun encrypt(text: String, peerPublicB64: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, sharedKey(peerPublicB64), GCMParameterSpec(128, iv)) }
        return PREFIX + Base64.encodeToString(iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(payload: String, peerPublicB64: String): String? = runCatching {
        val raw = Base64.decode(payload.removePrefix(PREFIX), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, sharedKey(peerPublicB64), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        }
        String(c.doFinal(raw.copyOfRange(12, raw.size)))
    }.getOrNull()

    companion object {
        const val PREFIX = "ENC1:"
    }
}
