package local.smarttap

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

fun Context.dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()
fun color(s: String) = Color.parseColor("#$s")
fun Context.shape(hex: String, radius: Int = 14) = GradientDrawable().apply {
    setColor(color(hex))
    cornerRadius = dp(radius).toFloat()
}
fun Context.label(value: String, size: Int = 15, ink: String = "183731") = TextView(this).apply {
    text = value
    textSize = size.toFloat()
    setTextColor(color(ink))
    includeFontPadding = false
    setLineSpacing(dp(3).toFloat(),1f)
}
fun Context.action(value: String, bg: String, ink: String = "FFFFFF", fn: () -> Unit) =
    Button(this).apply {
        text = value
        textSize = 15f
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        background = shape(bg,11)
        setTextColor(color(ink))
        setPadding(dp(6),0,dp(6),0)
        setOnClickListener { fn() }
    }
fun LinearLayout.place(child: View, top: Int = 0, height: Int = -2) {
    addView(child, LinearLayout.LayoutParams(-1,if(height<0) height else context.dp(height)).apply {
        topMargin = context.dp(top)
    })
}
fun LinearLayout.half(child: View, gap: Int = 0) {
    addView(child,LinearLayout.LayoutParams(0,-1,1f).apply { leftMargin=context.dp(gap) })
}
fun Context.column(pad: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad),dp(pad),dp(pad),dp(pad))
}
