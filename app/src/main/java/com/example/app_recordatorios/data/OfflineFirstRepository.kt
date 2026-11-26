package com.example.app_recordatorios.data

import com.example.app_recordatorios.Reminder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class OfflineFirstRepository(
    private val dao: ReminderDao,
    private val api: ReminderApi
) {
    // inicializamos las herramientas de firebase
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    // la UI solo lee de la base local (room)
    fun getRemindersFlow(): Flow<List<Reminder>> {
        return dao.getAllReminders().map { entities ->
            entities.map { mapToDomain(it) }
        }
    }

    // estrategia local-first
    suspend fun addReminder(reminder: Reminder) {
        // 1. guarda en room inmediatamente (marcado como pendiente)
        val entity = mapToEntity(reminder).copy(isPendingSync = true)
        dao.insert(entity)

        // 2. intenta subir a firebase firestore
        val uid = auth.currentUser?.uid
        if (uid != null) {
            try {
                db.collection("users").document(uid)
                    .collection("reminders").document(reminder.id)
                    .set(mapToDto(reminder))
                    .await() // espera a que termine de subir

                // 3. si hay red y exito quita la marca de pendiente
                dao.markAsSynced(reminder.id)

            } catch (e: Exception) {
                // falla de red: no hacemos nada. el dato ya esta a salvo en Room.
                android.util.Log.e("FIREBASE_SYNC", "Error al subir a Firestore: ${e.message}")

            }
        }
    }

    // funciones de mapeo explicitas
    private fun mapToEntity(r: Reminder) = ReminderEntity(r.id, r.title, r.category.name, r.priority.name, r.state.name, r.description)

    private fun mapToDomain(e: ReminderEntity): Reminder {
        // leemos el texto guardado y lo convertimos a clase Priority
        val mappedPriority = when (e.priority) {
            "Media" -> com.example.app_recordatorios.Priority.Medium
            "Alta" -> com.example.app_recordatorios.Priority.High
            else -> com.example.app_recordatorios.Priority.Low
        }

        // hacemos lo mismo con el estado
        val mappedState = if (e.state == "Completada") {
            com.example.app_recordatorios.ReminderState.Completed
        } else {
            com.example.app_recordatorios.ReminderState.Pending
        }

        return Reminder(
            id = e.id,
            title = e.title,
            category = com.example.app_recordatorios.Category(e.category),
            priority = mappedPriority,
            state = mappedState,
            description = e.description
        )
    }

    suspend fun clearLocalData() {
        dao.clearAllReminders()
    }

    suspend fun fetchRemindersFromCloud() {
        val uid = auth.currentUser?.uid ?: return
        try {
            val result = db.collection("users").document(uid).collection("reminders").get().await()
            for (document in result) {
                // Reconstruimos la entidad local con los datos de la nube
                val entity = ReminderEntity(
                    id = document.getString("id") ?: "",
                    title = document.getString("title") ?: "",
                    category = document.getString("category") ?: "Otros",
                    priority = document.getString("priority") ?: "Baja",
                    state = document.getString("state") ?: "Pendiente",
                    description = document.getString("description") ?: ""
                    // Si tienes el campo isPendingSync en tu entidad, agrégalo aquí como: isPendingSync = false
                )
                // Lo insertamos en Room
                dao.insert(entity)
            }
        } catch (e: Exception) {
            android.util.Log.e("FIREBASE_SYNC", "Error al descargar datos: ${e.message}")
        }
    }
    private fun mapToDto(r: Reminder) = ReminderDto(r.id, r.title, r.category.name, r.priority.name, r.state.name)
}