package com.studenthelper.app.feature.home

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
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

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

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
    fun `emits local encrypted vault count and default print DPI offline`() = runTest {
        val vaultRepo = mockk<DocumentVaultRepository>()
        val prefs = mockk<UserPreferencesDataSource>()

        every { vaultRepo.observeDocuments(null) } returns flowOf(
            listOf(
                DocumentVaultItem(
                    id = "doc-1",
                    title = "Passport Photo",
                    category = DocumentCategory.PHOTO,
                    mimeType = "image/jpeg",
                    sizeBytes = 42000L,
                    encryptedFileName = "doc-1.enc",
                    createdAtEpochMs = 1L,
                    updatedAtEpochMs = 1L
                )
            )
        )
        every { prefs.userPreferences } returns flowOf(UserPreferences(defaultPrintDpi = 600))

        val vm = HomeViewModel(vaultRepo, prefs)
        vm.uiState.test {
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertThat(state.vaultDocumentCount).isEqualTo(1)
            assertThat(state.defaultPrintDpi).isEqualTo(600)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
