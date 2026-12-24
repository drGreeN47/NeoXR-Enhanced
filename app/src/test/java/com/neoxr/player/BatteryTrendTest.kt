package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
class BatteryTrendTest {
    @Test fun neverPredictsFromInstantaneousOrShortObservation() {
        val trend=BatteryTrend()
        for(i in 0..3)trend.add(BatteryTrend.Sample(i*30000L,80.0-i*0.2,4000000-i*10000L,false))
        assertNull(trend.estimate().percentPerHour)
        assertNull(trend.estimate().remainingMs(80.0))
    }
    @Test fun smoothChargeCounterPredictsKnownDischargeRate() {
        val trend=BatteryTrend()
        for(i in 0..10) {
            val percent=80-i/6.0
            trend.add(BatteryTrend.Sample(i*30000L,percent,(5000000*percent/100).toLong(),false))
        }
        val estimate=trend.estimate()
        assertEquals(20.0,estimate.percentPerHour!!,0.01)
        assertTrue(kotlin.math.abs((78.333333/20*3600000).toLong()-estimate.remainingMs(78.333333)!!)<1000L)
    }
    @Test fun batteryPercentFallbackRequiresMeasurableLevelDrop() {
        val trend=BatteryTrend()
        for(i in 0..12)trend.add(BatteryTrend.Sample(i*30000L,80-i/4.0,null,false))
        assertEquals(30.0,trend.estimate().percentPerHour!!,0.001)
        val steady=BatteryTrend()
        for(i in 0..12)steady.add(BatteryTrend.Sample(i*30000L,80.0,null,false))
        assertNull(steady.estimate().percentPerHour)
    }
    @Test fun chargingGapsAndGaugeIncreasesInvalidateOldTrend() {
        val trend=BatteryTrend()
        for(i in 0..12)trend.add(BatteryTrend.Sample(i*30000L,80-i/4.0,null,false))
        assertNotNull(trend.estimate().percentPerHour)
        trend.add(BatteryTrend.Sample(390000,78.0,null,true))
        assertNull(trend.estimate().percentPerHour)
        trend.add(BatteryTrend.Sample(600000,77.0,null,false))
        assertEquals(0L,trend.estimate().observedMs)
        trend.add(BatteryTrend.Sample(630000,79.0,null,false))
        assertEquals(1,trend.estimate().samples)
    }
}
