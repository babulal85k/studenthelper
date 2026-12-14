package com.studenthelper.app.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.ApplicationTrackerRepository
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.data.RecruitmentFilter
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.data.StudentProfileRepository
import com.studenthelper.app.core.model.ApplicationStatus
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.DeterministicEligibilityEngine
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.model.EligibilityInput
import com.studenthelper.app.core.model.EligibilityResult
import com.studenthelper.app.core.model.EligibilityRuleSet
import com.studenthelper.app.core.model.QualificationLevel
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.ReservationCategory
import com.studenthelper.app.core.model.StudentProfile
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.model.TrackedApplication
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ProfileTab(val label: String) {
    PROFILE("Profile"),
    VAULT("Vault"),
    ELIGIBILITY("Eligibility"),
    TRACKER("Saved")
}

data class CustomEligibilityForm(
    val selectedRecruitmentId: String? = null,
    val cutoffDateIso: String = "2026-08-01",
    val minAgeInput: String = "18",
    val maxAgeInput: String = "30",
    val requiredLevel: QualificationLevel = QualificationLevel.GRADUATE,
    val subjectsInput: String = "",
    val marksInput: String = "",
    val minMarksInput: String = "",
    val qualificationCompletedDateIso: String = "",
    val experienceInput: String = "",
    val minExperienceInput: String = ""
)

data class ProfileUiState(
    val activeTab: ProfileTab = ProfileTab.PROFILE,
    val profile: StudentProfile = StudentProfile(),
    val documents: List<DocumentVaultItem> = emptyList(),
    val selectedVaultCategory: DocumentCategory? = null,
    val trackedApplications: List<TrackedApplication> = emptyList(),
    val availableRecruitments: List<Recruitment> = emptyList(),
    val eligibilityForm: CustomEligibilityForm = CustomEligibilityForm(),
    val eligibilityResult: EligibilityResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profileRepository: StudentProfileRepository,
    private val vaultRepository: DocumentVaultRepository,
    private val trackerRepository: ApplicationTrackerRepository,
    recruitmentRepository: RecruitmentRepository
) : ViewModel() {

    private val activeTabFlow = MutableStateFlow(ProfileTab.PROFILE)
    private val selectedVaultCategoryFlow = MutableStateFlow<DocumentCategory?>(null)
    private val eligibilityFormFlow = MutableStateFlow(CustomEligibilityForm())
    private val eligibilityResultFlow = MutableStateFlow<EligibilityResult?>(null)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProfileUiState> = combine(
        activeTabFlow,
        profileRepository.observeProfile(),
        vaultRepository.observeDocuments(),
        selectedVaultCategoryFlow,
        trackerRepository.observeTrackedApplications(),
        recruitmentRepository.observeRecruitments(RecruitmentFilter()),
        eligibilityFormFlow,
        eligibilityResultFlow,
        statusMessageFlow,
        errorMessageFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allDocs = values[2] as List<DocumentVaultItem>
        val selectedCat = values[3] as DocumentCategory?
        val filteredDocs = if (selectedCat == null) allDocs else allDocs.filter { it.category == selectedCat }

        @Suppress("UNCHECKED_CAST")
        ProfileUiState(
            activeTab = values[0] as ProfileTab,
            profile = values[1] as StudentProfile,
            documents = filteredDocs,
            selectedVaultCategory = selectedCat,
            trackedApplications = values[4] as List<TrackedApplication>,
            availableRecruitments = values[5] as List<Recruitment>,
            eligibilityForm = values[6] as CustomEligibilityForm,
            eligibilityResult = values[7] as EligibilityResult?,
            statusMessage = values[8] as String?,
            errorMessage = values[9] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfileUiState()
    )

    fun selectTab(tab: ProfileTab) {
        activeTabFlow.value = tab
    }

    fun clearMessages() {
        statusMessageFlow.value = null
        errorMessageFlow.value = null
    }

    fun saveProfile(
        fullName: String,
        dateOfBirthIso: String?,
        domicileStateCode: String?,
        preferredLanguage: SupportedLanguage,
        highestQualification: String?,
        qualificationsCsv: String,
        examInterests: List<AuthorityCategory>,
        category: ReservationCategory?,
        notificationsEnabled: Boolean
    ) {
        viewModelScope.launch {
            val qualifications = qualificationsCsv
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val updated = StudentProfile(
                fullName = fullName.trim(),
                dateOfBirthIso = dateOfBirthIso?.trim()?.ifBlank { null },
                domicileStateCode = domicileStateCode?.trim()?.ifBlank { null },
                preferredLanguage = preferredLanguage,
                highestQualification = highestQualification?.trim()?.ifBlank { null },
                qualifications = qualifications,
                examInterests = examInterests,
                category = category,
                notificationsEnabled = notificationsEnabled
            )
            profileRepository.saveProfile(updated)
            errorMessageFlow.value = null
            statusMessageFlow.value = "Profile saved locally on device."
        }
    }

    fun selectVaultCategory(category: DocumentCategory?) {
        selectedVaultCategoryFlow.value = category
    }

    fun importVaultDocument(
        title: String,
        category: DocumentCategory,
        mimeType: String,
        bytes: ByteArray
    ) {
        viewModelScope.launch {
            when (val res = vaultRepository.importDocument(title, category, mimeType, bytes)) {
                is AppResult.Success -> {
                    errorMessageFlow.value = null
                    statusMessageFlow.value = "Encrypted and stored '${res.data.title}' in local vault."
                }
                is AppResult.Error -> {
                    statusMessageFlow.value = null
                    errorMessageFlow.value = res.message
                }
                AppResult.Loading -> Unit
            }
        }
    }

    fun renameVaultDocument(id: String, newTitle: String) {
        viewModelScope.launch {
            when (val res = vaultRepository.renameDocument(id, newTitle)) {
                is AppResult.Success -> {
                    errorMessageFlow.value = null
                    statusMessageFlow.value = "Document renamed."
                }
                is AppResult.Error -> errorMessageFlow.value = res.message
                AppResult.Loading -> Unit
            }
        }
    }

    fun deleteVaultDocument(id: String) {
        viewModelScope.launch {
            when (val res = vaultRepository.deleteDocument(id)) {
                is AppResult.Success -> {
                    errorMessageFlow.value = null
                    statusMessageFlow.value = "Encrypted file permanently deleted from device."
                }
                is AppResult.Error -> errorMessageFlow.value = res.message
                AppResult.Loading -> Unit
            }
        }
    }

    suspend fun decryptDocumentForExport(id: String): AppResult<ByteArray> =
        vaultRepository.decryptDocument(id)

    fun updateEligibilityForm(transform: (CustomEligibilityForm) -> CustomEligibilityForm) {
        eligibilityFormFlow.update(transform)
    }

    fun evaluateEligibility(
        profile: StudentProfile,
        selectedRecruitment: Recruitment?
    ) {
        val form = eligibilityFormFlow.value
        val subjects = form.subjectsInput.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val input = EligibilityInput(
            dateOfBirthIso = profile.dateOfBirthIso,
            highestQualification = profile.highestQualification,
            qualifications = profile.qualifications,
            subjects = subjects,
            marksPercentage = form.marksInput.toDoubleOrNull(),
            qualificationCompletedDateIso = form.qualificationCompletedDateIso.trim().ifBlank { null },
            category = profile.category,
            domicileStateCode = profile.domicileStateCode,
            experienceYears = form.experienceInput.toDoubleOrNull()
        )

        val rules = if (selectedRecruitment != null) {
            DeterministicEligibilityEngine.ruleSetFromRecruitment(selectedRecruitment)
        } else {
            EligibilityRuleSet(
                recruitmentId = "custom-check",
                cutoffDateIso = form.cutoffDateIso.trim().ifBlank { null },
                minAgeYears = form.minAgeInput.toIntOrNull(),
                maxAgeYears = form.maxAgeInput.toIntOrNull(),
                categoryAgeRelaxations = mapOf(
                    ReservationCategory.OBC_NCL to 3,
                    ReservationCategory.SC to 5,
                    ReservationCategory.ST to 5,
                    ReservationCategory.PWBD to 10,
                    ReservationCategory.EX_SERVICEMEN to 5
                ),
                requiredQualificationLevel = form.requiredLevel,
                minMarksPercentage = form.minMarksInput.toDoubleOrNull(),
                minExperienceYears = form.minExperienceInput.toDoubleOrNull(),
                qualificationCompletionCutoffIso = form.cutoffDateIso.trim().ifBlank { null }
            )
        }

        eligibilityResultFlow.value = DeterministicEligibilityEngine.evaluate(input, rules)
    }

    fun updateApplicationStatus(recruitmentId: String, status: ApplicationStatus) {
        viewModelScope.launch {
            trackerRepository.updateStatus(recruitmentId, status)
        }
    }

    fun toggleChecklistItem(recruitmentId: String, itemId: String) {
        viewModelScope.launch {
            trackerRepository.toggleChecklistItem(recruitmentId, itemId)
        }
    }

    fun updateApplicationNotes(recruitmentId: String, notes: String?) {
        viewModelScope.launch {
            trackerRepository.updateNotes(recruitmentId, notes)
            statusMessageFlow.value = "Application note saved."
        }
    }

    fun removeTrackedApplication(recruitmentId: String) {
        viewModelScope.launch {
            trackerRepository.removeTrackedApplication(recruitmentId)
            statusMessageFlow.value = "Removed from saved tracker."
        }
    }
}
