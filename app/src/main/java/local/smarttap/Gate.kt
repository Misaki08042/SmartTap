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

// A missing window or an arbitrary timeout must never re-arm a click.
class Gate(private val cooldown: Long, private val observe: Boolean) {
    enum class Action { WATCH, SEND, WAIT, TIMEOUT, CONFIRMED, COOLING }
    var pending = false
        private set
    private var sent: Long? = null
    fun step(state: Battle?, now: Long): Action {
        if (observe) return Action.WATCH
        val age = sent?.let { now - it } ?: Long.MAX_VALUE
        if (pending) {
            if (state == Battle.AUTO) {
                pending = false
                return Action.CONFIRMED
            }
            return if (age >= maxOf(5000L, cooldown)) Action.TIMEOUT else Action.WAIT
        }
        if (state != Battle.MANUAL) return Action.WATCH
        if (age < cooldown) return Action.COOLING
        pending = true
        sent = now
        return Action.SEND
    }
}
