package com.lhope.bot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent

class LhopeAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var active: LhopeAccessibilityService? = null

        fun tapAt(x: Float, y: Float, result: (Boolean) -> Unit) {
            val service = active
            if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                result(false)
                return
            }
            service.performTap(x, y, result)
        }

        fun isEnabled(): Boolean = active != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }

    private fun performTap(x: Float, y: Float, result: (Boolean) -> Unit) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                result(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                result(false)
            }
        }, null)
        if (!accepted) result(false)
    }
}
