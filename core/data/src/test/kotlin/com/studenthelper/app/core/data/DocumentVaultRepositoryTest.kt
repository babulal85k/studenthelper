package com.studenthelper.app.core.data

import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.database.DocumentVaultDao
import com.studenthelper.app.core.database.DocumentVaultEntity
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.security.CryptoManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentVaultRepositoryTest {

    @Test
    fun `imports, encrypts, decrypts, renames, and deletes local vault documents offline`() = runTest {
        val tempDir = Files.createTempDirectory("vault_test").toFile()
        val fakeDao = InMemoryDocumentVaultDao()
        val fakeCrypto = XorTestCryptoManager()
        val repo = EncryptedDocumentVaultRepository(
            vaultDao = fakeDao,
            cryptoManager = fakeCrypto,
            vaultDir = tempDir,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        val payload = "Aadhaar_Front_PNG_Bytes".toByteArray()
        val imported = repo.importDocument(
            title = "Aadhaar Card",
            category = DocumentCategory.ID_PROOF,
            mimeType = "image/png",
            plainBytes = payload
        )
        assertThat(imported).isInstanceOf(AppResult.Success::class.java)
        val item = (imported as AppResult.Success).data

        val observed = repo.observeDocuments(DocumentCategory.ID_PROOF).first()
        assertThat(observed).hasSize(1)
        assertThat(observed.single().title).isEqualTo("Aadhaar Card")

        // Verify stored bytes on disk are encrypted (not plaintext)
        val encryptedFile = File(tempDir, item.encryptedFileName)
        assertThat(encryptedFile.exists()).isTrue()
        assertThat(encryptedFile.readBytes()).isNotEqualTo(payload)

        // Verify decrypt returns exact original bytes
        val decrypted = repo.decryptDocument(item.id)
        assertThat((decrypted as AppResult.Success).data).isEqualTo(payload)

        // Verify rename and delete
        assertThat(repo.renameDocument(item.id, "Aadhaar Verified")).isInstanceOf(AppResult.Success::class.java)
        assertThat(repo.observeDocuments().first().single().title).isEqualTo("Aadhaar Verified")

        assertThat(repo.deleteDocument(item.id)).isInstanceOf(AppResult.Success::class.java)
        assertThat(repo.observeDocuments().first()).isEmpty()
        assertThat(encryptedFile.exists()).isFalse()

        tempDir.deleteRecursively()
    }
}

private class InMemoryDocumentVaultDao : DocumentVaultDao {
    private val items = MutableStateFlow<List<DocumentVaultEntity>>(emptyList())

    override fun observeAll(): Flow<List<DocumentVaultEntity>> = items
    override suspend fun getById(id: String): DocumentVaultEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun upsert(entity: DocumentVaultEntity) {
        items.value = items.value.filterNot { it.id == entity.id } + entity
    }
    override suspend fun rename(id: String, title: String, updatedAt: Long) {
        items.value = items.value.map {
            if (it.id == id) it.copy(title = title, updatedAtEpochMs = updatedAt) else it
        }
    }
    override suspend fun deleteById(id: String) {
        items.value = items.value.filterNot { it.id == id }
    }
}

private class XorTestCryptoManager : CryptoManager {
    override fun encrypt(plainBytes: ByteArray): ByteArray =
        plainBytes.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

    override fun decrypt(cipherBytesWithIv: ByteArray): ByteArray =
        cipherBytesWithIv.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

    override fun encryptToFile(plainBytes: ByteArray, destination: File) {
        destination.parentFile?.mkdirs()
        destination.writeBytes(encrypt(plainBytes))
    }

    override fun decryptFromFile(source: File): ByteArray =
        decrypt(source.readBytes())
}
