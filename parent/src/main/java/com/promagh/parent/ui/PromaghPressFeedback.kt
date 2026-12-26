package com.promagh.parent.ui

import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator

internal fun applyPromaghPressFeedback(view: View) {
    view.setOnTouchListener { target, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> target.animate().scaleX(0.975f).scaleY(0.975f)
                .setDuration(85L).setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_OUTSIDE ->
                target.animate().scaleX(1f).scaleY(1f).setDuration(145L)
                    .setInterpolator(DecelerateInterpolator()).start()
        }
        false
    }
}
