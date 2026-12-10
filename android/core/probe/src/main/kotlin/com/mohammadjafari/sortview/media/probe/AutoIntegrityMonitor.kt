package com.mohammadjafari.sortview.media.probe

/** Thermal level reported by Android, represented without an Android dependency. */
enum class IntegrityThermalStatus(val platformLevel: Int?) {
    UNKNOWN(null),
    NONE(0),
    LIGHT(1),
    MODERATE(2),
    SEVERE(3),
    CRITICAL(4),
    EMERGENCY(5),
    SHUTDOWN(6);

    val requiresPause: Boolean
        get() = platformLevel?.let { it >= MODERATE.platformLevel!! } == true

    companion object {
        fun fromPlatformLevel(level: Int): IntegrityThermalStatus =
            entries.firstOrNull { it.platformLevel == level } ?: UNKNOWN
    }
}

/** Latest power/thermal readings used to decide whether automatic integrity work may run. */
data class IntegrityEnvironment(
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val thermalStatus: IntegrityThermalStatus = IntegrityThermalStatus.UNKNOWN,
)

/**
 * Applies the S28 battery and thermal pause policy to an integrity scanner.
 * The callback only fires when the effective pause state changes.
 */
class AutoIntegrityMonitor(
    private val onPauseChanged: (Boolean) -> Unit,
) {
    @Volatile
    private var paused = false

    val isPaused: Boolean
        get() = paused

    /** Returns true only when the readings changed the pause state. */
    @Synchronized
    fun update(environment: IntegrityEnvironment): Boolean {
        val batteryPercent = environment.batteryPercent?.takeIf { it in 0..100 }
        val lowBattery = !environment.isCharging && batteryPercent != null &&
            batteryPercent < LOW_BATTERY_THRESHOLD_PERCENT
        val shouldPause = lowBattery || environment.thermalStatus.requiresPause
        if (shouldPause == paused) return false
        paused = shouldPause
        onPauseChanged(shouldPause)
        return true
    }

    companion object {
        const val LOW_BATTERY_THRESHOLD_PERCENT = 15
    }
}
