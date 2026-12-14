package com.studenthelper.app.core.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.SupportedLanguage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface LocaleSwitcher {
    fun observeLanguage(): Flow<SupportedLanguage> = flowOf(SupportedLanguage.ENGLISH)
    suspend fun currentLanguage(): SupportedLanguage = SupportedLanguage.ENGLISH
    suspend fun setAppLanguage(language: SupportedLanguage)
}

@Singleton
class AppCompatLocaleSwitcher @Inject constructor(
    private val preferencesDataSource: UserPreferencesDataSource
) : LocaleSwitcher {
    override fun observeLanguage(): Flow<SupportedLanguage> =
        preferencesDataSource.userPreferences
            .map { it.selectedLanguage }
            .distinctUntilChanged()

    override suspend fun currentLanguage(): SupportedLanguage =
        preferencesDataSource.userPreferences.first().selectedLanguage

    override suspend fun setAppLanguage(language: SupportedLanguage) {
        preferencesDataSource.setLanguage(language)
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (currentTags.equals(language.code, ignoreCase = true) ||
            (currentTags.isBlank() && language == SupportedLanguage.ENGLISH)
        ) {
            return
        }
        val locales = LocaleListCompat.forLanguageTags(language.code)
        AppCompatDelegate.setApplicationLocales(locales)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LocaleModule {
    @Binds
    @Singleton
    abstract fun bindLocaleSwitcher(impl: AppCompatLocaleSwitcher): LocaleSwitcher
}
