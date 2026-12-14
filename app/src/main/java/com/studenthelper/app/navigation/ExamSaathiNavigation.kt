package com.studenthelper.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WorkOutline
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
import com.studenthelper.app.feature.assistant.AssistantRoute
import com.studenthelper.app.feature.home.HomeRoute
import com.studenthelper.app.feature.home.LiveRadarRoute
import com.studenthelper.app.feature.jobs.JobsFeedRoute
import com.studenthelper.app.feature.jobs.RecruitmentDetailRoute
import com.studenthelper.app.feature.news.ExamCalendarRoute
import com.studenthelper.app.feature.news.NewsRoute
import com.studenthelper.app.feature.onboarding.OnboardingRoute
import com.studenthelper.app.feature.profile.ProfileRoute
import com.studenthelper.app.feature.tools.ToolsHubScreen
import com.studenthelper.app.feature.tools.pdf.PdfWorkstationRoute
import com.studenthelper.app.feature.tools.photo.PhotoStudioRoute
import com.studenthelper.app.feature.tools.scanner.DocumentScannerRoute
import kotlinx.serialization.Serializable

sealed interface ExamSaathiRoute {
    @Serializable data object Onboarding : ExamSaathiRoute
    @Serializable data object Home : ExamSaathiRoute
    @Serializable data class Jobs(val initialQuery: String = "") : ExamSaathiRoute
    @Serializable data object Tools : ExamSaathiRoute
    @Serializable data object News : ExamSaathiRoute
    @Serializable data object Profile : ExamSaathiRoute
    @Serializable data class PhotoStudio(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class DocumentScanner(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data class PdfWorkstation(val initialImageUri: String? = null) : ExamSaathiRoute
    @Serializable data object ExamCalendar : ExamSaathiRoute
    @Serializable data object LiveRadar : ExamSaathiRoute
    @Serializable data object Assistant : ExamSaathiRoute
    @Serializable data class RecruitmentDetail(val recruitmentId: String) : ExamSaathiRoute
}

enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: ExamSaathiRoute
) {
    HOME(CoreUiR.string.nav_home, Icons.Outlined.Home, ExamSaathiRoute.Home),
    JOBS(CoreUiR.string.nav_jobs, Icons.Outlined.WorkOutline, ExamSaathiRoute.Jobs()),
    TOOLS(CoreUiR.string.nav_camera, Icons.Outlined.PhotoCamera, ExamSaathiRoute.Tools),
    NEWS(CoreUiR.string.nav_news, Icons.Outlined.Newspaper, ExamSaathiRoute.News),
    PROFILE(CoreUiR.string.nav_profile, Icons.Outlined.Person, ExamSaathiRoute.Profile)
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
            dest.hasRoute<ExamSaathiRoute.Jobs>() ||
            dest.hasRoute<ExamSaathiRoute.Tools>() ||
            dest.hasRoute<ExamSaathiRoute.News>() ||
            dest.hasRoute<ExamSaathiRoute.Profile>()
    } ?: onboardingCompleted

    // Remember initial startDestination so completing onboarding does not reset NavHost mid-navigation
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
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = currentDestination?.let { dest ->
                    when (destination) {
                        TopLevelDestination.HOME -> dest.hasRoute<ExamSaathiRoute.Home>()
                        TopLevelDestination.JOBS -> dest.hasRoute<ExamSaathiRoute.Jobs>()
                        TopLevelDestination.TOOLS -> dest.hasRoute<ExamSaathiRoute.Tools>()
                        TopLevelDestination.NEWS -> dest.hasRoute<ExamSaathiRoute.News>()
                        TopLevelDestination.PROFILE -> dest.hasRoute<ExamSaathiRoute.Profile>()
                    }
                } ?: false
                item(
                    icon = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = stringResource(destination.labelRes)
                        )
                    },
                    label = { Text(stringResource(destination.labelRes)) },
                    selected = selected,
                    onClick = {
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) {
        Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.fillMaxSize()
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
                            onSearchSubmit = { query ->
                                navController.navigate(ExamSaathiRoute.Jobs(initialQuery = query))
                            },
                            onOpenPhotoStudio = { navController.navigate(ExamSaathiRoute.PhotoStudio()) },
                            onOpenPdfTools = { navController.navigate(ExamSaathiRoute.PdfWorkstation()) },
                            onOpenAssistant = { navController.navigate(ExamSaathiRoute.Assistant) },
                            onOpenJobs = { navController.navigate(ExamSaathiRoute.Jobs()) },
                            onOpenRecruitmentDetail = { id ->
                                navController.navigate(ExamSaathiRoute.RecruitmentDetail(id))
                            },
                            onOpenNews = { navController.navigate(ExamSaathiRoute.News) },
                            onOpenCalendar = { navController.navigate(ExamSaathiRoute.ExamCalendar) },
                            onOpenLiveRadar = { navController.navigate(ExamSaathiRoute.LiveRadar) }
                        )
                    }

                    composable<ExamSaathiRoute.Jobs> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.Jobs>()
                        JobsFeedRoute(
                            initialQuery = args.initialQuery,
                            onOpenDetail = { id ->
                                navController.navigate(ExamSaathiRoute.RecruitmentDetail(id))
                            }
                        )
                    }

                    composable<ExamSaathiRoute.Tools> {
                        ToolsHubScreen(
                            onOpenPhotoStudio = { uri ->
                                navController.navigate(ExamSaathiRoute.PhotoStudio(initialImageUri = uri))
                            },
                            onOpenScanner = { uri ->
                                navController.navigate(ExamSaathiRoute.DocumentScanner(initialImageUri = uri))
                            },
                            onOpenPdfWorkstation = { uri ->
                                navController.navigate(ExamSaathiRoute.PdfWorkstation(initialImageUri = uri))
                            }
                        )
                    }

                    composable<ExamSaathiRoute.News> {
                        NewsRoute(
                            onOpenCalendar = { navController.navigate(ExamSaathiRoute.ExamCalendar) }
                        )
                    }

                    composable<ExamSaathiRoute.Profile> {
                        ProfileRoute(
                            selectedLanguage = selectedLanguage,
                            onLanguageSelected = onLanguageSelected,
                            onOpenRecruitment = { id ->
                                navController.navigate(ExamSaathiRoute.RecruitmentDetail(id))
                            }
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
                            initialImageUri = args.initialImageUri
                        )
                    }

                    composable<ExamSaathiRoute.PdfWorkstation> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.PdfWorkstation>()
                        PdfWorkstationRoute(
                            onBack = { navController.navigateUp() },
                            initialImageUri = args.initialImageUri
                        )
                    }

                    composable<ExamSaathiRoute.ExamCalendar> {
                        ExamCalendarRoute(
                            onBack = { navController.navigateUp() }
                        )
                    }

                    composable<ExamSaathiRoute.LiveRadar> {
                        LiveRadarRoute(
                            onBack = { navController.navigateUp() }
                        )
                    }

                    composable<ExamSaathiRoute.Assistant> {
                        AssistantRoute(
                            onBack = { navController.navigateUp() }
                        )
                    }

                    composable<ExamSaathiRoute.RecruitmentDetail> { entry ->
                        val args = entry.toRoute<ExamSaathiRoute.RecruitmentDetail>()
                        RecruitmentDetailRoute(
                            recruitmentId = args.recruitmentId,
                            onBack = { navController.navigateUp() },
                            onOpenPhotoStudio = { navController.navigate(ExamSaathiRoute.PhotoStudio()) }
                        )
                    }
                }
            }
        }
    }
}
