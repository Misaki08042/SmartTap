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
    @Test fun missingNeverUnlocks() {
        val g=Gate(1500,false)
        assertEquals(SEND,g.step(MANUAL,20))
        assertEquals(WAIT,g.step(null,40))
        assertEquals(WAIT,g.step(MANUAL,4999))
        assertEquals(TIMEOUT,g.step(MANUAL,10000))
        assertEquals(TIMEOUT,g.step(MANUAL,99999))
        assertEquals(CONFIRMED,g.step(AUTO,100000))
        assertEquals(WATCH,g.step(AUTO,101000))
        assertEquals(SEND,g.step(MANUAL,102000))
    }
    @Test fun cooldown() {
        val g=Gate(1500,false)
        assertEquals(SEND,g.step(MANUAL,0))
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
                SEND -> sent++
                CONFIRMED -> confirmed++
                else -> Unit
            }
        }
        assertEquals(480,sent)
        assertEquals(sent,confirmed)
    }
}
