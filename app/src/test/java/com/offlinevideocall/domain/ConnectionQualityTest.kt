package com.offlinevideocall.domain

import com.offlinevideocall.domain.model.ConnectionQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionQualityTest {

    @Test
    fun `low rtt and loss is excellent`() {
        assertEquals(ConnectionQuality.EXCELLENT, ConnectionQuality.from(80.0, 0.0))
    }

    @Test
    fun `moderate rtt is good`() {
        assertEquals(ConnectionQuality.GOOD, ConnectionQuality.from(200.0, 0.03))
    }

    @Test
    fun `higher rtt is fair`() {
        assertEquals(ConnectionQuality.FAIR, ConnectionQuality.from(400.0, 0.08))
    }

    @Test
    fun `very high rtt or loss is poor`() {
        assertEquals(ConnectionQuality.POOR, ConnectionQuality.from(800.0, 0.2))
    }

    @Test
    fun `no measurement is unknown`() {
        assertEquals(ConnectionQuality.UNKNOWN, ConnectionQuality.from(0.0, 0.0))
    }
}
