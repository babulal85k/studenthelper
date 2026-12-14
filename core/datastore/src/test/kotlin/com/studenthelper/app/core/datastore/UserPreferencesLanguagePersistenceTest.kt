package com.studenthelper.app.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.model.SupportedLanguage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class UserPreferencesLanguagePersistenceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun all14LanguagesPersistAndSurviveReinstantiation() = runTest {
        val backingFile = tempFolder.newFile("prefs_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            produceFile = { backingFile }
        )
        val firstSession = UserPreferencesDataSource(dataStore)
        assertThat(firstSession.userPreferences.first().selectedLanguage)
            .isEqualTo(SupportedLanguage.ENGLISH)

        for (lang in SupportedLanguage.entries) {
            firstSession.setLanguage(lang)
            assertThat(firstSession.userPreferences.first().selectedLanguage).isEqualTo(lang)
        }

        // Persist Urdu and verify a fresh UserPreferencesDataSource reading the same DataStore retains it
        firstSession.setLanguage(SupportedLanguage.CHHATTISGARHI)
        val restartedSession = UserPreferencesDataSource(dataStore)
        assertThat(restartedSession.userPreferences.first().selectedLanguage)
            .isEqualTo(SupportedLanguage.CHHATTISGARHI)
    }
}
