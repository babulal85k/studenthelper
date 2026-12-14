package com.studenthelper.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecruitmentDao {
    @Query("SELECT * FROM recruitments ORDER BY closingDateIso ASC")
    fun observeAll(): Flow<List<RecruitmentEntity>>

    @Query("SELECT * FROM recruitments WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<RecruitmentEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RecruitmentEntity>)

    @Query("DELETE FROM recruitments")
    suspend fun clearAll()
}

@Dao
interface SavedRecruitmentDao {
    @Query("SELECT * FROM saved_recruitments ORDER BY savedAtEpochMs DESC")
    fun observeAll(): Flow<List<SavedRecruitmentEntity>>

    @Query("SELECT * FROM saved_recruitments WHERE recruitmentId = :recruitmentId LIMIT 1")
    suspend fun getById(recruitmentId: String): SavedRecruitmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedRecruitmentEntity)

    @Query("DELETE FROM saved_recruitments WHERE recruitmentId = :recruitmentId")
    suspend fun deleteById(recruitmentId: String)
}

@Dao
interface NewsNoticeDao {
    @Query("SELECT * FROM news_notices ORDER BY publishedAtIso DESC")
    fun observeAll(): Flow<List<NewsNoticeEntity>>

    @Query("SELECT * FROM news_notices WHERE type = :type ORDER BY publishedAtIso DESC")
    fun observeByType(type: String): Flow<List<NewsNoticeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<NewsNoticeEntity>)
}

@Dao
interface DocumentVaultDao {
    @Query("SELECT * FROM document_vault ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<DocumentVaultEntity>>

    @Query("SELECT * FROM document_vault WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentVaultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DocumentVaultEntity)

    @Query("UPDATE document_vault SET title = :newTitle, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, newTitle: String, updatedAt: Long)

    @Query("DELETE FROM document_vault WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM deadline_reminders WHERE isCancelled = 0 ORDER BY triggerAtEpochMs ASC")
    fun observeActive(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reminder: ReminderEntity)

    @Query("UPDATE deadline_reminders SET isCancelled = 1 WHERE recruitmentId = :recruitmentId")
    suspend fun cancelForRecruitment(recruitmentId: String)

    @Query("DELETE FROM deadline_reminders WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface StudentProfileDao {
    @Query("SELECT * FROM student_profile WHERE id = 'local-student' LIMIT 1")
    fun observeProfile(): Flow<StudentProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: StudentProfileEntity)

    @Query("DELETE FROM student_profile")
    suspend fun clear()
}

@Dao
interface RecruitmentDocumentSpecDao {
    @Query("SELECT * FROM recruitment_document_specs WHERE recruitmentId = :recruitmentId")
    fun observeForRecruitment(recruitmentId: String): Flow<List<RecruitmentDocumentSpecEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RecruitmentDocumentSpecEntity>)
}
