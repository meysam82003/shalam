package com.meysam.divanemtiaz

import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private fun randomBytes(n:Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
private fun hash(bytes:ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
private fun tag(s:String) = B64.encode(hash(s.toByteArray()).copyOf(16),true)
private fun unpack(s:String,size:Int) = B64.decode(s).also {
    require(it.size == size && B64.encode(it,true) == s)
}

/** The six-digit discovery label never authorizes a connection. Both entry paths
 * require the private invitation, plus a separate credential for an occupied seat. */
internal class Invite(private val ip:InetAddress?, val port:Int, val key:ByteArray, val topic:String) {
    val address:InetAddress get()=requireNotNull(ip)
    val radio get()=ip==null
    var peer:String?=null
    fun service():java.util.UUID=java.nio.ByteBuffer.wrap(hash("Divan.BT.$topic".toByteArray()+key)).run{java.util.UUID(long,long)}
    val label:String get() = hash(key).take(4).fold(0L) { v,b -> v*256+(b.toInt() and 255) }
        .rem(1000000).toString().padStart(6,'0')
    fun qr() = if(radio)"DIVAN-BT-1|$topic|${code()}" else "$QR_HEADER|$topic|${B64.encode(address.address,true)}|$port|${B64.encode(key,true)}"
    fun code() = B64.encode(key.copyOf(16),true)
    fun manualAddress() = if(radio)"BT/$topic" else "${address.hostAddress}:$port/$topic"

    companion object {
        const val QR_VERSION = 2
        private const val QR_PREFIX = "DIVAN-LAN-"
        private const val QR_HEADER = "$QR_PREFIX$QR_VERSION"
        const val MAX_QR_LENGTH = 160

        fun unsupportedQrVersion(qr: String): Int? {
            if (qr.length > MAX_QR_LENGTH || '|' !in qr) return null
            val header = qr.substringBefore('|')
            val version = header.removePrefix(QR_PREFIX).toIntOrNull() ?: return null
            return version.takeIf { it > 0 && it != QR_VERSION && header == "$QR_PREFIX$it" }
        }

        private fun create(ip:InetAddress,port:Int,key:ByteArray,topic:String):Invite {
            require(ip is Inet4Address && ip.isSiteLocalAddress && port in 1024..65535)
            require(topic.matches(Regex("[A-Z0-9.]{1,48}")))
            return Invite(ip,port,key,topic)
        }
        private fun expand(seed:ByteArray) = seed + hash(seed).copyOf(16)
        fun bluetooth(topic:String,code:String?=null):Invite{
            require(topic.matches(Regex("[A-Z0-9.]{1,48}")))
            return Invite(null,0,expand(if(code==null)randomBytes(16) else unpack(code,16)),topic)
        }
        fun issue(ip:Inet4Address,port:Int,topic:String) = create(ip,port,expand(randomBytes(16)),topic)
        fun parse(qr:String,topic:String):Invite {
            require(qr.length <= MAX_QR_LENGTH)
            val f=qr.split('|')
            if(f.size==3 && f[0]=="DIVAN-BT-1" && f[1]==topic)return bluetooth(topic,f[2]).also{require(it.qr()==qr)}
            require(f.size==5 && f[0]==QR_HEADER && f[1]==topic)
            return create(InetAddress.getByAddress(unpack(f[2],4)),f[3].toInt(),unpack(f[4],32),topic)
                .also { require(it.qr()==qr) }
        }
        fun manual(ip:String,port:Int,code:String,topic:String):Invite {
            require(ip.length<=15 && code.length==22)
            val parts=ip.split('.')
            require(parts.size==4)
            val address=InetAddress.getByAddress(ByteArray(4) { i ->
                val n=parts[i].toInt()
                require(n in 0..255 && n.toString()==parts[i])
                n.toByte()
            })
            return create(address,port,expand(unpack(code,16)),topic)
        }
        fun fromAddress(text:String,code:String,topics:List<String>):Invite {
            require(text.length<=90)
            if(text.startsWith("BT/"))return bluetooth(text.drop(3).also{require(it in topics)},code)
            val f=text.split(':','/')
            require(f.size==3 && f[2] in topics)
            return manual(f[0],f[1].toInt(),code,f[2]).also { require(it.manualAddress()==text) }
        }
    }
}

/** Enrolment is deliberately distinct from possession of a short-lived QR.
 * Only explicit host approval pins the guest. Never send an existing secret
 * on a new enrolment, even if a different host repeats a previous room ID. */
internal class ConnectSession private constructor(val channel:String,private val room:String, private val pin:()->Unit) {
    internal fun matchesMatch(topic:String,id:String)=room==tag("$id|$topic")
    private var approved=false
    @Synchronized fun approve() {
        if(!approved) { pin(); approved=true }
    }
    companion object {
        private fun proof(secret:ByteArray,s:String):ByteArray = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret,"HmacSHA256"))
            doFinal(s.toByteArray())
        }
        fun accept(pipe:LanPipe, store:KeyValueStore, topic:String, matchId:String, rules:String):ConnectSession {
            require(matchId.isNotBlank() && rules.isNotBlank())
            val room=tag("$matchId|$topic")
            val key="connect_owner_$room"
            val old=store.get(key)
            val ruleId=tag(rules)
            val channel=B64.encode(randomBytes(16),true)
            val saved=old?.split('|')
            if(saved!=null) require(saved.size==3 && saved[0]==ruleId)
            val enrollment=saved?.get(1) ?: channel
            val header="DIVAN2|$topic|$room|$ruleId|$channel|$enrollment"
            pipe.send(header)
            val reply=pipe.read().split('|')
            require(reply.size==3 && reply[0]=="JOIN2" && reply[1]==channel)
            val data=unpack(reply[2],32)
            val secret=if(saved==null) data else unpack(saved[2],32).also {
                require(MessageDigest.isEqual(data,proof(it,"guest|$header")))
            }
            pipe.send("OK2|$channel|"+B64.encode(proof(secret,"host|$header"),true))
            val record="$ruleId|$enrollment|"+B64.encode(secret,true)
            return ConnectSession(channel,room) {
                synchronized(ConnectSession::class.java) {
                    check(store.get(key)==old)
                    if(old==null) store.write(mapOf(key to record))
                }
            }
        }
        fun join(pipe:LanPipe,store:KeyValueStore,topic:String):ConnectSession {
            val header=pipe.read()
            val f=header.split('|')
            require(f.size==6 && f[0]=="DIVAN2" && f[1]==topic)
            for(i in 2..5) unpack(f[i],16)
            val channel=f[4]
            val key="connect_guest_"+tag("$topic|${f[2]}|${f[3]}|${f[5]}")
            val fresh=f[5]==channel
            if(fresh) require(store.get(key)==null)
            val secret=if(fresh) randomBytes(32) else unpack(requireNotNull(store.get(key)),32)
            val reply=if(fresh) secret else proof(secret,"guest|$header")
            pipe.send("JOIN2|$channel|"+B64.encode(reply,true))
            val ack=pipe.read().split('|')
            require(ack.size==3 && ack[0]=="OK2" && ack[1]==channel)
            require(MessageDigest.isEqual(unpack(ack[2],32),proof(secret,"host|$header")))
            if(fresh) synchronized(ConnectSession::class.java) {
                require(store.get(key)==null)
                store.write(mapOf(key to B64.encode(secret,true)))
            }
            return ConnectSession(channel,f[2]) {}
        }
    }
}
