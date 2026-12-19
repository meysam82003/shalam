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
    private val secrets=mutableMapOf<Int,String>()
    var locked=false
        private set
    init { require(letter in rules.alphabet && rules.names.size>=2) }
    fun commit(seat:Int,token:String,hash:String) {
        require(!locked && token==tag && seat in rules.names.indices && hash.length==43 && B64.encode(B64.decode(hash),true)==hash)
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
        secrets[seat]=secret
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
        .apply {
            // Previous checkpoints do not carry salts. Keep those readable while verifying every new opening.
            if(opened.keys.all { it !in hashes || it in secrets }) {
                put("salts",JSONArray(rules.names.indices.map { secrets[it].orEmpty() }))
            }
        }
    companion object {
        fun restore(rules:FamilyRules,o:JSONObject):FamilyCapture {
            val c=FamilyCapture(rules,o.getString("t"),o.getString("l").single())
            val hashes=o.getJSONArray("hashes")
            val sheets=o.getJSONArray("sheets")
            val salts=if(o.has("salts")) o.getJSONArray("salts") else null
            val n=rules.names.size
            require(hashes.length()==n && sheets.length()==n && (salts==null || salts.length()==n))
            rules.names.indices.forEach { i ->
                val hash=hashes.getString(i)
                if(hash.isNotEmpty()) c.commit(i,c.tag,hash)
            }
            val stop=o.optInt("stop",-1)
            require(stop in -1 until n && (stop==-1 || o.getBoolean("locked")))
            if(o.getBoolean("locked")) c.lock(stop.takeIf { it>=0 })
            rules.names.indices.forEach { i ->
                val sheet=sheets.getJSONArray(i).words()
                val secret=salts?.getString(i).orEmpty()
                when {
                    i !in c.hashes -> require(secret.isEmpty() && sheet==c.opened[i].orEmpty())
                    sheet.isEmpty() -> require(secret.isEmpty())
                    else -> {
                        require(c.locked && c.pendingStop==null)
                        if(salts!=null) c.reveal(i,c.tag,secret,sheet)
                        else {
                            require(sheet.size==rules.categories.size && sheet.all { it.length<=24 })
                            c.opened[i]=sheet
                        }
                    }
                }
            }
            return c
        }
    }
}

/** One in-flight receipt per writer. Keep its draft until host receipt or lock, coalescing edits meanwhile. */
internal class FamilyReceipts {
    private var sent:String?=null
    private var dirty=false
    fun offer(stop:Boolean):Boolean {
        if(!stop && sent!=null) {
            dirty=true
            return false
        }
        dirty=false
        return true
    }
    fun sent(hash:String) { sent=hash }
    fun acknowledge(hash:String):Boolean {
        if(hash!=sent) return false
        sent=null
        return dirty.also { dirty=false }
    }
}
