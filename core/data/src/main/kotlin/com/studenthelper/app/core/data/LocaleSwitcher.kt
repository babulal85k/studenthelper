package com.studenthelper.app.core.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.SupportedLanguage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

interface LocaleSwitcher {
    suspend fun setAppLanguage(language: SupportedLanguage)
}

@Singleton
class AppCompatLocaleSwitcher @Inject constructor(
    private val preferencesDataSource: UserPreferencesDataSource
) : LocaleSwitcher {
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
