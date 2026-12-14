package local.smarttap

import android.graphics.PixelFormat
import android.view.*
import android.widget.LinearLayout
import android.view.WindowManager.LayoutParams as LP
import kotlin.math.abs

class FloatingBar(private val s: PanelService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    private val box = s.column()
    private val panel = s.column(8)
    private val title = s.label("",13,"A3EFD2")
    private val state = s.label("",14,"FFFFFF")
    private val stats = s.label("",12,"D4E9E4")
    private val toggle = s.action("启动","AAF0CF","123C31") { s.toggle() }
    private val mini = s.label("停",16,"FFFFFF")
    private var folded = false
    private var dragging = false
    private var tint = ""
    private val params = LP(s.dp(158),LP.WRAP_CONTENT,LP.TYPE_ACCESSIBILITY_OVERLAY,
        LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        x = s.dp(12)
        y = s.dp(35)
    }

    fun open() {
        panel.background = s.shape("EE103932",15)
        title.gravity = Gravity.CENTER_VERTICAL
        val header = LinearLayout(s)
        header.addView(title,LinearLayout.LayoutParams(0,-1,1f))
        val fold = s.action("收起","306055","E4FFF2") { fold(true) }
        fold.textSize = 12f
        header.addView(fold,LinearLayout.LayoutParams(s.dp(49),-1))
        panel.place(header,0,30)
        panel.place(state,4)
        panel.place(stats,3)
        val row = LinearLayout(s)
        row.half(toggle)
        row.half(s.action("停止","833D39") { s.stop() },6)
        panel.place(row,7,38)
        box.place(panel)
        mini.gravity = Gravity.CENTER
        mini.paint.isFakeBoldText = true
        mini.visibility = View.GONE
        mini.setOnClickListener { fold(false) }
        box.place(mini,0,44)
        drag(panel,false)
        drag(mini,true)
        wm.addView(box,params)
    }

    private fun fold(value: Boolean) {
        if (!box.isAttachedToWindow) return
        folded = value
        panel.visibility = if (value) View.GONE else View.VISIBLE
        mini.visibility = if (value) View.VISIBLE else View.GONE
        params.width = s.dp(if (value) 44 else 158)
        move(params.x,params.y)
    }

    private fun move(x: Int,y: Int) {
        val d = s.resources.displayMetrics
        params.x = x.coerceIn(0,maxOf(0,d.widthPixels-params.width))
        val height = if (folded) s.dp(44) else maxOf(panel.height,s.dp(133))
        params.y = y.coerceIn(0,maxOf(0,d.heightPixels-height))
        if (box.isAttachedToWindow) wm.updateViewLayout(box,params)
    }

    private fun drag(view: View, clickable: Boolean) {
        val slop = ViewConfiguration.get(s).scaledTouchSlop
        var x = 0f
        var y = 0f
        var left = 0
        var top = 0
        view.setOnTouchListener { v,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    x = event.rawX
                    y = event.rawY
                    left = params.x
                    top = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX-x
                    val dy = event.rawY-y
                    if (abs(dx)>slop || abs(dy)>slop) dragging = true
                    if (dragging) move(left+dx.toInt(),top+dy.toInt())
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging && clickable) v.performClick()
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> dragging = false
            }
            true
        }
    }

    fun render(text: String, observe: Boolean, count: Int, time: String, run: Boolean, started: Boolean) {
        val mode = if (observe) "仅观察" else "自动点击"
        val button = if (run) "暂停" else if (started) "继续" else "启动"
        val header = "⠿  $mode"
        val detail = "$time   ·   $count 次"
        if (title.text != header) title.text = header
        if (state.text != text) state.text = text
        if (stats.text != detail) stats.text = detail
        if (toggle.text != button) toggle.text = button
        val mark = when {
            !run -> "停"
            text.contains("遮挡") || text.contains("重试") || text.contains("异常") -> "查"
            observe -> "观"
            else -> "点"
        }
        val shade = when(mark) {
            "停" -> "DF485863"
            "查" -> "E8994C15"
            "观" -> "E039587E"
            else -> "E0096957"
        }
        if (tint != shade) {
            tint = shade
            mini.background = s.shape(shade,22)
            mini.text = mark
            mini.contentDescription = "$mode，$text，点按展开"
        }
        val flags = if (run) params.flags or LP.FLAG_KEEP_SCREEN_ON
            else params.flags and LP.FLAG_KEEP_SCREEN_ON.inv()
        if (flags != params.flags) {
            params.flags = flags
            wm.updateViewLayout(box,params)
        }
    }

    fun covers(x: Int, y: Int): Boolean {
        if (!box.isAttachedToWindow || dragging) return true
        val pos = IntArray(2)
        box.getLocationOnScreen(pos)
        return x in pos[0] until pos[0]+box.width && y in pos[1] until pos[1]+box.height
    }
    fun close() { runCatching { wm.removeViewImmediate(box) } }
}
