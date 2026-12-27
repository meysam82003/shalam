package com.meysam.divanemtiaz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.SystemClock

/**
 * One drawing instrument per activity (including previews and dialogs).
 * A delay is the earliest start relative to attachment, not an extra wait after every mark.
 * Only completed animation callbacks can hand the pen to the next field.
 */
internal class WritingQueue {
    private data class Job(val animation: ValueAnimator, val earliest: Long)
    private val pending = ArrayList<Job>()
    private var current: ValueAnimator? = null

    fun play(animation: ValueAnimator, physical: Boolean) {
        if (!physical) {
            animation.start()
            return
        }
        pending.add(Job(animation, SystemClock.uptimeMillis() + animation.startDelay))
        next()
    }

    fun drop(animation: ValueAnimator?) {
        if (animation == null) return
        pending.removeAll { it.animation === animation }
        if (current === animation || animation.isStarted) animation.cancel()
    }

    private fun next() {
        if (current != null || pending.isEmpty()) return
        val job = pending.removeAt(0)
        val active = job.animation
        current = active
        active.startDelay = (job.earliest - SystemClock.uptimeMillis()).coerceAtLeast(0)
        active.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                animation.removeListener(this)
                if (current !== animation) return
                current = null
                next()
            }
        })
        active.start()
    }
}
