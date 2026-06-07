package com.example.autoclicker.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScriptDao {
    @Query("SELECT * FROM scripts ORDER BY createdAt DESC")
    fun getAll(): Flow<List<ScriptEntity>>

    @Insert
    suspend fun insert(script: ScriptEntity): Long

    @Delete
    suspend fun delete(script: ScriptEntity)

    @Query("SELECT * FROM scripts WHERE id = :id")
    suspend fun getById(id: Long): ScriptEntity?

    @Query("UPDATE scripts SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)
}
