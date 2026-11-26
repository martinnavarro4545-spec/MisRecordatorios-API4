package com.example.app_recordatorios.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// entidad (mapeo a tabla)
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val priority: String,
    val state: String,
    val description: String?,
    val isPendingSync: Boolean = false // marca para el modo offline
)

// DAO (consultas)
@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY title ASC")
    fun getAllReminders(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity)

    @Query("UPDATE reminders SET isPendingSync = 0 WHERE id = :id")
    suspend fun markAsSynced(id: String)

    @Query("DELETE FROM reminders")
    suspend fun clearAllReminders()
}

// base de datos
@Database(entities = [ReminderEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reminderDao(): ReminderDao
}