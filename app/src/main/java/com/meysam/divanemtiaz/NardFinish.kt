package com.meysam.divanemtiaz

import android.content.Context
import android.media.MediaPlayer

/** Cosmetic choices are local. Never include a skin or a playback preference in a legal move. */
internal class NardFinish(private val store:KeyValueStore) {
    companion object {
        val boards=listOf("گردوی قاجار","خاتم شیراز","منبت","مرمر سیاه","مرمر سفید","مخمل زمردی","مخمل یاقوتی","لاجورد","فیروزهٔ نیشابور","شیشه","چوب کلاسیک","مینیمال")
        val pieces=listOf("عاج","آبنوس","گردو","ماهون","مرمر","زمرد","یاقوت","فیروزه","لاجورد","نقره","طلا","بلور","مس","آمتیست","یشم","انار","افرا","مالاکیت","رزگلد","عقیق")
        val dice=listOf("کلاسیک","یاقوت","گردو","مرمر","عاج","زمرد","لاجورد","فیروزه","انار","طلایی","نقره‌ای","کریستال","شیشه","برنز","صدف")
        val glow=listOf(0xff5dffe1.toInt(),0xffffda62.toInt(),0xffb7ff51.toInt(),0xff93ccff.toInt())
        val extraBoards=setOf(2,3,4,8,9)
        fun key(kind:String,index:Int):String?=when {
            kind=="board" && index in extraBoards -> "nard.boards"
            kind=="dice" && index>=9 -> "nard.dice"
            kind in listOf("light","dark") && index>=12 -> "nard.pieces"
            else -> null
        }
    }
    fun get(k:String,default:Int=0)=store.get("nard_"+k)?.toIntOrNull()?:default
    fun set(k:String,v:Int)=store.write(mapOf("nard_"+k to v.toString()))
    private fun skin(k:String,n:Int,default:Int):Int {
        val v=get(k,default).coerceIn(0,n-1)
        return if(key(k,v)?.let { ProState.access(it).allowed }==false) default else v
    }
    val board=skin("board",boards.size,when(store.get("nard_blue")){"1"->7;"0"->5;else->0})
    val light=skin("light",pieces.size,0)
    val dark=skin("dark",pieces.size,1).let { if(it!=light) it else if(light==1) 0 else 1 }
    val die=skin("dice",dice.size,0)
    val mirror=get("mirror")==1
    val guides=get("guides",1)==1
    val depth=get("depth",1)==1
    val quality=get("quality",1).coerceIn(0,2)
    val highlight=glow[get("glow").coerceIn(glow.indices)]
    val shadow=get("shadow",2).coerceIn(0,3)
    val speed=listOf(0,130,220,350)[get("speed",2).coerceIn(0,3)]
    val background=listOf(0,0xff121c2a.toInt(),0xff152e28.toInt(),0xff301824.toInt())[get("bg").coerceIn(0,3)]
    fun piece(s:Int)=if(s==1) light else dark
}

internal class NardAudio(private val context:Context) {
    private val pool=mutableMapOf<String,MediaPlayer>()
    fun play(name:String) {
        runCatching {
            val sound=pool[name]?:run {
                val id=context.resources.getIdentifier("nard_"+name,"raw",context.packageName)
                if(id==0) return
                MediaPlayer.create(context,id)?.also { pool[name]=it }?:return
            }
            sound.seekTo(0)
            sound.start()
        }
    }
    fun release() { pool.values.forEach { it.release() }; pool.clear() }
}
