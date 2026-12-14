package com.studenthelper.app

import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.i18n.ProvideAppLocale
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import com.studenthelper.app.feature.onboarding.OnboardingScreen
import com.studenthelper.app.feature.onboarding.OnboardingUiState
import com.studenthelper.app.feature.profile.ProfileScreen
import com.studenthelper.app.feature.profile.VaultSettingsUiState
import org.junit.Assert.assertEquals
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
            ProvideAppLocale(language = SupportedLanguage.ENGLISH) {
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
        }

        composeRule.onNodeWithText("StudentHelper").assertIsDisplayed()
        composeRule.onNodeWithText("Get Started Offline")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(continued)
    }

    @Test
    fun hindiBottomNavigationLabelsRenderValidUnicodeAndUrduUsesRtlOnly() {
        val observedDirections = mutableMapOf<SupportedLanguage, LayoutDirection>()
        val activeLangState = androidx.compose.runtime.mutableStateOf(SupportedLanguage.HINDI)

        composeRule.setContent {
            val lang = activeLangState.value
            ProvideAppLocale(language = lang) {
                ExamSaathiTheme {
                    observedDirections[lang] = LocalLayoutDirection.current
                    Text(
                        text = "${stringResource(CoreUiR.string.nav_home)}|${stringResource(CoreUiR.string.nav_camera)}|${stringResource(CoreUiR.string.nav_profile)}"
                    )
                }
            }
        }

        composeRule.onNodeWithText("होम|कैमरा|वॉल्ट").assertIsDisplayed()

        for (lang in SupportedLanguage.entries) {
            composeRule.runOnIdle { activeLangState.value = lang }
            composeRule.waitForIdle()
            val expected = if (lang == SupportedLanguage.URDU) LayoutDirection.Rtl else LayoutDirection.Ltr
            assertEquals("Direction mismatch for ${lang.code}", expected, observedDirections[lang])
        }
    }

    @Test
    fun settingsTabDisplaysHelpSupportFaqsAndAboutDeveloperInfo() {
        composeRule.setContent {
            ProvideAppLocale(language = SupportedLanguage.ENGLISH) {
                ExamSaathiTheme {
                    ProfileScreen(
                        uiState = VaultSettingsUiState(),
                        selectedLanguage = SupportedLanguage.ENGLISH,
                        onLanguageSelected = {},
                        onSelectCategory = {},
                        onAddToVault = {},
                        onShareVaultItem = {},
                        onRenameVaultItem = { _, _ -> },
                        onDeleteVaultItem = {},
                        onRefreshHistory = {},
                        onShareHistoryItem = {},
                        onDeleteHistoryItem = {},
                        onThemeModeChanged = {},
                        onDynamicColorChanged = {},
                        onDefaultPrintDpiChanged = {},
                        onDismissBanner = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Settings").performClick()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Help & Support"))
        composeRule.onNodeWithText("Help & Support").assertIsDisplayed()

        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("How do DPI, pixel dimensions, and KB/MB file-size limits work?"))
        composeRule.onNodeWithText("How do DPI, pixel dimensions, and KB/MB file-size limits work?")
            .performClick()
        composeRule.onNodeWithText("Resampling computes pixels via", substring = true)
            .assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("About & Developer"))
        composeRule.onNodeWithText("About & Developer").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Babulal Mandal"))
        composeRule.onNodeWithText("Babulal Mandal").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("madhukarbabulal5@gmail.com"))
        composeRule.onNodeWithText("madhukarbabulal5@gmail.com").assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Privacy Policy"))
        composeRule.onNodeWithText("Privacy Policy").performClick()
        composeRule.onNodeWithText("1. Zero Data Collection & 100% Offline Design").assertIsDisplayed()
        composeRule.onNodeWithText("Copy Policy").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
    }
}
