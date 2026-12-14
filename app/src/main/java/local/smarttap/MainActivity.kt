package local.smarttap

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var summary: TextView
    private lateinit var info: TextView
    private lateinit var setup: Button
    private lateinit var show: Button
    private lateinit var stop: Button
    private lateinit var period: EditText
    private lateinit var cool: EditText
    private lateinit var observe: Switch
    private val refresh = object: Runnable {
        override fun run() {
            val s = PanelService.live
            val opened = s?.showing == true
            val a = when {
                s == null -> "未连接无障碍服务"
                opened -> s.status
                else -> "已连接 · " + s.status
            }
            if (summary.text != a) summary.text = a
            val b = "Edge  /  JPX-PLUS     ·     累计确认 " + store.count + " 次"
            if (info.text != b) info.text = b
            setup.text = if (s == null) "去开启无障碍服务" else "无障碍设置"
            show.isEnabled = s != null && !opened
            show.alpha = if (show.isEnabled) 1f else 0.45f
            stop.visibility = if (opened) View.VISIBLE else View.GONE
            observe.isEnabled = !opened
            period.isEnabled = !opened
            cool.isEnabled = !opened
            ui.postDelayed(this,1000)
        }
    }
    override fun onResume() { super.onResume(); ui.post(refresh) }
    override fun onPause() { ui.removeCallbacks(refresh); super.onPause() }

    private fun field(n: Long) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setSingleLine()
        textSize = 17f
        setTextColor(color("123F35"))
        setText(n.toString())
        gravity = Gravity.CENTER
        background = shape("EFF5F2",10)
    }
    private fun timing(title: String, span: String, edit: EditText) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        val left = column()
        left.place(label(title,15))
        left.place(label(span,12,"526D66"),3)
        addView(left,LinearLayout.LayoutParams(0,-2,1f))
        addView(edit,LinearLayout.LayoutParams(dp(92),dp(44)))
    }
    private fun dialog(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("知道了",null).show()
    }

    private fun openBar() {
        val a = period.text.toString().toLongOrNull()
        val b = cool.text.toString().toLongOrNull()
        if (a == null || a !in 350L..10000L) { period.error="350 到 10000 毫秒"; return }
        if (b == null || b !in 500L..30000L) { cool.error="500 到 30000 毫秒"; return }
        val o = Options(a,b,observe.isChecked)
        store.save(o)
        val s = PanelService.live ?: return
        s.show(o)
        if (s.showing) moveTaskToBack(true) else dialog("无法显示",s.status)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PanelService.live == null) store.detectLoss()
        val o = store.read()
        val wide = resources.configuration.screenWidthDp >= 620
        val scroll = ScrollView(this)
        val root = column(if (wide) 14 else 20)
        scroll.addView(root)
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        val title = label("轻点",26)
        title.paint.isFakeBoldText = true
        top.addView(title, LinearLayout.LayoutParams(0,-2,1f))
        top.addView(action("运行记录","E3ECE8","245448") {
            dialog("运行记录 · 最近 80 条",store.log.ifBlank { "暂无记录" })
        }, LinearLayout.LayoutParams(dp(104),dp(42)))
        root.place(top)
        val main = LinearLayout(this)
        main.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        root.place(main,14)
        val first = column()
        val second = column()
        if (wide) {
            main.addView(first,LinearLayout.LayoutParams(0,-2,1f))
            main.addView(second,LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=dp(14) })
        } else {
            main.place(first)
            main.place(second,12)
        }
        val head = column(17)
        head.background = shape("104D43",18)
        info = label("",13,"BBEDDB")
        head.place(info)
        summary = label("",20,"FFFFFF")
        summary.paint.isFakeBoldText = true
        head.place(summary,8)
        setup = action("无障碍设置","DFF8EB","0E4B3E") {
            if (PanelService.live != null) settings()
            else AlertDialog.Builder(this).setTitle("启用「轻点 · Edge 面板」")
                .setMessage("无障碍允许读取屏幕控件、操作界面和接收按键。轻点在你启动任务后仅查找 Edge 战斗面板，可按音量减键停止。所有记录保存在本机，不截图、不联网。")
                .setPositiveButton("打开设置") { _,_ -> settings() }.setNegativeButton("取消",null).show()
        }
        head.place(setup,14,44)
        first.place(head)
        val guide = column(15)
        guide.background = shape("FFFFFF")
        guide.place(label("手动   →   点击一次   →   自动",16,"096957"))
        guide.place(label("打开控制条后，回到 Edge 面板再点「启动」。只有读到“自动”才会允许下一次点击。",14,"445F58"),8)
        guide.place(label("拖动标题可移位。用「停止」关闭，或按音量减键紧急停止。",13,"526D66"),8)
        first.place(guide,12)

        val card = column(16)
        card.background = shape("FFFFFF",16)
        observe = Switch(this).apply {
            text = "仅观察"
            textSize = 17f
            isChecked = o.observe
            setTextColor(color("163F35"))
        }
        val hint = label("",13,"546E68")
        fun update() {
            hint.text = if (observe.isChecked) "只显示识别结果，不会点击。" else "启动后将点击手动状态的战斗面板。"
        }
        observe.setOnCheckedChangeListener { _,_ -> update() }
        update()
        card.place(observe,0,40)
        card.place(hint,1)
        period = field(o.interval)
        cool = field(o.cooldown)
        card.place(timing("定时复查","350 – 10000 毫秒",period),16)
        card.place(timing("点击冷却","500 – 30000 毫秒",cool),12)
        second.place(card)
        show = action("保存并打开控制条","096957") { openBar() }
        second.place(show,12,52)
        stop = action("停止并关闭控制条","FCE4DD","8B3527") { PanelService.live?.stop() }
        second.place(stop,8,48)
        second.place(label("运行期间请求保持亮屏。停止后可调整设置。",12,"536E66"),10)
        setContentView(scroll)
    }
    private fun settings() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { dialog("请手动打开设置","在系统设置中搜索无障碍，选择轻点。") }
    }
}
