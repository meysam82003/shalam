package com.meysam.divanemtiaz

import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

/** Pre-lock messages contain only the digest of a locally salted, seat-bound snapshot. */
internal object FamilySeal {
    fun topic(seat:Int)="FAMILY1.$seat"
    fun nonce()=B64.encode(ByteArray(16).also { SecureRandom().nextBytes(it) },true)
    fun digest(round:String,seat:Int,salt:String,words:List<String>):String {
        require(salt.length in 20..24 && words.size in 1..10 && words.all { it.length<=24 })
        val data=JSONArray().put("family-1").put(round).put(seat).put(salt).put(JSONArray(words)).toString()
        return B64.encode(MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8)),true)
    }
}

internal class FamilyCapture(val rules:FamilyRules,val tag:String,val letter:Char) {
    private val hashes=mutableMapOf<Int,String>()
    private val opened=mutableMapOf<Int,List<String>>()
    var locked=false
        private set
    init { require(letter in rules.alphabet && rules.names.size>=2) }
    fun commit(seat:Int,token:String,hash:String) {
        require(!locked && token==tag && seat in rules.names.indices && hash.length in 43..44)
        hashes[seat]=hash
    }
    var pendingStop:Int?=null
        private set
    fun lock(stopper:Int?=null) {
        require(!locked && (stopper==null || stopper in hashes))
        pendingStop=stopper
        locked=true
        for(i in rules.names.indices) if(i !in hashes) opened[i]=List(rules.categories.size) { "" }
    }
    fun request(seat:Int):String {
        require(locked && seat in rules.names.indices)
        return if(seat in opened || pendingStop!=null && seat!=pendingStop) "" else hashes.getValue(seat)
    }
    fun reveal(seat:Int,token:String,secret:String,words:List<String>) {
        require(locked && token==tag && seat !in opened && words.size==rules.categories.size)
        require(FamilySeal.digest(tag,seat,secret,words)==hashes[seat])
        if(pendingStop!=null) {
            require(seat==pendingStop)
            if(words.count { FamilyLexicon.key(it,rules.merge).isNotBlank() } < rules.minimum) {
                pendingStop=null
                locked=false
                opened.clear()
                hashes.remove(seat)
                throw IllegalArgumentException("Invalid stop")
            }
            pendingStop=null
        }
        opened[seat]=words.toList()
    }
    val complete get()=locked && opened.size==rules.names.size
    fun judge():FamilyJudge {
        require(complete)
        return FamilyJudge(rules,letter,rules.names.indices.map { opened.getValue(it) })
    }
    fun checkpoint()=JSONObject().put("t",tag).put("l",letter.toString()).put("locked",locked).put("stop",pendingStop?:-1)
        .put("hashes",JSONArray().apply { rules.names.indices.forEach { put(hashes[it].orEmpty()) } })
        .put("sheets",JSONArray().apply { rules.names.indices.forEach { put(JSONArray(opened[it].orEmpty())) } })
    companion object {
        fun restore(rules:FamilyRules,o:JSONObject):FamilyCapture {
            val c=FamilyCapture(rules,o.getString("t"),o.getString("l").single())
            rules.names.indices.forEach { i ->
                val hash=o.getJSONArray("hashes").getString(i)
                if(hash.isNotEmpty()) c.commit(i,c.tag,hash)
            }
            if(o.getBoolean("locked")) {
                c.lock(o.optInt("stop",-1).takeIf { it>=0 })
                rules.names.indices.forEach { i ->
                    val sheet=o.getJSONArray("sheets").getJSONArray(i).words()
                    if(sheet.isNotEmpty()) {
                        require(sheet.size==rules.categories.size && sheet.all { it.length<=24 })
                        c.opened[i]=sheet
                    }
                }
            }
            return c
        }
    }
}
