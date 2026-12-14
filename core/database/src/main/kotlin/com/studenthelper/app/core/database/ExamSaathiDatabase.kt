package com.studenthelper.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        DocumentVaultEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class ExamSaathiDatabase : RoomDatabase() {
    abstract fun documentVaultDao(): DocumentVaultDao

    companion object {
        /**
         * Safe non-destructive migration from v3 -> v4:
         * Removes recruitment/news/reminder entities from the active Room schema while leaving
         * the user's encrypted `document_vault` table completely intact and untouched.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_vault` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `encryptedFileName` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_document_vault_category` ON `document_vault` (`category`)"
                )
            }
        }
    }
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
            .addMigrations(ExamSaathiDatabase.MIGRATION_3_4)
            .build()

    @Provides
    fun provideDocumentVaultDao(db: ExamSaathiDatabase): DocumentVaultDao = db.documentVaultDao()
}
