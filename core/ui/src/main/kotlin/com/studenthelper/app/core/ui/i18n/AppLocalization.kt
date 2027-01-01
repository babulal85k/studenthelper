package com.studenthelper.app.core.ui.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.LayoutDirection
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R
import com.studenthelper.app.core.ui.components.DetectedImageType
import com.studenthelper.app.core.ui.components.FocusStatus
import com.studenthelper.app.core.ui.components.LightingStatus
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import com.studenthelper.app.core.ui.components.CameraQualityState
import java.util.Locale

val LocalAppLanguage = staticCompositionLocalOf { SupportedLanguage.ENGLISH }

/**
 * Wraps the hosting Activity/Context while overriding [getResources] with locale-specific
 * resources. Because `baseContext` still points directly to the Activity, `hiltViewModel()`,
 * Compose's `HiltViewModelFactory`, permissions, and `startActivity` keep working seamlessly.
 */
private class LocalizedContextWrapper(
    base: Context,
    private val localizedResources: Resources
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedResources
}

/**
 * Unwraps any [ContextWrapper] chain (including [LocalizedContextWrapper]) to locate
 * the hosting [Activity] for APIs such as ML Kit Document Scanner or Android PrintManager.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Builds a locale-configured [Context] anchored to [language] using its BCP 47 tag.
 * Guarantees resource resolution for central, state, and three-letter ISO 639-3 languages
 * such as Chhattisgarhi (`hne` -> `values-b+hne`) as well as Urdu RTL (`ur` -> `values-ur`)
 * without requiring destructive Activity restarts during active editing sessions.
 */
fun Context.localizedFor(language: SupportedLanguage): Context {
    val locale = Locale.forLanguageTag(language.bcp47Tag)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLocales(LocaleList(locale))
    // Force RTL exclusively for Urdu; keep all other 13 supported languages LTR.
    val directionLocale = if (language.isRtl) locale else Locale.ENGLISH
    config.setLayoutDirection(directionLocale)
    val configContext = createConfigurationContext(config)
    return LocalizedContextWrapper(this, configContext.resources)
}

/**
 * Wraps the Compose hierarchy so `stringResource(...)`, `pluralStringResource(...)`,
 * `LocalContext.current`, `LocalResources.current`, `LocalConfiguration.current`, and
 * `LocalLayoutDirection` immediately reflect [language] with zero Activity teardown
 * while keeping the underlying Activity intact in the ContextWrapper chain.
 */
@Composable
fun ProvideAppLocale(
    language: SupportedLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        baseContext.localizedFor(language)
    }
    val localizedConfig = remember(localizedContext) {
        Configuration(localizedContext.resources.configuration)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalResources provides localizedContext.resources,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}

@StringRes
fun DocumentCategory.labelRes(): Int = when (this) {
    DocumentCategory.PHOTO -> R.string.cat_photo
    DocumentCategory.SIGNATURE -> R.string.cat_signature
    DocumentCategory.ID_PROOF -> R.string.cat_id_proof
    DocumentCategory.CERTIFICATE -> R.string.cat_certificate
    DocumentCategory.PRINT_SHEET -> R.string.cat_print_sheet
    DocumentCategory.OTHER -> R.string.cat_other
}

@StringRes
fun PhotoEnhancePreset.labelRes(): Int = when (this) {
    PhotoEnhancePreset.NONE -> R.string.enhance_none
    PhotoEnhancePreset.AUTO_ENHANCE -> R.string.enhance_auto
    PhotoEnhancePreset.PASSPORT_STUDIO -> R.string.enhance_passport
    PhotoEnhancePreset.DOCUMENT_CRISP -> R.string.enhance_doc_crisp
    PhotoEnhancePreset.VIVID_COLOR -> R.string.enhance_vivid
}

@StringRes
fun DetectedImageType.labelRes(): Int = when (this) {
    DetectedImageType.DOCUMENT -> R.string.detected_document
    DetectedImageType.PERSON_PHOTO -> R.string.detected_person
    DetectedImageType.GENERAL -> R.string.detected_general
}

@StringRes
fun LightingStatus.labelRes(): Int = when (this) {
    LightingStatus.TOO_DARK -> R.string.lighting_too_dark
    LightingStatus.DIM -> R.string.lighting_dim
    LightingStatus.TOO_BRIGHT -> R.string.lighting_too_bright
    LightingStatus.UNEVEN_SHADOW -> R.string.lighting_uneven
    LightingStatus.GOOD -> R.string.lighting_good
}

@StringRes
fun FocusStatus.labelRes(): Int = when (this) {
    FocusStatus.MOVING -> R.string.focus_moving
    FocusStatus.BLURRY -> R.string.focus_blurry
    FocusStatus.SOFT -> R.string.focus_soft
    FocusStatus.SHARP -> R.string.focus_sharp
}

@StringRes
fun CameraQualityState.guidanceRes(): Int = when {
    !hasAnalyzedFrame -> R.string.guidance_checking
    focusStatus == FocusStatus.MOVING -> R.string.guidance_hold_steady
    lightingStatus == LightingStatus.TOO_DARK -> R.string.guidance_too_dark
    lightingStatus == LightingStatus.TOO_BRIGHT -> R.string.guidance_too_bright
    lightingStatus == LightingStatus.UNEVEN_SHADOW -> R.string.guidance_uneven
    focusStatus == FocusStatus.BLURRY -> R.string.guidance_blurry
    lightingStatus == LightingStatus.DIM -> R.string.guidance_dim
    focusStatus == FocusStatus.SOFT -> R.string.guidance_soft
    else -> R.string.guidance_good
}
