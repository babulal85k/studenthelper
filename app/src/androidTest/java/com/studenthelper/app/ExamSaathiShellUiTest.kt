package com.studenthelper.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import com.studenthelper.app.feature.onboarding.OnboardingScreen
import com.studenthelper.app.feature.onboarding.OnboardingUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExamSaathiShellUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingScreenDisplaysOfflineUtilityActionsAndHandlesContinue() {
        var continued = false
        composeRule.setContent {
            ExamSaathiTheme {
                OnboardingScreen(
                    uiState = OnboardingUiState(
                        selectedLanguage = SupportedLanguage.ENGLISH
                    ),
                    onLanguageSelected = {},
                    onContinue = { continued = true }
                )
            }
        }

        composeRule.onNodeWithText("StudentHelper").assertIsDisplayed()
        composeRule.onNodeWithText("Get Started Offline")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(continued)
    }
}
