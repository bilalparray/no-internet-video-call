package com.offlinevideocall.util

import com.offlinevideocall.domain.model.DeviceStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionsTest {

    @Test
    fun `formats sub-hour durations as mm ss`() {
        assertEquals("00:00", 0L.formatCallDuration())
        assertEquals("00:42", 42_000L.formatCallDuration())
        assertEquals("01:05", 65_000L.formatCallDuration())
        assertEquals("59:59", (59 * 60_000L + 59_000L).formatCallDuration())
    }

    @Test
    fun `formats hour-plus durations as hh mm ss`() {
        assertEquals("01:00:00", 3_600_000L.formatCallDuration())
        assertEquals("01:30:15", (3_600_000L + 30 * 60_000L + 15_000L).formatCallDuration())
    }

    @Test
    fun `byte array to hex is lowercase and padded`() {
        assertEquals("00ff10", byteArrayOf(0, -1, 16).toHex())
    }

    @Test
    fun `wifi p2p status maps to device status`() {
        assertEquals(DeviceStatus.CONNECTED, DeviceStatus.fromWifiP2pStatus(0))
        assertEquals(DeviceStatus.INVITED, DeviceStatus.fromWifiP2pStatus(1))
        assertEquals(DeviceStatus.FAILED, DeviceStatus.fromWifiP2pStatus(2))
        assertEquals(DeviceStatus.AVAILABLE, DeviceStatus.fromWifiP2pStatus(3))
        assertEquals(DeviceStatus.UNAVAILABLE, DeviceStatus.fromWifiP2pStatus(4))
        assertEquals(DeviceStatus.UNAVAILABLE, DeviceStatus.fromWifiP2pStatus(99))
    }
}
