package com.studenthelper.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.studenthelper.app.core.data.LocaleSwitcher
import com.studenthelper.app.core.datastore.ThemeMode
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.ui.i18n.ProvideAppLocale
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import com.studenthelper.app.navigation.ExamSaathiNavHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var userPreferencesDataSource: UserPreferencesDataSource

    @Inject
    lateinit var localeSwitcher: LocaleSwitcher

    private var initialPreferences by mutableStateOf<UserPreferences?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep native splash screen on screen until DataStore loads asynchronously
        splashScreen.setKeepOnScreenCondition { initialPreferences == null }

        lifecycleScope.launch {
            val loaded = userPreferencesDataSource.userPreferences.first()
            localeSwitcher.setAppLanguage(loaded.selectedLanguage)
            initialPreferences = loaded
        }

        setContent {
            val loadedInitial = initialPreferences ?: return@setContent
            val prefs by userPreferencesDataSource.userPreferences
                .collectAsStateWithLifecycle(initialValue = loadedInitial)

            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ProvideAppLocale(language = prefs.selectedLanguage) {
                ExamSaathiTheme(
                    darkTheme = darkTheme,
                    dynamicColor = prefs.dynamicColorEnabled
                ) {
                    ExamSaathiNavHost(
                        onboardingCompleted = prefs.onboardingCompleted,
                        selectedLanguage = prefs.selectedLanguage,
                        onLanguageSelected = { language ->
                            lifecycleScope.launch {
                                localeSwitcher.setAppLanguage(language)
                            }
                        }
                    )
                }
            }
        }
    }
}
