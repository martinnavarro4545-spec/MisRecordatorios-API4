package com.example.app_recordatorios.data

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

// DTO: objeto de transferencia de red
data class ReminderDto(
    val id: String, val title: String, val category: String, val priority: String, val state: String
)

interface ReminderApi {
    @POST("/reminders")
    suspend fun syncReminder(@Body reminder: ReminderDto): Response<Unit>
}