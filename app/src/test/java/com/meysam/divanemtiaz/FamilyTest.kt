package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class FamilyTest {
    private val r=FamilyRules(listOf("اسم","شهر","غذا"),listOf("اول","دوم","سوم"))
    @Test fun normalizationDoesNotConflateNearbyAnswers() {
        assertEquals("کیا",FamilyLexicon.key(" كِـي ‌ا ",true))
        assertEquals("انار",FamilyLexicon.key("انار",true))
        assertEquals("ارش",FamilyLexicon.key("آرش",true))
        assertEquals("آرش",FamilyLexicon.key("آرش",false))
        assertEquals("حرف نادرست",FamilyLexicon.check("اسم","آرش",'ا',false))
        assertTrue(FamilyLexicon.check("اسم","ساررا",'س',true).startsWith("شاید"))
        assertEquals("نیاز به داوری",FamilyLexicon.check("کتاب","سرو",'س',true))
        assertTrue(FamilyLexicon.entries.size>=14)
        assertThrows(IllegalArgumentException::class.java) { r.copy(categories=listOf("كي","کی")) }
    }
    @Test fun unknownAndTiedVoteBlockScoringUntilAdjudicated() {
        val j=FamilyJudge(r,'س',listOf(listOf("سارا","ساری","سوپ"),listOf("سارا","سنندج",""),listOf("ساررا","اهواز","")))
        assertNull(j.accepted(6))
        assertThrows(IllegalArgumentException::class.java) { j.finish() }
        j.challenge(6)
        assertThrows(IllegalArgumentException::class.java) { j.vote(6,2,true) }
        j.vote(6,0,true)
        assertThrows(IllegalArgumentException::class.java) { j.vote(6,0,false) }
        j.vote(6,1,false)
        assertNull(j.accepted(6))
        j.rule(6,false,"املای نادرست")
        assertEquals(listOf(35,15,0),j.finish())
        assertThrows(IllegalArgumentException::class.java) { j.rule(6,true,"تغییر") }
        assertThrows(IllegalArgumentException::class.java) { j.finish() }
    }
    @Test fun customPointsAndCollectiveVoteRecomputeEveryone() {
        val j=FamilyJudge(r.copy(scores=listOf(9,4,19,1)),'ا',listOf(listOf("آرش","اهواز","آش"),listOf("ارش","اهواز",""),listOf("","آبادان","")))
        j.challenge(0)
        j.vote(0,1,false);j.vote(0,2,false)
        assertEquals(listOf(24,24,11),j.finish())
    }
    @Test fun allLettersThenResetAndSeparateTeams() {
        val m=FamilyMatch(r.copy(names=r.names+"چهارم",avatars=listOf(1,2,3,4),rounds=30,teams=true),"کاغذی")
        val n=m.rules.alphabet.length
        val random=Random(90)
        val used=mutableSetOf<Char>()
        repeat(n) {
            val l=m.draw(random)
            assertTrue(used.add(l))
            m.record(it+1,l,listOf(1,2,3,4))
            assertThrows(IllegalArgumentException::class.java) { m.record(it+1,l,listOf(1,1,1,1)) }
        }
        assertEquals(n,m.available().length)
        assertEquals(listOf(4*n,6*n),m.teamScores)
        assertEquals(m.history,FamilyMatch.decode(m.encode()).history)
    }
    @Test fun backupsExcludeDraftsAndRestoreOnce() {
        fun memory()=object:KeyValueStore {
            val map=mutableMapOf<String,String?>()
            override fun get(key:String)=map[key]
            override fun write(changes:Map<String,String?>) { map.putAll(changes) }
        }
        val repo=GameRepository(memory())
        val m=FamilyMatch(r,"شبکه")
        repo.store.write(mapOf("family_live_"+m.id to "private draft"))
        m.record(1,'م',listOf(10,20,5))
        FamilyBook(repo.store).save(m)
        val copy=repo.exportBackup()
        assertFalse(copy.toString().contains("private draft"))
        val other=GameRepository(memory())
        repeat(2) { other.importBackup(copy,false) }
        val book=FamilyBook(other.store)
        assertEquals(listOf(m.id),book.ids)
        assertEquals(m.history,book.read(m.id).history)
    }
    @Test fun saltsBindSeatRoundOrderAndLastPreLockDraft() {
        val c=FamilyCapture(r,"round1",'ا')
        val s=FamilySeal.nonce()
        val words=listOf("امیر","اهواز","املت")
        val hash=FamilySeal.digest(c.tag,1,s,words)
        assertNotEquals(hash,FamilySeal.digest(c.tag,1,FamilySeal.nonce(),words))
        assertNotEquals(hash,FamilySeal.digest(c.tag,2,s,words))
        assertNotEquals(hash,FamilySeal.digest("round2",1,s,words))
        c.commit(1,c.tag,hash)
        assertFalse(c.checkpoint().toString().contains("اهواز"))
        assertThrows(IllegalArgumentException::class.java) { c.reveal(1,c.tag,s,words) }
        c.lock()
        val b=FamilyCapture.restore(r,JSONObject(c.checkpoint().toString()))
        assertEquals(hash,b.request(1))
        assertThrows(IllegalArgumentException::class.java) { b.commit(1,c.tag,hash) }
        assertThrows(IllegalArgumentException::class.java) { b.reveal(1,c.tag,s,words.reversed()) }
        b.reveal(1,c.tag,s,words)
        assertThrows(IllegalArgumentException::class.java) { b.reveal(1,c.tag,s,words) }
        assertEquals(listOf(0,60,0),b.judge().finish())
    }
    @Test(timeout=15000) fun encryptedCommitDisconnectRejoinAndOpenOnLoopback() {
        val loop=java.net.InetAddress.getLoopbackAddress()
        val c=FamilyCapture(r,FamilySeal.nonce(),'م')
        val words=listOf("میثم","مشهد","ماکارونی")
        val salt=FamilySeal.nonce()
        val hash=FamilySeal.digest(c.tag,1,salt,words)
        repeat(2) { step ->
            val secret=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            java.net.ServerSocket(0,1,loop).use { server ->
                val work=java.util.concurrent.FutureTask {
                    server.accept().use { socket ->
                        socket.soTimeout=4000
                        val link=LanPipe(socket,secret,true)
                        if(step==0) {
                            val msg=link.read()
                            assertFalse(msg.contains(words.first()))
                            c.commit(1,c.tag,msg)
                            c.lock()
                        } else {
                            link.send(c.request(1))
                            val data=JSONObject(link.read())
                            c.reveal(1,c.tag,data.getString("salt"),data.getJSONArray("sheet").words())
                        }
                    }
                }
                Thread(work).start()
                java.net.Socket(loop,server.localPort).use { socket ->
                    socket.soTimeout=4000
                    val link=LanPipe(socket,secret,false)
                    if(step==0) link.send(hash)
                    else {
                        assertEquals(hash,link.read())
                        link.send(JSONObject().put("salt",salt).put("sheet",org.json.JSONArray(words)).toString())
                    }
                }
                work.get()
            }
        }
        assertEquals(listOf(0,60,0),c.judge().finish())
    }
    @Test fun callerMustProveStopBeforeOtherSheetsOpen() {
        val rules=r.copy(minimum=2)
        val a=FamilyCapture(rules,"round",'س')
        val salt=FamilySeal.nonce()
        val sheet=listOf("سارا","ساری","")
        val invalid=listOf("سارا","","")
        a.commit(0,a.tag,FamilySeal.digest(a.tag,0,salt,sheet))
        a.commit(1,a.tag,FamilySeal.digest(a.tag,1,salt,invalid))
        a.lock(1)
        val c=FamilyCapture.restore(rules,a.checkpoint())
        assertEquals("",c.request(0))
        assertThrows(IllegalArgumentException::class.java) { c.reveal(1,c.tag,salt,invalid) }
        assertFalse(c.locked)
        c.commit(1,c.tag,FamilySeal.digest(c.tag,1,salt,sheet))
        c.lock(1)
        c.reveal(1,c.tag,salt,sheet)
        assertTrue(c.request(0).isNotBlank())
        c.reveal(0,c.tag,salt,sheet)
        assertTrue(c.complete)
    }
    @Test fun restoredReviewRetainsPendingVoteFinalDecisionAndFocus() {
        val c=FamilyCapture(r,FamilySeal.nonce(),'س')
        val s=FamilySeal.nonce()
        val sheet=listOf("سارا","ساری","سوپ")
        c.commit(0,c.tag,FamilySeal.digest(c.tag,0,s,sheet))
        c.lock()
        c.reveal(0,c.tag,s,sheet)
        val j=c.judge()
        j.challenge(0)
        j.vote(0,1,true)
        j.challenge(1)
        j.vote(1,1,false)
        j.vote(1,2,false)
        j.rule(2,true,"داور")
        val saved=JSONObject(c.checkpoint().toString())
        val resumed=FamilyCapture.restore(r,saved).judge()
        assertEquals(2,resumed.restore(JSONObject(j.checkpoint(2).toString())))
        assertNull(resumed.accepted(0))
        assertTrue(resumed.voted(0,1))
        assertThrows(IllegalArgumentException::class.java) { resumed.vote(0,1,false) }
        assertEquals(false,resumed.accepted(1))
        assertEquals(j.reason(1),resumed.reason(1))
        assertEquals("داور",resumed.reason(2))
        resumed.vote(0,2,true)
        assertEquals(listOf(40,0,0),resumed.finish())
        saved.getJSONArray("sheets").getJSONArray(0).put(1,"سنندج")
        assertThrows(IllegalArgumentException::class.java) { FamilyCapture.restore(r,saved) }
    }
    @Test fun invalidCheckpointNeverAppliesPartialVotesOrEarlyReveal() {
        val c=FamilyCapture(r,FamilySeal.nonce(),'م')
        val s=FamilySeal.nonce()
        val sheet=listOf("میثم","مشهد","ماکارونی")
        c.commit(0,c.tag,FamilySeal.digest(c.tag,0,s,sheet))
        val early=c.checkpoint()
        early.getJSONArray("sheets").put(0,org.json.JSONArray(sheet))
        assertThrows(IllegalArgumentException::class.java) { FamilyCapture.restore(r,early) }
        c.lock()
        c.reveal(0,c.tag,s,sheet)
        val j=c.judge()
        j.challenge(0)
        j.vote(0,1,true)
        val restored=c.judge()
        assertThrows(IllegalArgumentException::class.java) { restored.restore(j.checkpoint(0).put("cell",-1)) }
        val invalid=j.checkpoint(1)
        val votes=invalid.getJSONArray("changes").getJSONObject(0).getJSONArray("votes")
        votes.put(votes.getJSONObject(0))
        assertThrows(IllegalArgumentException::class.java) { restored.restore(invalid) }
        assertFalse(restored.disputed(0))
        votes.getJSONObject(1).put("seat",0)
        assertThrows(IllegalArgumentException::class.java) { restored.restore(invalid) }
        assertFalse(restored.disputed(0))
        val legacy=c.checkpoint().apply { remove("salts") }
        assertEquals(listOf(60,0,0),FamilyCapture.restore(r,legacy).judge().finish())
    }
    @Test fun burstCoalescesUntilHostReceiptAndStopKeepsPriority() {
        val gate=FamilyReceipts()
        assertTrue(gate.offer(false))
        gate.sent("first")
        repeat(72) { assertFalse(gate.offer(false)) }
        assertFalse(gate.acknowledge("stale"))
        assertTrue(gate.acknowledge("first"))
        assertTrue(gate.offer(false))
        gate.sent("latest")
        assertFalse(gate.offer(false))
        assertTrue(gate.offer(true))
        gate.sent("stop")
        assertFalse(gate.acknowledge("latest"))
        assertFalse(gate.offer(false))
        assertTrue(gate.acknowledge("stop"))
        assertFalse(gate.acknowledge("stop"))
    }
}
