package com.chessrpc.android

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator

object UiMotion {
    private val easeOut = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    @SuppressLint("ClickableViewAccessibility")
    fun attachPressFeedback(vararg views: View) {
        for (view in views) {
            view.setOnTouchListener { v, event ->
                if (!v.isEnabled) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(0.97f)
                            .scaleY(0.97f)
                            .setDuration(100L)
                            .setInterpolator(easeOut)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(160L)
                            .setInterpolator(easeOut)
                            .start()
                    }
                }
                false
            }
        }
    }

    fun hapticTap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun hapticConfirm(view: View) {
        val flag = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(flag)
    }

    fun setVisibleSmooth(view: View, visible: Boolean) {
        val currentlyVisible = view.visibility == View.VISIBLE
        if (currentlyVisible == visible) return

        view.animate().cancel()
        if (visible) {
            view.alpha = 0f
            view.scaleX = 0.97f
            view.scaleY = 0.97f
            view.visibility = View.VISIBLE
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(easeOut)
                .start()
        } else {
            view.animate()
                .alpha(0f)
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(150L)
                .setInterpolator(easeOut)
                .withEndAction {
                    view.visibility = View.GONE
                    view.alpha = 1f
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
                .start()
        }
    }
}
