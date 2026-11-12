package com.os11.app.service.reminder

/** A reminder as the UI layer sees it. [remindAt] is a stored UTC instant in ISO 8601. */
data class ReminderItem(val id: String, val taskId: String, val remindAt: String)
