package com.studenthelper.app.feature.onboarding

import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.data.LocaleSwitcher
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.SupportedLanguage
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val preferencesDataSource = mockk<UserPreferencesDataSource>(relaxed = true)
    private val localeSwitcher = mockk<LocaleSwitcher>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selecting language updates state and calls LocaleSwitcher`() = runTest {
        val viewModel = OnboardingViewModel(preferencesDataSource, localeSwitcher)
        viewModel.selectLanguage(SupportedLanguage.HINDI)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.selectedLanguage).isEqualTo(SupportedLanguage.HINDI)
        coVerify { localeSwitcher.setAppLanguage(SupportedLanguage.HINDI) }
    }

    @Test
    fun `completing onboarding saves state, language, and onboarding flag`() = runTest {
        val viewModel = OnboardingViewModel(preferencesDataSource, localeSwitcher)
        var finished = false

        viewModel.selectLanguage(SupportedLanguage.MARATHI)
        viewModel.selectState("MH")
        viewModel.completeOnboarding { finished = true }
        advanceUntilIdle()

        assertThat(finished).isTrue()
        coVerify { localeSwitcher.setAppLanguage(SupportedLanguage.MARATHI) }
        coVerify { preferencesDataSource.setPreferredState("MH") }
        coVerify { preferencesDataSource.setOnboardingCompleted(true) }
    }
}
