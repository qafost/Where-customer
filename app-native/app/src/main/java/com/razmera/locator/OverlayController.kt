package com.razmera.locator

import android.content.Context
import android.view.View

/**
 * The single gate to the floating bubble. Every caller (settings switch, notification, service)
 * goes through here, and the view reference is static so two bubbles cannot exist in a process.
 */
object OverlayController {
    @Volatile
    private var bubbleView: View? = null

    @Volatile
    private var running = false

    fun isShowing(): Boolean = running

    /** Only the service touches the view; it reports what it attached so we can clear it. */
    internal fun attach(view: View?) {
        bubbleView?.let { old ->
            if (old !== view) {
                runCatching { (old.parent as? android.view.ViewGroup)?.removeView(old) }
            }
        }
        bubbleView = view
        running = view != null
    }

    internal fun onServiceGone() {
        bubbleView = null
        running = false
    }

    fun show(context: Context) {
        if (running) return
        OverlayService.start(context)
    }

    fun hide(context: Context) {
        OverlayService.stop(context)
        bubbleView = null
        running = false
    }
}
