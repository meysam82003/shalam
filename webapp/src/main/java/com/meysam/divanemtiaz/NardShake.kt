package com.meysam.divanemtiaz

/** Mobile sensor control is only offered by native Android. */
internal class NardShake(context:android.content.Context,roll:()->Unit) {
    val available=false
    fun start() {}
    fun stop() {}
}
