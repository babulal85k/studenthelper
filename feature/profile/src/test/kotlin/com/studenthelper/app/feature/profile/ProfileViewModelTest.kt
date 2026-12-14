package com.studenthelper.app.feature.profile

import android.content.Context
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.datastore.ThemeMode
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `filters local vault by category and updates offline theme and DPI settings`() = runTest {
        val tempFilesDir = Files.createTempDirectory("profile_vm_test").toFile()
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.filesDir } returns tempFilesDir

        val docs = listOf(
            DocumentVaultItem("1", "Aadhaar", DocumentCategory.ID_PROOF, "image/jpeg", 1024L, "1.enc", 1L, 1L),
            DocumentVaultItem("2", "Passport", DocumentCategory.PHOTO, "image/jpeg", 2048L, "2.enc", 2L, 2L)
        )
        val vaultRepo = mockk<DocumentVaultRepository>(relaxed = true)
        every { vaultRepo.observeDocuments(null) } returns flowOf(docs)
        val prefs = mockk<UserPreferencesDataSource>(relaxed = true)
        every { prefs.userPreferences } returns flowOf(UserPreferences())

        val vm = ProfileViewModel(ctx, vaultRepo, prefs, dispatcher)

        vm.uiState.test {
            advanceUntilIdle()
            assertThat(expectMostRecentItem().vaultDocuments).hasSize(2)

            vm.selectVaultCategory(DocumentCategory.ID_PROOF)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().vaultDocuments.map { it.title }).containsExactly("Aadhaar")

            vm.setThemeMode(ThemeMode.DARK)
            vm.setDefaultPrintDpi(600)
            advanceUntilIdle()
            coVerify { prefs.setThemeMode(ThemeMode.DARK) }
            coVerify { prefs.setDefaultPrintDpi(600) }
            cancelAndIgnoreRemainingEvents()
        }

        tempFilesDir.deleteRecursively()
    }
}
