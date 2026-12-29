package io.github.novicek000.shizutethering

import io.github.novicek000.shizutethering.tether.TetherEffect
import io.github.novicek000.shizutethering.tether.TetherMachine
import io.github.novicek000.shizutethering.tether.TetherState
import io.github.novicek000.shizutethering.tether.UsbStatus
import io.github.novicek000.shizutethering.tether.formatTimeLeft
import org.junit.Assert.assertEquals
import org.junit.Test

class TetherMachineTest {
    private val effects = mutableListOf<TetherEffect>()
    private val machine = TetherMachine(effects::add)

    private val unplugged = UsbStatus(connected = false, tethering = false)
    private val plugged = UsbStatus(connected = true, tethering = false)
    private val tethering = UsbStatus(connected = true, tethering = true)
    private val limit = 10 * 60_000L

    private fun tethered() {
        machine.turnOn(plugged, now = 0)
        machine.onStartResult(success = true)
        machine.onUsb(tethering, since = 100)
        effects.clear()
    }

    @Test
    fun `click with a cable starts tethering at once`() {
        machine.turnOn(plugged, now = 0)
        assertEquals(TetherState.Starting(1), machine.state)
        assertEquals(listOf(TetherEffect.START), effects)
        machine.onStartResult(success = true)
        machine.onUsb(tethering, since = 100)
        assertEquals(TetherState.On(confirmed = true), machine.state)
        assertEquals(listOf(TetherEffect.START), effects)
    }

    @Test
    fun `click without a cable waits and starts when it is plugged in`() {
        machine.turnOn(unplugged, now = 5)
        assertEquals(TetherState.Waiting(5), machine.state)
        assertEquals(emptyList<TetherEffect>(), effects)
        machine.onUsb(plugged, since = 1_000)
        assertEquals(TetherState.Starting(1), machine.state)
        assertEquals(listOf(TetherEffect.START), effects)
    }

    @Test
    fun `waiting ends exactly at the limit`() {
        machine.turnOn(unplugged, now = 0)
        machine.onTick(now = limit - 1, limitMs = limit)
        assertEquals(TetherState.Waiting(0), machine.state)
        machine.onTick(now = limit, limitMs = limit)
        assertEquals(TetherState.Off, machine.state)
        assertEquals(listOf(TetherEffect.STOP), effects)
    }

    @Test
    fun `counts the remaining time down to zero`() {
        val waiting = TetherState.Waiting(since = 1_000)
        assertEquals("10:00", formatTimeLeft(waiting.timeLeft(now = 1_000, limitMs = limit)))
        assertEquals("9:59", formatTimeLeft(waiting.timeLeft(now = 2_000, limitMs = limit)))
        assertEquals("0:01", formatTimeLeft(waiting.timeLeft(now = limit + 999, limitMs = limit)))
        assertEquals("0:00", formatTimeLeft(waiting.timeLeft(now = limit + 1_000, limitMs = limit)))
        assertEquals("0:00", formatTimeLeft(waiting.timeLeft(now = limit * 2, limitMs = limit)))
    }

    @Test
    fun `no limit waits forever`() {
        machine.turnOn(unplugged, now = 0)
        machine.onTick(now = Long.MAX_VALUE, limitMs = null)
        assertEquals(TetherState.Waiting(0), machine.state)
    }

    @Test
    fun `time with a cable does not count`() {
        tethered()
        machine.onTick(now = limit * 100, limitMs = limit)
        assertEquals(TetherState.On(confirmed = true), machine.state)
        machine.onUsb(unplugged, since = limit * 100)
        machine.onTick(now = limit * 101 - 1, limitMs = limit)
        assertEquals(TetherState.Waiting(limit * 100), machine.state)
        machine.onTick(now = limit * 101, limitMs = limit)
        assertEquals(TetherState.Off, machine.state)
    }

    @Test
    fun `plugging back in within the limit resumes`() {
        tethered()
        machine.onUsb(unplugged, since = 1_000)
        machine.onUsb(plugged, since = 2_000)
        assertEquals(TetherState.Starting(1), machine.state)
        assertEquals(listOf(TetherEffect.START), effects)
    }

    @Test
    fun `click turns off in every state`() {
        listOf(unplugged, plugged, tethering).forEach { usb ->
            machine.turnOn(usb, now = 0)
            effects.clear()
            machine.turnOff()
            assertEquals(TetherState.Off, machine.state)
            assertEquals(listOf(TetherEffect.STOP), effects)
        }
    }

    @Test
    fun `a quick replug resets USB and starts again`() {
        tethered()
        machine.onUsb(plugged, since = 1_000)
        assertEquals(TetherState.Starting(1), machine.state)
    }

    @Test
    fun `a phone that never reports tethering is not restarted in a loop`() {
        machine.turnOn(plugged, now = 0)
        machine.onStartResult(success = true)
        effects.clear()
        repeat(3) { machine.onUsb(plugged, since = 1_000L * it) }
        assertEquals(TetherState.On(confirmed = false), machine.state)
        assertEquals(emptyList<TetherEffect>(), effects)
    }

    @Test
    fun `gives up after three failed starts`() {
        machine.turnOn(plugged, now = 0)
        repeat(3) { machine.onStartResult(success = false) }
        assertEquals(TetherState.Off, machine.state)
        assertEquals(
            listOf(
                TetherEffect.START, TetherEffect.START_AFTER_DELAY,
                TetherEffect.START_AFTER_DELAY, TetherEffect.REPORT_FAILURE,
            ),
            effects,
        )
    }

    @Test
    fun `missing access is reported without retrying`() {
        machine.turnOn(plugged, now = 0)
        machine.onStartResult(success = false, retry = false)
        assertEquals(TetherState.Off, machine.state)
    }

    @Test
    fun `a result that arrives after switching off is ignored`() {
        machine.turnOn(plugged, now = 0)
        machine.turnOff()
        machine.onStartResult(success = true)
        assertEquals(TetherState.Off, machine.state)
    }
}
