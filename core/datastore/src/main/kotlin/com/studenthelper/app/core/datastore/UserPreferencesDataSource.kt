package com.studenthelper.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.studenthelper.app.core.model.SupportedLanguage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "examsaathi_user_preferences"
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val selectedLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val preferredStateCode: String = "IN",
    val remindersEnabled: Boolean = true,
    val cloudBackupConsentGranted: Boolean = false,
    val analyticsConsentGranted: Boolean = false
)

@Singleton
class UserPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    val userPreferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
                selectedLanguage = SupportedLanguage.fromCode(prefs[Keys.LANGUAGE_CODE]),
                themeMode = prefs[Keys.THEME_MODE]?.let {
                    runCatching { ThemeMode.valueOf(it) }.getOrNull()
                } ?: ThemeMode.SYSTEM,
                dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: true,
                preferredStateCode = prefs[Keys.PREFERRED_STATE] ?: "IN",
                remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
                cloudBackupConsentGranted = prefs[Keys.CLOUD_BACKUP_CONSENT] ?: false,
                analyticsConsentGranted = prefs[Keys.ANALYTICS_CONSENT] ?: false
            )
        }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setLanguage(language: SupportedLanguage) {
        dataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setPreferredState(stateCode: String) {
        dataStore.edit { it[Keys.PREFERRED_STATE] = stateCode }
    }

    suspend fun setCloudBackupConsent(granted: Boolean) {
        dataStore.edit { it[Keys.CLOUD_BACKUP_CONSENT] = granted }
    }

    suspend fun setAnalyticsConsent(granted: Boolean) {
        dataStore.edit { it[Keys.ANALYTICS_CONSENT] = granted }
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PREFERRED_STATE = stringPreferencesKey("preferred_state")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val CLOUD_BACKUP_CONSENT = booleanPreferencesKey("cloud_backup_consent")
        val ANALYTICS_CONSENT = booleanPreferencesKey("analytics_consent")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = context.userPreferencesDataStore
}
