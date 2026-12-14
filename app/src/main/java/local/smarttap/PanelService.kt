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
    private var options = Options(1000,1500,true)
    private var gate = Gate(1500,true)
    private var finder = Finder()
    private var startAt = 0L
    private var beforePause = 0L
    private var scansAt = 0L
    private var busy = false
    private var fastQueued = false
    private var verified = 0
    private var accepted = false
    private var previous = ""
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
        accepted = false
        beforePause = 0
        previous = ""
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
            ui.post(scan)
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
        fastQueued = false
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
        if (!running || busy || fastQueued) return
        if (e.packageName?.toString() != Panel.EDGE) return
        val delay = maxOf(90L,350L-(now()-scansAt))
        if (delay >= options.interval) return
        fastQueued = true
        ui.removeCallbacks(scan)
        ui.postDelayed(scan,delay)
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
        fastQueued = false
        if (!running || busy) return
        scansAt = now()
        busy = true
        val id = generation
        val f = finder
        val g = gate
        val valid = { id == generation && running }
        io.post {
            var confirmed = false
            var rejected = false
            val result = try {
                val root = active()
                when {
                    root == null -> "等候可用窗口"
                    root.packageName?.toString() != Panel.EDGE -> "等待 Edge 前台"
                    else -> {
                        val hit = f.find(root,valid)
                        if (!valid()) return@post
                        val state = hit?.second
                        when (g.step(state,now())) {
                            Gate.Action.SEND -> {
                                accepted = false
                                accepted = f.click(hit!!.first,::active,valid) { tap(it,valid) }
                                rejected = !accepted
                                if (accepted) "已发出 · 等待自动"
                                else "未受理 · 请检查"
                            }
                            Gate.Action.CONFIRMED -> {
                                confirmed = accepted
                                accepted = false
                                if (confirmed) "自动 · 已确认" else "自动 · 等待中"
                            }
                            Gate.Action.WAIT -> "等待自动确认"
                            Gate.Action.TIMEOUT -> "未确认 · 请检查"
                            Gate.Action.COOLING -> "手动 · 冷却中"
                            Gate.Action.WATCH -> when (state) {
                                Battle.AUTO -> "自动 · 等待中"
                                Battle.MANUAL -> "手动 · 已识别"
                                null -> "等待战斗面板"
                            }
                        }
                    }
                }
            } catch (e: RuntimeException) { "读取异常 · 重试" }
            ui.post finish@{
                if (!valid()) return@finish
                busy = false
                if (rejected) {
                    toggle()
                    gate = Gate(options.cooldown,options.observe)
                    status = "检查遮挡后继续"
                    store.note("手势未提交，检查页面和控制条位置后继续")
                    draw()
                    return@finish
                }
                if (confirmed) {
                    verified++
                    store.confirm()
                }
                if (result != previous) {
                    if (confirmed || result.contains("检查") || result.contains("发出") ||
                        result.contains("异常") || result.contains("识别")) store.note(result)
                    previous = result
                    status = result
                    draw()
                } else status = result
                ui.postDelayed(scan,options.interval)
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

