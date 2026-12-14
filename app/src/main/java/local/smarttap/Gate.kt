package local.smarttap

enum class Battle { MANUAL, AUTO }

object Panel {
    const val EDGE = "com.microsoft.emmx"
    const val CLASS = "android.widget.ToggleButton"
    private val pattern = Regex("""战斗状态\s*[:：]\s*(自动|手动)\s*就绪状态\s*[:：]""")
    fun read(text: String, type: String): Battle? {
        if (type != CLASS) return null
        val match = pattern.findAll(text).singleOrNull() ?: return null
        return if (match.groupValues[1] == "手动") Battle.MANUAL else Battle.AUTO
    }
}

// Confine to the reader thread. Only dispatched touches take the confirmation lock.
class Gate(private val cooldown: Long, private val observe: Boolean) {
    enum class Action { WATCH, SEND, RETRY, WAIT, VERIFY, CONFIRMED, COOLING }
    private var attempts = 0
    private var sent: Long? = null
    private var firstManual: Long? = null
    private var blockedUntil = 0L
    val pending get() = attempts > 0

    fun resetSample() { firstManual = null }

    fun submitted(now: Long, accepted: Boolean) {
        resetSample()
        if (accepted) {
            sent = now
            attempts = minOf(4, attempts+1)
        } else {
            blockedUntil = now+400
        }
    }

    fun step(state: Battle?, now: Long): Action {
        if (observe) return Action.WATCH
        if (state != Battle.MANUAL) resetSample()
        if (state == Battle.AUTO && pending) {
            attempts = 0
            return Action.CONFIRMED
        }
        if (state != Battle.MANUAL) return Action.WATCH
        val age = sent?.let { now-it } ?: Long.MAX_VALUE
        if (now < blockedUntil || age < cooldown) return Action.COOLING
        if (!pending) return Action.SEND

        // No blind retry. Require two fresh manual readings after the wait.
        val wait = when(attempts) { 1 -> 1200L; 2 -> 2400L; 3 -> 4800L; else -> 8000L }
        if (age < wait) return Action.WAIT
        val first = firstManual
        if (first == null || now-first > 650) {
            firstManual = now
            return Action.VERIFY
        }
        return if (now-first >= 100) Action.RETRY else Action.VERIFY
    }

    fun nextDelay(now: Long, interval: Long): Long {
        if (firstManual != null) return 110
        if (now < blockedUntil) return minOf(interval,blockedUntil-now)
        val last = sent ?: return interval
        if (pending) return minOf(interval, if (now-last < 1200) 130L else 300L)
        return interval
    }
}

// Keep the earliest wake-up. An event during a query must survive its completion.
object ScanTiming {
    fun eventAt(lastStart: Long, now: Long) = maxOf(lastStart + 110, now + 12)
    fun earlier(existing: Long, requested: Long) = minOf(existing, requested)
}
