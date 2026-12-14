package com.studenthelper.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

interface CryptoManager {
    fun encrypt(plainBytes: ByteArray): ByteArray
    fun decrypt(cipherBytesWithIv: ByteArray): ByteArray
    fun encryptToFile(plainBytes: ByteArray, destination: File)
    fun decryptFromFile(source: File): ByteArray
}

@Singleton
class AndroidKeystoreCryptoManager @Inject constructor() : CryptoManager {

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plainBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        require(iv.size == GCM_IV_LENGTH) { "Unexpected GCM IV length: ${iv.size}" }
        val encrypted = cipher.doFinal(plainBytes)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(cipherBytesWithIv: ByteArray): ByteArray {
        require(cipherBytesWithIv.size > 2) { "Encrypted payload is too short" }
        val ivLength = cipherBytesWithIv[0].toInt() and 0xFF
        require(cipherBytesWithIv.size > 1 + ivLength) { "Corrupted encrypted payload" }
        val iv = cipherBytesWithIv.copyOfRange(1, 1 + ivLength)
        val cipherText = cipherBytesWithIv.copyOfRange(1 + ivLength, cipherBytesWithIv.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    override fun encryptToFile(plainBytes: ByteArray, destination: File) {
        val parent = destination.parentFile
        parent?.mkdirs()
        val encryptedBytes = encrypt(plainBytes)
        val tempFile = File(parent ?: destination.absoluteFile.parentFile, "${destination.name}.tmp")
        try {
            tempFile.writeBytes(encryptedBytes)
            if (destination.exists() && !destination.delete()) {
                // On filesystems where renameTo does not overwrite, fallback cleanly
                destination.writeBytes(encryptedBytes)
                tempFile.delete()
            } else if (!tempFile.renameTo(destination)) {
                destination.writeBytes(encryptedBytes)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    override fun decryptFromFile(source: File): ByteArray {
        require(source.exists()) { "Encrypted vault file not found: ${source.name}" }
        return decrypt(source.readBytes())
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "examsaathi_vault_aes_gcm_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    @Singleton
    abstract fun bindCryptoManager(impl: AndroidKeystoreCryptoManager): CryptoManager
}
