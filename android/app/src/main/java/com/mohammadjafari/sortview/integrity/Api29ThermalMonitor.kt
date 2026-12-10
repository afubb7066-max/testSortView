package com.mohammadjafari.sortview.integrity

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/** API 29+ adapter kept separate so API 26-28 never initialize the thermal listener type. */
@RequiresApi(Build.VERSION_CODES.Q)
internal class Api29ThermalMonitor(
    context: Context,
    private val onStatus: (Int) -> Unit,
) : AutoCloseable {

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val listener = PowerManager.OnThermalStatusChangedListener { status -> onStatus(status) }

    fun start() {
        val manager = powerManager ?: return
        manager.addThermalStatusListener(ContextCompat.getMainExecutor(appContext), listener)
        onStatus(manager.currentThermalStatus)
    }

    override fun close() {
        runCatching { powerManager?.removeThermalStatusListener(listener) }
    }
}
