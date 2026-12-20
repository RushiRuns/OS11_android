package com.os11.app.platform.work

import com.os11.app.data.sync.SyncArrivals
import com.os11.app.platform.widgets.WidgetUpdateManager
import com.os11.app.service.reminder.ReminderService
import javax.inject.Inject

/** Changes from the computer can move the next reminder and change what the widgets show. */
class RefreshAfterSync @Inject constructor(
    private val reminderService: ReminderService,
    private val widgetUpdateManager: WidgetUpdateManager,
) : SyncArrivals {
    override suspend fun onRemoteChanges() {
        reminderService.reconcileAlarms()
        widgetUpdateManager.requestUpdate()
    }
}
