package com.example.pastillero

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CryptoHelper {
    private const val PREFIJO_V2 = "ENC2:"
    private const val PREFIJO_LEGACY = "ENC:"
    private const val PREFIJO_KEYSTORE = "ENCS:"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"
    private const val IV_LEN_BYTES = 12
    private const val TAG_LEN_BITS = 128
    private const val PBKDF2_ITERACIONES = 65536
    private const val KEYSTORE_ALIAS = "PastilleroIoT_MasterKey"

    private val usaClaveExterna: Boolean
        get() = BuildConfig.CRYPTO_KEY.isNotBlank()

    private val clavePbkdf2: SecretKey by lazy {
        val chars = BuildConfig.CRYPTO_KEY.toCharArray()
        val salt = BuildConfig.CRYPTO_SALT.toByteArray(Charsets.UTF_8)
        val algoritmo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERACIONES, 256)
        try {
            val bytes = SecretKeyFactory.getInstance(algoritmo).generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private val claveLegacy: SecretKey by lazy {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(BuildConfig.CRYPTO_KEY.toByteArray(Charsets.UTF_8))
        SecretKeySpec(bytes, "AES")
    }

    private fun obtenerClaveKeystore(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existente = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existente != null) return existente

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    fun sha256(texto: String): String {
        val normalizado = texto.trim().lowercase()
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(normalizado.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun cifrar(textoPlano: String): String {
        val limpio = textoPlano.trim()
        if (limpio.isEmpty() ||
            limpio.startsWith(PREFIJO_V2) ||
            limpio.startsWith(PREFIJO_LEGACY) ||
            limpio.startsWith(PREFIJO_KEYSTORE)
        ) {
            return limpio
        }

        return try {
            val cipher = Cipher.getInstance(TRANSFORMACION)
            val iv: ByteArray
            val prefijo: String

            if (usaClaveExterna) {
                iv = ByteArray(IV_LEN_BYTES)
                SecureRandom().nextBytes(iv)
                cipher.init(Cipher.ENCRYPT_MODE, clavePbkdf2, GCMParameterSpec(TAG_LEN_BITS, iv))
                prefijo = PREFIJO_V2
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, obtenerClaveKeystore())
                iv = cipher.iv
                prefijo = PREFIJO_KEYSTORE
            }

            val cifrado = cipher.doFinal(limpio.toByteArray(Charsets.UTF_8))
            val combinado = ByteArray(iv.size + cifrado.size)
            System.arraycopy(iv, 0, combinado, 0, iv.size)
            System.arraycopy(cifrado, 0, combinado, iv.size, cifrado.size)

            prefijo + Base64.encodeToString(combinado, Base64.NO_WRAP)
        } catch (_: Exception) {
            limpio
        }
    }

    fun descifrar(texto: String): String {
        val (prefijo, clave) = when {
            texto.startsWith(PREFIJO_V2) && usaClaveExterna -> PREFIJO_V2 to clavePbkdf2
            texto.startsWith(PREFIJO_LEGACY) && usaClaveExterna -> PREFIJO_LEGACY to claveLegacy
            texto.startsWith(PREFIJO_KEYSTORE) -> PREFIJO_KEYSTORE to obtenerClaveKeystore()
            else -> return texto
        }

        return try {
            val datos = Base64.decode(texto.removePrefix(prefijo), Base64.NO_WRAP)
            if (datos.size <= IV_LEN_BYTES) return texto

            val iv = datos.copyOfRange(0, IV_LEN_BYTES)
            val cifrado = datos.copyOfRange(IV_LEN_BYTES, datos.size)

            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(TAG_LEN_BITS, iv))
            String(cipher.doFinal(cifrado), Charsets.UTF_8)
        } catch (_: Exception) {
            texto
        }
    }
}