package com.studenthelper.app.feature.profile

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.ApplicationTrackerRepository
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.data.StudentProfileRepository
import com.studenthelper.app.core.model.ApplicationStatus
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.model.EligibilityDecision
import com.studenthelper.app.core.model.QualificationLevel
import com.studenthelper.app.core.model.ReservationCategory
import com.studenthelper.app.core.model.StudentProfile
import com.studenthelper.app.core.model.SupportedLanguage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val profileRepo = mockk<StudentProfileRepository>(relaxed = true)
    private val vaultRepo = mockk<DocumentVaultRepository>(relaxed = true)
    private val trackerRepo = mockk<ApplicationTrackerRepository>(relaxed = true)
    private val recruitmentRepo = mockk<RecruitmentRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { profileRepo.observeProfile() } returns flowOf(
            StudentProfile(
                fullName = "Aarav Sharma",
                dateOfBirthIso = "2000-05-10",
                domicileStateCode = "CG",
                highestQualification = "Graduate",
                category = ReservationCategory.OBC_NCL
            )
        )
        every { vaultRepo.observeDocuments(any()) } returns flowOf(emptyList())
        every { trackerRepo.observeTrackedApplications() } returns flowOf(emptyList())
        every { recruitmentRepo.observeRecruitments(any()) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `evaluateEligibility produces deterministic ELIGIBLE decision for qualifying profile`() = runTest {
        val vm = ProfileViewModel(profileRepo, vaultRepo, trackerRepo, recruitmentRepo)

        vm.uiState.test {
            advanceUntilIdle()
            val current = expectMostRecentItem()
            vm.updateEligibilityForm {
                it.copy(
                    cutoffDateIso = "2026-08-01",
                    minAgeInput = "18",
                    maxAgeInput = "30",
                    requiredLevel = QualificationLevel.GRADUATE,
                    qualificationCompletedDateIso = "2022-06-01"
                )
            }
            vm.evaluateEligibility(current.profile, null)
            advanceUntilIdle()

            val updated = expectMostRecentItem()
            assertThat(updated.eligibilityResult).isNotNull()
            assertThat(updated.eligibilityResult!!.decision).isEqualTo(EligibilityDecision.ELIGIBLE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `importVaultDocument and saveProfile delegate to repositories and report status`() = runTest {
        val savedItem = DocumentVaultItem(
            id = "doc-1",
            title = "Passport Photo",
            category = DocumentCategory.PHOTOGRAPH,
            mimeType = "image/jpeg",
            sizeBytes = 4096,
            encryptedFileName = "doc-1.enc",
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )
        coEvery { vaultRepo.importDocument(any(), any(), any(), any()) } returns AppResult.Success(savedItem)

        val vm = ProfileViewModel(profileRepo, vaultRepo, trackerRepo, recruitmentRepo)
        vm.uiState.test {
            advanceUntilIdle()
            vm.importVaultDocument("Passport Photo", DocumentCategory.PHOTOGRAPH, "image/jpeg", byteArrayOf(1, 2, 3))
            advanceUntilIdle()
            assertThat(expectMostRecentItem().statusMessage).contains("Passport Photo")

            vm.saveProfile(
                fullName = "Aarav",
                dateOfBirthIso = "2000-05-10",
                domicileStateCode = "CG",
                preferredLanguage = SupportedLanguage.HINDI,
                highestQualification = "Graduate",
                qualificationsCsv = "B.Sc, PGDCA",
                examInterests = listOf(AuthorityCategory.SSC),
                category = ReservationCategory.OBC_NCL,
                notificationsEnabled = true
            )
            advanceUntilIdle()
            coVerify(exactly = 1) { profileRepo.saveProfile(match { it.qualifications == listOf("B.Sc", "PGDCA") }) }

            vm.updateApplicationStatus("rec-1", ApplicationStatus.APPLIED)
            vm.toggleChecklistItem("rec-1", "photo")
            advanceUntilIdle()
            coVerify(exactly = 1) { trackerRepo.updateStatus("rec-1", ApplicationStatus.APPLIED) }
            coVerify(exactly = 1) { trackerRepo.toggleChecklistItem("rec-1", "photo") }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
