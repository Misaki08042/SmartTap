package local.smarttap

import org.junit.Assert.*
import org.junit.Test
import local.smarttap.Battle.*
import local.smarttap.Gate.Action.*

class GateTest {
    @Test fun phoneSample() {
        assertEquals(MANUAL,Panel.read("战斗状态:手动就绪状态:0网络延迟:-战斗流派:双手", Panel.CLASS))
        assertEquals(AUTO,Panel.read("战斗状态:自动就绪状态:0网络延迟:404战斗流派:双手",Panel.CLASS))
        assertEquals(AUTO,Panel.read("战斗状态： 自动\n就绪状态：1",Panel.CLASS))
    }
    @Test fun unrelated() {
        assertNull(Panel.read("手动",Panel.CLASS))
        assertNull(Panel.read("战斗状态:手动就绪状态:0","android.widget.TextView"))
        assertNull(Panel.read("战斗状态:手动设置就绪状态:0",Panel.CLASS))
        assertNull(Panel.read("战斗状态:手动就绪状态:0 战斗状态:自动就绪状态:1",Panel.CLASS))
    }
    @Test fun missingNeverTaps() {
        val g = Gate(500,false)
        assertEquals(SEND,g.step(MANUAL,0))
        g.submitted(0,true)
        for (time in listOf(300L,1600L,30000L,90000L)) assertEquals(WATCH,g.step(null,time))
        assertEquals(VERIFY,g.step(MANUAL,90100))
        assertEquals(WATCH,g.step(null,90180))
        assertEquals(VERIFY,g.step(MANUAL,90210))
        assertEquals(CONFIRMED,g.step(AUTO,90260))
        assertEquals(WATCH,g.step(AUTO,90300))
        assertEquals(SEND,g.step(MANUAL,90400))
    }
    @Test fun retryOnFreshManualOnly() {
        val g = Gate(500,false)
        g.submitted(0,true)
        assertEquals(WAIT,g.step(MANUAL,1199))
        assertEquals(VERIFY,g.step(MANUAL,1200))
        assertEquals(VERIFY,g.step(MANUAL,1280))
        assertEquals(RETRY,g.step(MANUAL,1310))
        g.submitted(1310,true)
        assertEquals(WAIT,g.step(MANUAL,3709))
        assertEquals(VERIFY,g.step(MANUAL,3710))
        assertEquals(CONFIRMED,g.step(AUTO,3760))
        assertEquals(SEND,g.step(MANUAL,3870))
    }
    @Test fun rejectionDoesNotLockOrAddFalseConfirmation() {
        val g = Gate(500,false)
        g.submitted(0,false)
        assertEquals(WATCH,g.step(AUTO,100))
        assertEquals(COOLING,g.step(MANUAL,399))
        assertEquals(SEND,g.step(MANUAL,400))
    }
    @Test fun delayedScanAndPauseRequireNewReadings() {
        val g = Gate(2000,false)
        g.submitted(0,true)
        assertEquals(COOLING,g.step(MANUAL,1999))
        assertEquals(VERIFY,g.step(MANUAL,2000))
        assertEquals(VERIFY,g.step(MANUAL,4000))
        g.resetSample()
        assertEquals(VERIFY,g.step(MANUAL,4200))
        assertEquals(RETRY,g.step(MANUAL,4310))
    }
    @Test fun retryRateIsBounded() {
        val g = Gate(250,false)
        val taps=mutableListOf<Long>()
        for (t in 0L..30000L step 10) {
            if (g.step(MANUAL,t) in listOf(SEND,RETRY)) {
                taps.add(t)
                g.submitted(t,true)
            }
        }
        assertEquals(listOf(0L,1300L,3800L,8700L,16800L,24900L),taps)
    }
    @Test fun burstCannotPostponeAnEarlierRequest() {
        var due=1300L
        for (time in 1001L..1099L) due=ScanTiming.earlier(due,ScanTiming.eventAt(1000L,time))
        assertEquals(1110L,due)
        assertEquals(1110L,ScanTiming.earlier(due,1500L))
        assertEquals(1212L,ScanTiming.eventAt(1000L,1200L))
    }
    @Test fun quickConfirmationEvenWhenPollingIsSlow() {
        val g=Gate(500,false)
        g.submitted(20,true)
        assertEquals(130L,g.nextDelay(25,10000))
        assertEquals(CONFIRMED,g.step(AUTO,150))
        assertEquals(10000L,g.nextDelay(151,10000))
    }
    @Test fun cooldown() {
        val g=Gate(1500,false)
        assertEquals(SEND,g.step(MANUAL,0))
        g.submitted(0,true)
        assertEquals(CONFIRMED,g.step(AUTO,10))
        assertEquals(COOLING,g.step(MANUAL,1499))
        assertEquals(SEND,g.step(MANUAL,1500))
    }
    @Test fun observerNeverClicks() {
        val g=Gate(500,true)
        repeat(1000) { assertEquals(WATCH,g.step(if (it%2==0) MANUAL else AUTO,it*1000L)) }
    }
    @Test fun eightHourSimulation() {
        val g=Gate(1500,false)
        var sent=0
        var confirmed=0
        repeat(8*3600*2) {
            when(g.step(if(it%120<6) MANUAL else AUTO,it*500L)) {
                SEND -> { sent++; g.submitted(it*500L,true) }
                CONFIRMED -> confirmed++
                else -> Unit
            }
        }
        assertEquals(480,sent)
        assertEquals(sent,confirmed)
    }
}
