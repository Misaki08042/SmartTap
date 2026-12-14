package local.smarttap

import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Options(val interval: Long, val cooldown: Long, val observe: Boolean)
class Store(c: Context) {
    private val p = c.getSharedPreferences("local", Context.MODE_PRIVATE)
    fun read(): Options {
        val interval = p.getLong("period",300)
        val cool = p.getLong("cool",500)
        // Only replace the unchanged pair of legacy defaults.
        if (!p.contains("v2") && interval == 1000L && cool == 1500L)
            return Options(300,500,p.getBoolean("observe",true))
        return Options(interval,cool,p.getBoolean("observe",true))
    }
    fun clearTotal() = p.edit().remove("count").apply()
    fun clearLog() = p.edit().remove("history").apply()
    fun save(o: Options) = p.edit().putBoolean("v2",true).putLong("period",o.interval).putLong("cool",o.cooldown)
        .putBoolean("observe",o.observe).apply()
    val count get() = p.getInt("count",0)
    fun confirm() = p.edit().putInt("count",count+1).apply()
    val log get() = p.getString("history","").orEmpty()
    fun note(message: String) {
        val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        p.edit().putString("history", ("$time   $message\n" + log).lineSequence().take(80).joinToString("\n")).apply()
    }
    fun session(open: Boolean) = p.edit().putBoolean("open",open).apply()
    fun detectLoss() {
        if (p.getBoolean("open",false)) {
            session(false)
            note("上次运行意外中断，已停止。请检查系统后台管理。")
        }
    }
}

fun now() = SystemClock.elapsedRealtime()
fun duration(ms: Long) = "%02d:%02d:%02d".format(Locale.US, ms/3600000, ms/60000%60, ms/1000%60)
