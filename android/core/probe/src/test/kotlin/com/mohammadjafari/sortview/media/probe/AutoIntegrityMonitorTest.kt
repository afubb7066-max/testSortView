package com.mohammadjafari.sortview.media.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoIntegrityMonitorTest {

    @Test
    fun `pauses below fifteen percent only while not charging`() {
        val changes = mutableListOf<Boolean>()
        val monitor = AutoIntegrityMonitor { changes.add(it) }

        assertFalse(monitor.update(IntegrityEnvironment(batteryPercent = 15)))
        assertTrue(monitor.update(IntegrityEnvironment(batteryPercent = 14)))
        assertFalse(monitor.update(IntegrityEnvironment(batteryPercent = 8)))
        assertTrue(monitor.update(IntegrityEnvironment(batteryPercent = 8, isCharging = true)))
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun `pauses at moderate thermal status and resumes only when both constraints clear`() {
        val changes = mutableListOf<Boolean>()
        val monitor = AutoIntegrityMonitor { changes.add(it) }

        assertTrue(
            monitor.update(
                IntegrityEnvironment(
                    batteryPercent = 50,
                    isCharging = true,
                    thermalStatus = IntegrityThermalStatus.MODERATE,
                ),
            ),
        )
        assertFalse(
            monitor.update(
                IntegrityEnvironment(
                    batteryPercent = 10,
                    isCharging = false,
                    thermalStatus = IntegrityThermalStatus.LIGHT,
                ),
            ),
        )
        assertTrue(monitor.update(IntegrityEnvironment(batteryPercent = 10, isCharging = true)))
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun `unknown or invalid battery readings do not pause`() {
        val changes = mutableListOf<Boolean>()
        val monitor = AutoIntegrityMonitor { changes.add(it) }

        assertFalse(monitor.update(IntegrityEnvironment()))
        assertFalse(monitor.update(IntegrityEnvironment(batteryPercent = -1)))
        assertFalse(monitor.update(IntegrityEnvironment(batteryPercent = 101)))
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `maps known platform thermal levels and leaves unknown levels unconstrained`() {
        assertEquals(IntegrityThermalStatus.NONE, IntegrityThermalStatus.fromPlatformLevel(0))
        assertEquals(IntegrityThermalStatus.MODERATE, IntegrityThermalStatus.fromPlatformLevel(2))
        assertEquals(IntegrityThermalStatus.UNKNOWN, IntegrityThermalStatus.fromPlatformLevel(99))
        assertFalse(IntegrityThermalStatus.UNKNOWN.requiresPause)
    }
}
