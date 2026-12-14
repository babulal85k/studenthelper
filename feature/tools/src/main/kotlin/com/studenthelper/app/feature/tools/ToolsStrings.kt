package com.studenthelper.app.feature.tools

import android.content.Context
import androidx.annotation.StringRes
import com.studenthelper.app.core.data.LocaleSwitcher
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.i18n.localizedFor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ToolsStrings @Inject constructor(
    @ApplicationContext private val context: Context,
    private val localeSwitcher: LocaleSwitcher
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val currentLanguage = AtomicReference(SupportedLanguage.ENGLISH)

    init {
        scope.launch {
            localeSwitcher.observeLanguage()
                .catch { /* Keep last known language safely on read failure */ }
                .collect { lang -> currentLanguage.set(lang) }
        }
    }

    fun get(@StringRes resId: Int, vararg args: Any): String {
        val localized = context.localizedFor(currentLanguage.get())
        return if (args.isEmpty()) {
            localized.getString(resId)
        } else {
            localized.getString(resId, *args)
        }
    }

    suspend fun getFresh(@StringRes resId: Int, vararg args: Any): String {
        val lang = runCatching { localeSwitcher.currentLanguage() }.getOrElse { currentLanguage.get() }
        currentLanguage.set(lang)
        val localized = context.localizedFor(lang)
        return if (args.isEmpty()) {
            localized.getString(resId)
        } else {
            localized.getString(resId, *args)
        }
    }
}
