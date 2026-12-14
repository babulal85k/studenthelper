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
    fun onboardingScreenDisplaysAllPrimaryActionsAndHandlesContinue() {
        var continued = false
        composeRule.setContent {
            ExamSaathiTheme {
                OnboardingScreen(
                    uiState = OnboardingUiState(
                        selectedLanguage = SupportedLanguage.ENGLISH,
                        selectedStateCode = "IN"
                    ),
                    onSelectLanguage = {},
                    onSelectState = {},
                    onContinue = { continued = true },
                    onSkip = {}
                )
            }
        }

        composeRule.onNodeWithText("StudentHelper").assertIsDisplayed()
        composeRule.onNodeWithText("Continue to StudentHelper")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(continued)
        composeRule.onNodeWithText("Skip for now")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
