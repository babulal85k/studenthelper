package com.studenthelper.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        RecruitmentEntity::class,
        SavedRecruitmentEntity::class,
        NewsNoticeEntity::class,
        DocumentVaultEntity::class,
        ReminderEntity::class,
        StudentProfileEntity::class,
        RecruitmentDocumentSpecEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class ExamSaathiDatabase : RoomDatabase() {
    abstract fun recruitmentDao(): RecruitmentDao
    abstract fun savedRecruitmentDao(): SavedRecruitmentDao
    abstract fun newsNoticeDao(): NewsNoticeDao
    abstract fun documentVaultDao(): DocumentVaultDao
    abstract fun reminderDao(): ReminderDao
    abstract fun studentProfileDao(): StudentProfileDao
    abstract fun recruitmentDocumentSpecDao(): RecruitmentDocumentSpecDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ExamSaathiDatabase =
        Room.databaseBuilder(
            context,
            ExamSaathiDatabase::class.java,
            "examsaathi_local.db"
        )
            // Destructive fallback intentionally omitted so schema updates never wipe the user's
            // encrypted Document Vault index, student profile, saved jobs, or reminders.
            // Register explicit Migration(old, new) objects here whenever bumping @Database version.
            .build()

    @Provides
    fun provideRecruitmentDao(db: ExamSaathiDatabase): RecruitmentDao = db.recruitmentDao()

    @Provides
    fun provideSavedRecruitmentDao(db: ExamSaathiDatabase): SavedRecruitmentDao = db.savedRecruitmentDao()

    @Provides
    fun provideNewsNoticeDao(db: ExamSaathiDatabase): NewsNoticeDao = db.newsNoticeDao()

    @Provides
    fun provideDocumentVaultDao(db: ExamSaathiDatabase): DocumentVaultDao = db.documentVaultDao()

    @Provides
    fun provideReminderDao(db: ExamSaathiDatabase): ReminderDao = db.reminderDao()

    @Provides
    fun provideStudentProfileDao(db: ExamSaathiDatabase): StudentProfileDao = db.studentProfileDao()

    @Provides
    fun provideRecruitmentDocumentSpecDao(db: ExamSaathiDatabase): RecruitmentDocumentSpecDao =
        db.recruitmentDocumentSpecDao()
}
