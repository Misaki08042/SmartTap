package local.smarttap

import android.graphics.PixelFormat
import android.view.*
import android.widget.LinearLayout
import android.view.WindowManager.LayoutParams as LP

class FloatingBar(private val s: PanelService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    private val box = s.column(10)
    private val title = s.label("",12,"9FE6CE")
    private val state = s.label("",15,"FFFFFF")
    private val stats = s.label("",12,"D4E9E4")
    private val toggle = s.action("启动","AAF0CF","123C31") { s.toggle() }
    private val params = LP(s.dp(178),LP.WRAP_CONTENT,LP.TYPE_ACCESSIBILITY_OVERLAY,
        LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        x = s.dp(12)
        y = s.dp(35)
    }
    // Touch on the label is drag-only. All actions use accessible native buttons.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun open() {
        box.background = s.shape("EE103932",16)
        box.place(title,0,24)
        box.place(state,3)
        box.place(stats,4)
        val row = LinearLayout(s)
        row.half(toggle)
        row.half(s.action("停止","833D39") { s.stop() },6)
        box.place(row,9,40)
        var x = 0f
        var y = 0f
        box.setOnTouchListener { _, event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = event.rawX - params.x
                    y = event.rawY - params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val d = s.resources.displayMetrics
                    params.x = (event.rawX-x).toInt().coerceIn(0,maxOf(0,d.widthPixels-box.width))
                    params.y = (event.rawY-y).toInt().coerceIn(0,maxOf(0,d.heightPixels-box.height))
                    if (box.isAttachedToWindow) wm.updateViewLayout(box,params)
                }
            }
            true
        }
        wm.addView(box,params)
    }

    fun render(text: String, observe: Boolean, count: Int, time: String, run: Boolean, started: Boolean) {
        val mode = if (observe) "仅观察" else "自动点击"
        val button = if (run) "暂停" else if (started) "继续" else "启动"
        val header = "⠿   轻点    /    " + mode
        val detail = "$time    ·    确认 $count 次"
        if (title.text != header) title.text = header
        if (state.text != text) state.text = text
        if (stats.text != detail) stats.text = detail
        if (toggle.text != button) toggle.text = button
        val flags = if (run) params.flags or LP.FLAG_KEEP_SCREEN_ON
            else params.flags and LP.FLAG_KEEP_SCREEN_ON.inv()
        if (flags != params.flags) {
            params.flags = flags
            wm.updateViewLayout(box,params)
        }
    }
    fun covers(x: Int, y: Int): Boolean {
        if (!box.isAttachedToWindow) return true
        val pos = IntArray(2)
        box.getLocationOnScreen(pos)
        return x in pos[0] until pos[0]+box.width && y in pos[1] until pos[1]+box.height
    }
    fun close() { runCatching { wm.removeViewImmediate(box) } }
}
