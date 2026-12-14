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
    fun `completes offline onboarding and saves selected language`() = runTest {
        val prefs = mockk<UserPreferencesDataSource>(relaxed = true)
        val localeSwitcher = mockk<LocaleSwitcher>(relaxed = true)
        val vm = OnboardingViewModel(prefs, localeSwitcher)

        vm.selectLanguage(SupportedLanguage.HINDI)
        vm.completeOnboarding()
        advanceUntilIdle()

        assertThat(vm.uiState.value.selectedLanguage).isEqualTo(SupportedLanguage.HINDI)
        assertThat(vm.uiState.value.isCompleted).isTrue()
        coVerify { prefs.setLanguage(SupportedLanguage.HINDI) }
        coVerify { prefs.setOnboardingCompleted(true) }
    }
}
