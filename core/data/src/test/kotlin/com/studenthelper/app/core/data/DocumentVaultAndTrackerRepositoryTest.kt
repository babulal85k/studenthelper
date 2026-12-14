package com.studenthelper.app.core.data

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.database.DocumentVaultDao
import com.studenthelper.app.core.database.DocumentVaultEntity
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentEntity
import com.studenthelper.app.core.model.ApplicationStatus
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.security.CryptoManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentVaultAndTrackerRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()

    private val xorCrypto = object : CryptoManager {
        override fun encrypt(plainBytes: ByteArray): ByteArray =
            plainBytes.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(cipherBytesWithIv: ByteArray): ByteArray =
            cipherBytesWithIv.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun encryptToFile(plainBytes: ByteArray, destination: File) {
            destination.parentFile?.mkdirs()
            destination.writeBytes(encrypt(plainBytes))
        }

        override fun decryptFromFile(source: File): ByteArray = decrypt(source.readBytes())
    }

    @Test
    fun `vault encrypts on import, decrypts on user request, and removes encrypted file on delete`() = runTest {
        val vaultDir = tempFolder.newFolder("vault")
        val dao = mockk<DocumentVaultDao>(relaxed = true)
        val savedEntity = slot<DocumentVaultEntity>()
        coEvery { dao.upsert(capture(savedEntity)) } returns Unit

        val repo = EncryptedDocumentVaultRepository(dao, xorCrypto, vaultDir, dispatcher)
        val plainBytes = "Sensitive Mark Sheet PDF Content".toByteArray()

        val imported = repo.importDocument(
            title = "10th Marksheet",
            category = DocumentCategory.EDUCATIONAL_CERTIFICATE,
            mimeType = "application/pdf",
            plainBytes = plainBytes
        )

        assertThat(imported).isInstanceOf(AppResult.Success::class.java)
        val item = (imported as AppResult.Success).data
        val encryptedFile = File(vaultDir, item.encryptedFileName)
        assertThat(encryptedFile.exists()).isTrue()
        // Verify stored file bytes are NOT plaintext
        assertThat(encryptedFile.readBytes()).isNotEqualTo(plainBytes)

        coEvery { dao.getById(item.id) } returns savedEntity.captured
        val decrypted = repo.decryptDocument(item.id)
        assertThat(decrypted).isInstanceOf(AppResult.Success::class.java)
        assertThat((decrypted as AppResult.Success).data).isEqualTo(plainBytes)

        val deleted = repo.deleteDocument(item.id)
        assertThat(deleted).isInstanceOf(AppResult.Success::class.java)
        assertThat(encryptedFile.exists()).isFalse()
        coVerify(exactly = 1) { dao.deleteById(item.id) }
    }

    @Test
    fun `vault rejects empty title or empty bytes`() = runTest {
        val repo = EncryptedDocumentVaultRepository(
            mockk(relaxed = true),
            xorCrypto,
            tempFolder.newFolder("vault_empty"),
            dispatcher
        )
        assertThat(
            repo.importDocument(" ", DocumentCategory.PHOTOGRAPH, "image/jpeg", byteArrayOf(1, 2))
        ).isInstanceOf(AppResult.Error::class.java)
        assertThat(
            repo.importDocument("Photo", DocumentCategory.PHOTOGRAPH, "image/jpeg", byteArrayOf())
        ).isInstanceOf(AppResult.Error::class.java)
    }

    @Test
    fun `application tracker loads default checklist and toggles item status`() = runTest {
        val savedDao = mockk<SavedRecruitmentDao>(relaxed = true)
        val recruitmentDao = mockk<RecruitmentDao>(relaxed = true)

        val initialEntity = SavedRecruitmentEntity(
            recruitmentId = "rec-1",
            savedAtEpochMs = 1000L,
            applicationStatus = ApplicationStatus.SAVED.name,
            notes = null,
            checklistJson = "[]"
        )
        every { savedDao.observeAll() } returns flowOf(listOf(initialEntity))
        every { recruitmentDao.observeAll() } returns flowOf(emptyList())
        coEvery { savedDao.getById("rec-1") } returns initialEntity

        val tracker = LocalApplicationTrackerRepository(savedDao, recruitmentDao, dispatcher)

        tracker.observeTrackedApplications().test {
            val apps = awaitItem()
            assertThat(apps).hasSize(1)
            assertThat(apps.first().checklist).hasSize(5)
            assertThat(apps.first().completedChecklistCount).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }

        val updatedSlot = slot<SavedRecruitmentEntity>()
        coEvery { savedDao.upsert(capture(updatedSlot)) } returns Unit
        tracker.toggleChecklistItem("rec-1", "photo")
        assertThat(updatedSlot.captured.checklistJson).contains("\"id\":\"photo\",\"label\":\"Prepare application photograph as per official specs\",\"isDone\":true")
    }
}
