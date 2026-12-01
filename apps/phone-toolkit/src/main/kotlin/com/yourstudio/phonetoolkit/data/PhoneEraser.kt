package com.yourstudio.phonetoolkit.data

import com.yourstudio.shared.commonui.AppDataEraser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** "Delete all my data": speed tests, sound sessions, saved colours, ruler measurements and calibration. */
class PhoneEraser @Inject constructor(
    private val db: PhoneDatabase,
    private val calibration: CalibrationStore,
) : AppDataEraser {
    override suspend fun eraseAll() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        calibration.clear()
    }
}
