package com.tvkontrol.tv

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.content.res.ColorStateList
import android.widget.TextView

/**
 * Full-screen "no network" screen drawn above every app, so the block looks
 * like a connection problem rather than a parental lock. It swallows remote-control
 * keys so nothing underneath can be watched or navigated.
 */
class BlockOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var titleView: TextView? = null
    private var subtitleView: TextView? = null

    val isShowing: Boolean get() = root != null

    fun show(title: String, subtitle: String) {
        if (!Settings.canDrawOverlays(ctx)) return
        if (root != null) {
            titleView?.text = title
            subtitleView?.text = subtitle
            return
        }

        val frame = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean = true // block all keys
        }.apply {
            setBackgroundColor(Color.rgb(18, 18, 20))
            isFocusable = true
            isFocusableInTouchMode = true
        }

        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val iconPx = (120 * ctx.resources.displayMetrics.density).toInt()
        column.addView(
            ImageView(ctx).apply { setImageResource(R.drawable.ic_wifi_off) },
            LinearLayout.LayoutParams(iconPx, iconPx).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        titleView = text(title, 34f, Color.WHITE, bold = true).also { column.addView(it) }
        subtitleView = text(subtitle, 20f, Color.rgb(170, 170, 170)).also { column.addView(it) }
        val spinnerPx = (40 * ctx.resources.displayMetrics.density).toInt()
        column.addView(
            ProgressBar(ctx).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(Color.rgb(200, 200, 200))
            },
            LinearLayout.LayoutParams(spinnerPx, spinnerPx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = spinnerPx / 2
                bottomMargin = spinnerPx / 2
            },
        )
        column.addView(text("Kode kesalahan: NET-0x1F", 14f, Color.rgb(110, 110, 110)))
        frame.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.OPAQUE,
        )
        try {
            wm.addView(frame, lp)
            frame.requestFocus()
            root = frame
        } catch (_: Exception) {
            root = null
        }
    }

    fun hide() {
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        titleView = null
        subtitleView = null
    }

    private fun text(s: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = s
        textSize = sizeSp
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(48, 16, 48, 16)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
}
