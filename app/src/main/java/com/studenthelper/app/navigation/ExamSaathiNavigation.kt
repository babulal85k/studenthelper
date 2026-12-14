package com.studenthelper.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.home.HomeRoute
import com.studenthelper.app.feature.onboarding.OnboardingRoute
import com.studenthelper.app.feature.profile.ProfileRoute
import com.studenthelper.app.feature.tools.ToolsHubScreen
import com.studenthelper.app.feature.tools.idcard.IdCardPrintStudioRoute
import com.studenthelper.app.feature.tools.pdf.PdfWorkstationRoute
import com.studenthelper.app.feature.tools.photo.PhotoStudioRoute
import com.studenthelper.app.feature.tools.photoeditor.presentation.PhotoEditorRoute
import com.studenthelper.app.feature.tools.printstudio.presentation.PrintStudioRoute
import com.studenthelper.app.feature.tools.scanner.DocumentScannerRoute
import kotlinx.serialization.Serializable

sealed interface ExamSaathiRoute {
    @Serializable data object Onboarding : ExamSaathiRoute
    @Serializable data object Home : ExamSaathiRoute
    @Serializable data object Tools : ExamSaathiRoute
    @Serializable data object VaultSettings : ExamSaathiRoute
    @Serializable data class PhotoEditor(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class PrintStudio(
        val initialImageUri: String? = null,
        val initialWidthMm: Double? = null,
        val initialHeightMm: Double? = null,
        val initialDpi: Int? = null
    ) : ExamSaathiRoute
    @Serializable data class IdCardPrintStudio(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class PhotoStudio(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class DocumentScanner(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class PdfWorkstation(val initialImageUri: String? = null) : ExamSaathiRoute
}

enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: ExamSaathiRoute
) {
    HOME(CoreUiR.string.nav_home, Icons.Outlined.Home, ExamSaathiRoute.Home),
    TOOLS(CoreUiR.string.nav_camera, Icons.Outlined.PhotoCamera, ExamSaathiRoute.Tools),
    VAULT(CoreUiR.string.nav_profile, Icons.Outlined.FolderSpecial, ExamSaathiRoute.VaultSettings)
}

@Composable
fun ExamSaathiNavHost(
    onboardingCompleted: Boolean,
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val showNavigationSuite = currentDestination?.let { dest ->
        dest.hasRoute<ExamSaathiRoute.Home>() ||
            dest.hasRoute<ExamSaathiRoute.Tools>() ||
            dest.hasRoute<ExamSaathiRoute.VaultSettings>()
    } ?: onboardingCompleted

    val startDestination: ExamSaathiRoute = remember {
        if (onboardingCompleted) ExamSaathiRoute.Home else ExamSaathiRoute.Onboarding
    }

    val adaptiveInfo = currentWindowAdaptiveInfo()
    val layoutType = if (showNavigationSuite) {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo)
    } else {
        NavigationSuiteType.None
    }

    NavigationSuiteScaffold(
        modifier = modifier.fillMaxSize(),
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = when (destination) {
                    TopLevelDestination.HOME -> currentDestination?.hasRoute<ExamSaathiRoute.Home>() == true
                    TopLevelDestination.TOOLS -> currentDestination?.hasRoute<ExamSaathiRoute.Tools>() == true
                    TopLevelDestination.VAULT -> currentDestination?.hasRoute<ExamSaathiRoute.VaultSettings>() == true
                }
                item(
                    selected = selected,
                    onClick = {
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = stringResource(destination.labelRes)
                        )
                    },
                    label = { Text(text = stringResource(destination.labelRes)) }
                )
            }
        }
    ) {
        Scaffold { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination
                ) {
                    composable<ExamSaathiRoute.Onboarding> {
                        OnboardingRoute(
                            onFinished = {
                                navController.navigate(ExamSaathiRoute.Home) {
                                    popUpTo<ExamSaathiRoute.Onboarding> { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable<ExamSaathiRoute.Home> {
                        HomeRoute(
                            onOpenPhotoEditor = { navController.navigate(ExamSaathiRoute.PhotoEditor()) },
                            onOpenPrintStudio = { navController.navigate(ExamSaathiRoute.PrintStudio()) },
                            onOpenIdCardStudio = { navController.navigate(ExamSaathiRoute.IdCardPrintStudio()) },
                            onOpenScanner = { navController.navigate(ExamSaathiRoute.DocumentScanner()) },
                            onOpenPdfWorkstation = { navController.navigate(ExamSaathiRoute.PdfWorkstation()) },
                            onOpenPhotoStudio = { navController.navigate(ExamSaathiRoute.PhotoStudio()) },
                            onOpenVaultAndSettings = {
                                navController.navigate(ExamSaathiRoute.VaultSettings) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }

                    composable<ExamSaathiRoute.Tools> {
                        ToolsHubScreen(
                            onOpenPhotoStudio = { uri ->
                                navController.navigate(ExamSaathiRoute.PhotoStudio(initialImageUri = uri))
                            },
                            onOpenPhotoEditor = { uri ->
                                navController.navigate(ExamSaathiRoute.PhotoEditor(initialImageUri = uri))
                            },
                            onOpenPrintStudio = { uri ->
                                navController.navigate(ExamSaathiRoute.PrintStudio(initialImageUri = uri))
                            },
                            onOpenIdCardStudio = { uri ->
                                navController.navigate(ExamSaathiRoute.IdCardPrintStudio(initialImageUri = uri))
                            },
                            onOpenScanner = { uri ->
                                navController.navigate(ExamSaathiRoute.DocumentScanner(initialImageUri = uri))
                            },
                            onOpenPdfWorkstation = { uri ->
                                navController.navigate(ExamSaathiRoute.PdfWorkstation(initialImageUri = uri))
                            }
                        )
                    }

                    composable<ExamSaathiRoute.VaultSettings> {
                        ProfileRoute(
                            selectedLanguage = selectedLanguage,
                            onLanguageSelected = onLanguageSelected
                        )
                    }

                    composable<ExamSaathiRoute.PhotoEditor> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.PhotoEditor>()
                        PhotoEditorRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri,
                            onOpenInPrintStudio = { uri, wMm, hMm, dpi ->
                                navController.navigate(
                                    ExamSaathiRoute.PrintStudio(
                                        initialImageUri = uri,
                                        initialWidthMm = wMm,
                                        initialHeightMm = hMm,
                                        initialDpi = dpi
                                    )
                                )
                            }
                        )
                    }

                    composable<ExamSaathiRoute.PrintStudio> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.PrintStudio>()
                        PrintStudioRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri,
                            initialWidthMm = args.initialWidthMm,
                            initialHeightMm = args.initialHeightMm,
                            initialDpi = args.initialDpi
                        )
                    }

                    composable<ExamSaathiRoute.IdCardPrintStudio> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.IdCardPrintStudio>()
                        IdCardPrintStudioRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri
                        )
                    }

                    composable<ExamSaathiRoute.PhotoStudio> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.PhotoStudio>()
                        PhotoStudioRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri
                        )
                    }

                    composable<ExamSaathiRoute.DocumentScanner> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.DocumentScanner>()
                        DocumentScannerRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri,
                            onOpenPrintStudio = { uri ->
                                navController.navigate(ExamSaathiRoute.PrintStudio(initialImageUri = uri))
                            }
                        )
                    }

                    composable<ExamSaathiRoute.PdfWorkstation> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.PdfWorkstation>()
                        PdfWorkstationRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri
                        )
                    }
                }
            }
        }
    }
}
