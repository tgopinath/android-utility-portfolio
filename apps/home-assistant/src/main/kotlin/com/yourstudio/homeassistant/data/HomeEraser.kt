package com.yourstudio.homeassistant.data

import com.yourstudio.homeassistant.reminders.LaundryAlarms
import com.yourstudio.shared.commonui.AppDataEraser
import com.yourstudio.shared.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** "Delete all my data": cancels every reminder and laundry alarm first, so nothing fires for data that's gone. */
@Singleton
class HomeEraser @Inject constructor(
    private val db: HomeDatabase,
    private val water: WaterSettingsStore,
    private val receipts: ReceiptStore,
    private val scheduler: ReminderScheduler,
    private val laundry: LaundryAlarms,
) : AppDataEraser {
    override suspend fun eraseAll() = withContext(Dispatchers.IO) {
        scheduler.cancelAll()
        db.dao().allTimers().forEach { laundry.cancel(it.id) }
        db.clearAllTables()
        water.clear()
        receipts.deleteAll()
    }
}
