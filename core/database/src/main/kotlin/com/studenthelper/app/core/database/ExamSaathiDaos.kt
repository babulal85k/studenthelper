package com.studenthelper.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentVaultDao {
    @Query("SELECT * FROM document_vault ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<DocumentVaultEntity>>

    @Query("SELECT * FROM document_vault WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentVaultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DocumentVaultEntity)

    @Query("UPDATE document_vault SET title = :title, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long)

    @Query("DELETE FROM document_vault WHERE id = :id")
    suspend fun deleteById(id: String)
}
