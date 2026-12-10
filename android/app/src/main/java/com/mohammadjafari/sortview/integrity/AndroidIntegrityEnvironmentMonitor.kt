package com.mohammadjafari.sortview.integrity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.mohammadjafari.sortview.media.probe.IntegrityEnvironment
import com.mohammadjafari.sortview.media.probe.IntegrityThermalStatus

/** Bridges Android battery and thermal callbacks into the platform-neutral scanner policy. */
internal class AndroidIntegrityEnvironmentMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private val listeners = linkedSetOf<(IntegrityEnvironment) -> Unit>()
    private var current = IntegrityEnvironment()
    private var started = false
    private var receiverRegistered = false
    private var thermalMonitor: Api29ThermalMonitor? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) updateBattery(intent)
        }
    }


    fun observe(listener: (IntegrityEnvironment) -> Unit): AutoCloseable {
        val shouldStart = synchronized(lock) {
            listeners.add(listener)
            if (started) false else {
                started = true
                true
            }
        }
        if (shouldStart) startPlatformMonitoring()
        runCatching { listener(snapshot()) }
        return object : AutoCloseable {
            override fun close() = remove(listener)
        }
    }

    private fun startPlatformMonitoring() {
        try {
            val sticky = ContextCompat.registerReceiver(
                appContext,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            synchronized(lock) { receiverRegistered = true }
            sticky?.let(::updateBattery)
        } catch (_: Exception) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val monitor = runCatching {
                Api29ThermalMonitor(appContext) { status ->
                    publish { it.copy(thermalStatus = IntegrityThermalStatus.fromPlatformLevel(status)) }
                }
            }.getOrNull()
            if (monitor != null) {
                synchronized(lock) { thermalMonitor = monitor }
                runCatching { monitor.start() }
            }
        }
    }

    private fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val batteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
            else -> plugged != 0
        }
        publish { it.copy(batteryPercent = batteryPercent, isCharging = charging) }
    }

    private fun publish(transform: (IntegrityEnvironment) -> IntegrityEnvironment) {
        val snapshot: IntegrityEnvironment
        val observers: List<(IntegrityEnvironment) -> Unit>
        synchronized(lock) {
            current = transform(current)
            snapshot = current
            observers = listeners.toList()
        }
        observers.forEach { listener -> runCatching { listener(snapshot) } }
    }

    private fun snapshot(): IntegrityEnvironment = synchronized(lock) { current }

    private fun remove(listener: (IntegrityEnvironment) -> Unit) {
        val shouldStop = synchronized(lock) {
            listeners.remove(listener)
            if (listeners.isEmpty() && started) {
                started = false
                true
            } else false
        }
        if (!shouldStop) return

        val unregisterReceiver = synchronized(lock) {
            receiverRegistered.also { receiverRegistered = false }
        }
        if (unregisterReceiver) runCatching { appContext.unregisterReceiver(batteryReceiver) }

        val monitor = synchronized(lock) { thermalMonitor.also { thermalMonitor = null } }
        runCatching { monitor?.close() }
    }
}
