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
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen black screen drawn above every app. It swallows remote-control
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
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }

        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        column.addView(text("🔒", 72f, Color.WHITE))
        titleView = text(title, 40f, Color.WHITE, bold = true).also { column.addView(it) }
        subtitleView = text(subtitle, 22f, Color.LTGRAY).also { column.addView(it) }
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
