package com.meysam.divanemtiaz

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** Require two bursts separated by a quieter sample. No listener on hidden screens. */
internal class NardShake(context:Context,private val roll:()->Unit):SensorEventListener {
    private val manager=context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor=manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val available get()=sensor!=null
    private var armed=true
    private var last=0L
    private var cooldown=0L
    fun start() {
        stop()
        if(sensor!=null) manager?.registerListener(this,sensor,SensorManager.SENSOR_DELAY_GAME)
    }
    fun stop() { manager?.unregisterListener(this); last=0L; armed=true }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {}
    override fun onSensorChanged(e:SensorEvent) {
        val a=e.values
        val power=a[0]*a[0]+a[1]*a[1]+a[2]*a[2]
        val now=e.timestamp/1000000
        if(power<180) armed=true
        if(!armed || power<470 || now<cooldown) return
        armed=false
        if(last>0 && now-last in 90L..560L) {
            last=0L; cooldown=now+1800
            roll()
        } else last=now
    }
}
