package com.pact.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.pact.app.R

/** Full-screen protective overlay drawn by the accessibility service (no extra permission needed). */
class OverlayController(private val svc: AccessibilityService) {

    class Spec(
        val kind: String,
        val title: String,
        val message: String,
        val primary: String,
        val onPrimary: () -> Unit = {},
        val secondary: String? = null,
        val onSecondary: (() -> Unit)? = null,
        val autoDismissMs: Long = 0,
        val buttonDelayMs: Long = 0,
        val opaque: Boolean = false,
        val dismissOnPrimary: Boolean = true
    )

    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    var kind: String? = null
        private set
    val isShowing: Boolean get() = view != null

    private fun dp(v: Int) = (v * svc.resources.displayMetrics.density).toInt()

    private fun pill(color: Int, stroke: Boolean = false): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        if (stroke) { setColor(Color.TRANSPARENT); setStroke(dp(1), 0xFF34445E.toInt()) } else setColor(color)
    }

    fun show(spec: Spec) {
        handler.post {
            dismissNow()
            val root = FrameLayout(svc)
            root.setBackgroundColor(if (spec.opaque) 0xFF050A16.toInt() else 0xF5050A16.toInt())
            root.isClickable = true
            root.isFocusableInTouchMode = true
            root.setOnKeyListener { _, code, _ -> code == KeyEvent.KEYCODE_BACK }

            val col = LinearLayout(svc).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(28), dp(24), dp(28), dp(24))
            }
            val logo = ImageView(svc).apply { setImageResource(R.drawable.pact_icon_foreground) }
            col.addView(logo, LinearLayout.LayoutParams(dp(110), dp(110)))
            col.addView(TextView(svc).apply {
                text = spec.title; setTextColor(0xFFF5F8FF.toInt()); textSize = 22f
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(10))
            })
            col.addView(TextView(svc).apply {
                text = spec.message; setTextColor(0xFFB5C2D9.toInt()); textSize = 15f; gravity = Gravity.CENTER
                setLineSpacing(0f, 1.15f)
            })
            val primary = Button(svc).apply {
                text = spec.primary; setTextColor(Color.WHITE); isAllCaps = false; textSize = 16f
                typeface = Typeface.DEFAULT_BOLD; background = pill(0xFF159BFF.toInt())
                isEnabled = spec.buttonDelayMs <= 0
                alpha = if (isEnabled) 1f else 0.4f
                setOnClickListener {
                    if (spec.dismissOnPrimary) dismissNow()
                    spec.onPrimary()
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(28) }
            col.addView(primary, lp)
            if (spec.secondary != null) {
                col.addView(Button(svc).apply {
                    text = spec.secondary; setTextColor(0xFFC9D3E3.toInt()); isAllCaps = false; textSize = 15f
                    background = pill(0, stroke = true)
                    setOnClickListener { dismissNow(); spec.onSecondary?.invoke() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(12) })
            }
            root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

            val params = WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            )
            try {
                wm.addView(root, params)
                view = root
                kind = spec.kind
                root.requestFocus()
                if (spec.buttonDelayMs > 0) handler.postDelayed({ primary.isEnabled = true; primary.alpha = 1f }, spec.buttonDelayMs)
                if (spec.autoDismissMs > 0) handler.postDelayed({ if (view === root) dismissNow() }, spec.autoDismissMs)
            } catch (_: Exception) { view = null; kind = null }
        }
    }

    fun dismiss() { handler.post { dismissNow() } }

    private fun dismissNow() {
        val v = view ?: return
        try { wm.removeView(v) } catch (_: Exception) { }
        view = null
        kind = null
    }
}
