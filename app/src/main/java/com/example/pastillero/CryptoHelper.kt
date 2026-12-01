package com.example.pastillero

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoHelper {
    private const val PREFIJO = "ENC:"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"
    private const val IV_LEN_BYTES = 12
    private const val TAG_LEN_BITS = 128

    // Clave derivada a 256 bits (32 bytes) para AES-256-GCM
    private const val FRASE_SECRETA = "PastilleroIoT_INACAP_2026_AES256_Key!"

    private val claveAes: SecretKeySpec by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytesClave = digest.digest(FRASE_SECRETA.toByteArray(Charsets.UTF_8))
        SecretKeySpec(bytesClave, "AES")
    }

    fun sha256(texto: String): String {
        val normalizado = texto.trim().lowercase()
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(normalizado.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun cifrar(textoPlano: String): String {
        val limpio = textoPlano.trim()
        if (limpio.isEmpty() || limpio.startsWith(PREFIJO)) return limpio

        return try {
            val iv = ByteArray(IV_LEN_BYTES)
            SecureRandom().nextBytes(iv)

            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.ENCRYPT_MODE, claveAes, GCMParameterSpec(TAG_LEN_BITS, iv))
            val cifrado = cipher.doFinal(limpio.toByteArray(Charsets.UTF_8))

            val combinado = ByteArray(iv.size + cifrado.size)
            System.arraycopy(iv, 0, combinado, 0, iv.size)
            System.arraycopy(cifrado, 0, combinado, iv.size, cifrado.size)

            PREFIJO + Base64.encodeToString(combinado, Base64.NO_WRAP)
        } catch (_: Exception) {
            limpio
        }
    }

    fun descifrar(texto: String): String {
        if (!texto.startsWith(PREFIJO)) return texto

        return try {
            val datos = Base64.decode(texto.removePrefix(PREFIJO), Base64.NO_WRAP)
            if (datos.size <= IV_LEN_BYTES) return texto

            val iv = datos.copyOfRange(0, IV_LEN_BYTES)
            val cifrado = datos.copyOfRange(IV_LEN_BYTES, datos.size)

            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.DECRYPT_MODE, claveAes, GCMParameterSpec(TAG_LEN_BITS, iv))
            String(cipher.doFinal(cifrado), Charsets.UTF_8)
        } catch (_: Exception) {
            texto
        }
    }
}