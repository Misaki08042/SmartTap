package local.smarttap

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import android.content.Intent
import android.os.*
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class PanelService : AccessibilityService() {
    companion object { var live: PanelService? = null; private set }
    private val ui = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("PanelReader").apply { start() }
    private val io = Handler(worker.looper)
    private val store by lazy { Store(this) }
    private var bar: FloatingBar? = null
    private var options = Options(300,500,true)
    private var gate = Gate(500,true)
    private var finder = Finder()
    private var startAt = 0L
    private var beforePause = 0L
    private var scansAt = 0L
    private var busy = false
    private var nextAt = Long.MAX_VALUE
    private var verified = 0
    @Volatile private var generation = 0
    @Volatile var running = false
        private set
    val showing get() = bar != null
    var status = "已停止"
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (live !== this) {
            store.detectLoss()
            live = this
            store.note("无障碍已连接")
        }
    }

    fun show(o: Options) {
        stop()
        options = o
        gate = Gate(o.cooldown,o.observe)
        finder = Finder()
        verified = 0
        beforePause = 0
        status = "等待启动"
        val candidate = FloatingBar(this)
        try {
            candidate.open()
            bar = candidate
            draw()
        } catch (e: RuntimeException) {
            status = "悬浮条打开失败"
            store.note(status + " " + e.javaClass.simpleName)
        }
    }

    fun toggle() {
        if (bar == null) return
        if (running) {
            beforePause += now()-startAt
            cancel()
            status = "已暂停"
            store.session(false)
            store.note(status)
        } else {
            generation++
            running = true
            startAt = now()
            status = "正在检查"
            store.session(true)
            store.note(if (options.observe) "开始观察" else "开始自动点击")
            io.post { gate.resetSample() }
            queue(now())
            ui.postDelayed(tick,1000)
        }
        draw()
    }

    fun stop(reason: String = "已停止") {
        cancel()
        if (bar != null) {
            bar?.close()
            bar = null
            store.note("$reason · 本次确认 $verified 次")
            store.session(false)
        }
        status = reason
    }

    private fun cancel() {
        running = false
        generation++
        busy = false
        nextAt = Long.MAX_VALUE
        ui.removeCallbacksAndMessages(null)
        io.removeCallbacksAndMessages(null)
    }

    private fun draw() {
        val elapsed = beforePause + if (running) now()-startAt else 0L
        bar?.render(status,options.observe,verified,duration(elapsed),running,elapsed>0)
    }

    private val tick = object: Runnable {
        override fun run() {
            if (!running) return
            if (busy && now()-scansAt > 10000) {
                stop("读取超时，已停止")
                return
            }
            draw()
            ui.postDelayed(this,1000)
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!running || e.packageName?.toString() != Panel.EDGE) return
        queue(ScanTiming.eventAt(scansAt,now()))
    }

    // All scheduling lives on the UI thread, with at most one query in flight.
    private fun queue(requested: Long) {
        val due = ScanTiming.earlier(nextAt,requested)
        if (due == nextAt) return
        nextAt = due
        if (!busy) {
            ui.removeCallbacks(scan)
            ui.postDelayed(scan,maxOf(0L,due-now()))
        }
    }

    private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun active(): AccessibilityNodeInfo? = if (unlocked()) rootInActiveWindow else null
    private fun tap(area: Rect, valid: () -> Boolean): Boolean {
        val x = area.centerX()
        val y = area.centerY()
        val answer = CompletableFuture<Boolean>()
        val created = now()
        ui.post {
            val ok = runCatching {
                if (!valid() || !unlocked() || now()-created > 150 ||
                    bar?.covers(x,y) != false || area.width() < dp(24) ||
                    area.height() < dp(20)) return@runCatching false
                val p = Path().apply { moveTo(x.toFloat(),y.toFloat()) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(p,0,72)).build()
                dispatchGesture(gesture,null,null)
            }.getOrDefault(false)
            answer.complete(ok)
        }
        return runCatching { answer.get(400,TimeUnit.MILLISECONDS) }.getOrDefault(false)
    }

    private val scan = Runnable { scheduleScan() }
    private fun scheduleScan() {
        nextAt = Long.MAX_VALUE
        if (!running || busy) return
        scansAt = now()
        busy = true
        val id = generation
        val f = finder
        val g = gate
        val valid = { id == generation && running }
        val interval = options.interval
        io.post {
            var confirmed = false
            var followUp = interval
            val result = try {
                val root = active()
                if (root == null || root.packageName?.toString() != Panel.EDGE) {
                    g.resetSample()
                    if (root == null) "等候可用窗口" else "等待 Edge 前台"
                } else {
                    val hit = f.find(root,valid)
                    if (!valid()) return@post
                    val state = hit?.second
                    val action = g.step(state,now())
                    val message = when (action) {
                        Gate.Action.SEND, Gate.Action.RETRY -> {
                            val accepted = f.click(hit!!.first,::active,valid) { tap(it,valid) }
                            g.submitted(now(),accepted)
                            when {
                                !accepted -> "检查遮挡 · 重试中"
                                action == Gate.Action.RETRY -> "重试已发出"
                                else -> "已发出 · 等待自动"
                            }
                        }
                        Gate.Action.CONFIRMED -> {
                            confirmed = true
                            "自动 · 已确认"
                        }
                        Gate.Action.WAIT -> "等待自动确认"
                        Gate.Action.VERIFY -> "手动 · 再次核对"
                        Gate.Action.COOLING -> "手动 · 冷却中"
                        Gate.Action.WATCH -> when (state) {
                            Battle.AUTO -> "自动 · 等待中"
                            Battle.MANUAL -> "手动 · 已识别"
                            null -> "等待战斗面板"
                        }
                    }
                    followUp = g.nextDelay(now(),interval)
                    message
                }
            } catch (e: RuntimeException) {
                g.resetSample()
                followUp = minOf(250L,interval)
                "读取异常 · 重试"
            }
            ui.post finish@{
                if (!valid()) return@finish
                busy = false
                if (confirmed) {
                    verified++
                    store.confirm()
                }
                if (result != status || confirmed) {
                    if (confirmed || result.contains("发出") || result.contains("异常") ||
                        result.contains("识别") || result.contains("遮挡")) store.note(result)
                    status = result
                    draw()
                }
                val requested = nextAt
                nextAt = Long.MAX_VALUE
                queue(ScanTiming.earlier(requested,now()+followUp))
            }
        }
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && e.action == KeyEvent.ACTION_DOWN && showing)
            stop("音量减键停止")
        return false
    }
    override fun onInterrupt() { if (running) toggle() }
    private fun disconnect() {
        if (live === this) {
            stop("无障碍已断开")
            live = null
        }
    }
    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        disconnect()
        worker.quitSafely()
        super.onDestroy()
    }
}

