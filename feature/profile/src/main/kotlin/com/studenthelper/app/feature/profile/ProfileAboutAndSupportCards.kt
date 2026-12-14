package com.studenthelper.app.feature.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.studenthelper.app.core.common.LocaleFormatter
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.StudentHelperLogoMark
import com.studenthelper.app.core.ui.i18n.LocalAppLanguage

internal const val DEVELOPER_SUPPORT_EMAIL = "madhukarbabulal5@gmail.com"

internal data class SupportFaqItem(
    @StringRes val questionRes: Int,
    @StringRes val answerRes: Int
)

internal data class AppBuildMetadata(
    val versionName: String,
    val versionCode: Long
)

internal data class PrivacyPolicySection(
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val formatArg: String? = null
)

internal val PRIVACY_POLICY_SECTIONS = listOf(
    PrivacyPolicySection(CoreUiR.string.privacy_policy_s1_title, CoreUiR.string.privacy_policy_s1_body),
    PrivacyPolicySection(CoreUiR.string.privacy_policy_s2_title, CoreUiR.string.privacy_policy_s2_body),
    PrivacyPolicySection(CoreUiR.string.privacy_policy_s3_title, CoreUiR.string.privacy_policy_s3_body),
    PrivacyPolicySection(CoreUiR.string.privacy_policy_s4_title, CoreUiR.string.privacy_policy_s4_body),
    PrivacyPolicySection(
        titleRes = CoreUiR.string.privacy_policy_s5_title,
        bodyRes = CoreUiR.string.privacy_policy_s5_body,
        formatArg = DEVELOPER_SUPPORT_EMAIL
    )
)

private val SUPPORT_FAQ_ITEMS = listOf(
    SupportFaqItem(CoreUiR.string.support_faq_q1, CoreUiR.string.support_faq_a1),
    SupportFaqItem(CoreUiR.string.support_faq_q2, CoreUiR.string.support_faq_a2),
    SupportFaqItem(CoreUiR.string.support_faq_q3, CoreUiR.string.support_faq_a3),
    SupportFaqItem(CoreUiR.string.support_faq_q4, CoreUiR.string.support_faq_a4),
    SupportFaqItem(CoreUiR.string.support_faq_q5, CoreUiR.string.support_faq_a5)
)

internal fun readAppBuildMetadata(context: Context): AppBuildMetadata = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    AppBuildMetadata(
        versionName = info.versionName ?: "1.0.0",
        versionCode = PackageInfoCompat.getLongVersionCode(info)
    )
}.getOrDefault(AppBuildMetadata(versionName = "1.0.0", versionCode = 1L))

internal fun buildDiagnosticsSummary(
    metadata: AppBuildMetadata,
    languageCode: String
): String = buildString {
    appendLine("App: StudentHelper v${metadata.versionName} (${metadata.versionCode})")
    appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
    append("Language: $languageCode")
}

internal fun buildPrivacyPolicyPlainText(
    title: String,
    updatedLine: String,
    sections: List<Pair<String, String>>
): String = buildString {
    appendLine("StudentHelper — $title")
    appendLine(updatedLine)
    appendLine()
    sections.forEachIndexed { index, (heading, body) ->
        appendLine(heading)
        appendLine(body)
        if (index < sections.lastIndex) appendLine()
    }
}

private fun copyTextToClipboard(
    context: Context,
    label: String,
    value: String,
    toastMessage: String
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}

private fun launchEmailSupport(
    context: Context,
    subject: String,
    diagnosticsBody: String,
    noEmailMessage: String
) {
    val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:$DEVELOPER_SUPPORT_EMAIL")
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, "\n\n---\n$diagnosticsBody")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(mailIntent)
    }.onFailure {
        copyTextToClipboard(
            context = context,
            label = "Support Email",
            value = DEVELOPER_SUPPORT_EMAIL,
            toastMessage = noEmailMessage
        )
    }
}

@Composable
internal fun HelpSupportCard(
    metadata: AppBuildMetadata,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    var expandedFaqIndex by remember { mutableIntStateOf(-1) }

    val emailSubject = stringResource(CoreUiR.string.support_email_subject, metadata.versionName)
    val noEmailMsg = stringResource(CoreUiR.string.support_email_no_app, DEVELOPER_SUPPORT_EMAIL)
    val diagCopiedMsg = stringResource(CoreUiR.string.support_diag_copied)
    val diagSummary = remember(metadata, language.code) {
        buildDiagnosticsSummary(metadata, language.code)
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(CoreUiR.string.support_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(CoreUiR.string.support_section_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = stringResource(CoreUiR.string.support_faq_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    SUPPORT_FAQ_ITEMS.forEachIndexed { index, item ->
                        val isExpanded = expandedFaqIndex == index
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    expandedFaqIndex = if (isExpanded) -1 else index
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(item.questionRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            AnimatedVisibility(visible = isExpanded) {
                                Text(
                                    text = stringResource(item.answerRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                        if (index < SUPPORT_FAQ_ITEMS.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        launchEmailSupport(
                            context = context,
                            subject = emailSubject,
                            diagnosticsBody = diagSummary,
                            noEmailMessage = noEmailMsg
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(CoreUiR.string.support_btn_email),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        copyTextToClipboard(
                            context = context,
                            label = "StudentHelper Diagnostics",
                            value = diagSummary,
                            toastMessage = diagCopiedMsg
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(CoreUiR.string.support_btn_copy_diag),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutDeveloperCard(
    metadata: AppBuildMetadata,
    onViewPrivacyPolicy: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val langTag = LocalAppLanguage.current.code
    val buildNumberText = remember(metadata.versionCode, langTag) {
        LocaleFormatter.formatCount(metadata.versionCode.toInt(), langTag)
    }
    val emailCopiedMsg = stringResource(CoreUiR.string.support_email_copied)

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(CoreUiR.string.about_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudentHelperLogoMark(size = 48.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(CoreUiR.string.brand_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        VersionPill(stringResource(CoreUiR.string.about_version_badge, metadata.versionName))
                        VersionPill(stringResource(CoreUiR.string.about_build_code, buildNumberText))
                    }
                }
            }

            Text(
                text = stringResource(CoreUiR.string.about_app_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    DeveloperInfoRow(
                        icon = Icons.Outlined.Person,
                        label = stringResource(CoreUiR.string.about_developer_label),
                        value = stringResource(CoreUiR.string.about_developer_name)
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    DeveloperInfoRow(
                        icon = Icons.Outlined.Email,
                        label = stringResource(CoreUiR.string.about_email_label),
                        value = DEVELOPER_SUPPORT_EMAIL,
                        actionIcon = Icons.Outlined.ContentCopy,
                        actionContentDescription = stringResource(CoreUiR.string.about_email_label),
                        onClick = {
                            copyTextToClipboard(
                                context = context,
                                label = "Support Email",
                                value = DEVELOPER_SUPPORT_EMAIL,
                                toastMessage = emailCopiedMsg
                            )
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    DeveloperInfoRow(
                        icon = Icons.Outlined.PrivacyTip,
                        label = stringResource(CoreUiR.string.privacy_policy_title),
                        value = stringResource(CoreUiR.string.privacy_policy_view_btn),
                        actionIcon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        actionContentDescription = stringResource(CoreUiR.string.privacy_policy_view_btn),
                        onClick = onViewPrivacyPolicy
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = stringResource(CoreUiR.string.about_stack_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(CoreUiR.string.about_stack_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = stringResource(CoreUiR.string.about_license_footer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VersionPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DeveloperInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    actionIcon: ImageVector? = null,
    actionContentDescription: String? = null,
    onClick: (() -> Unit)? = null
) {
    val rowModifier = Modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 12.dp, vertical = 10.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        if (actionIcon != null && onClick != null) {
            IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = actionIcon,
                    contentDescription = actionContentDescription,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun PrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val policyTitle = stringResource(CoreUiR.string.privacy_policy_title)
    val policyUpdated = stringResource(CoreUiR.string.privacy_policy_updated)
    val copiedToast = stringResource(CoreUiR.string.privacy_policy_copied)
    val resolvedSections = PRIVACY_POLICY_SECTIONS.map { section ->
        val heading = stringResource(section.titleRes)
        val body = if (section.formatArg != null) {
            stringResource(section.bodyRes, section.formatArg)
        } else {
            stringResource(section.bodyRes)
        }
        heading to body
    }

    BackHandler(onBack = onDismiss)

    // In-window modal overlay ensures immediate rendering across Android versions without separate DialogWindow stall
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PrivacyTip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = policyTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = policyUpdated,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    resolvedSections.forEach { (heading, body) ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = heading,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val plainText = buildPrivacyPolicyPlainText(
                                title = policyTitle,
                                updatedLine = policyUpdated,
                                sections = resolvedSections
                            )
                            copyTextToClipboard(
                                context = context,
                                label = policyTitle,
                                value = plainText,
                                toastMessage = copiedToast
                            )
                        }
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.privacy_policy_copy_btn))
                    }
                    Button(onClick = onDismiss) {
                        Text(stringResource(CoreUiR.string.action_close))
                    }
                }
            }
        }
    }
}
