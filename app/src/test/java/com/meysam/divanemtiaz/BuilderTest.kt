package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class BuilderTest {
    private val store=object:KeyValueStore {
        val map=mutableMapOf<String,String?>()
        override fun get(key:String)=map[key]
        override fun write(changes:Map<String,String?>) { map.putAll(changes) }
    }
    private val names=listOf("سارا","رضا")
    @Test fun allTemplatesPlayReplayAndUndo() {
        for(k in TemplateKind.values()) {
            val spec=Blueprint(k,rounds=2,gain=3,multiplier=2)
            assertEquals(spec,Blueprint.parse(spec.json().toString()))
            val m=BuiltMatch(spec,names,13)
            val seen=mutableSetOf<String>()
            while(!m.finished) {
                if(k.examples.isNotEmpty()) assertTrue(seen.add(m.item))
                val v=when(k) {
                    TemplateKind.GRID -> listOf(0,3,1,4,2)[m.revision]
                    TemplateKind.CARDS -> 0
                    else -> 1-m.turn
                }
                val old=m.revision
                m.play(old,v)
                assertThrows(IllegalArgumentException::class.java) { m.play(old,v) }
            }
            val replay=BuiltMatch.decode(JSONObject(m.json().toString()))
            assertTrue(replay.finished)
            assertEquals(m.cardIds,replay.cardIds)
            assertEquals(m.totals,replay.totals)
            when(k) {
                TemplateKind.GRID -> assertEquals(listOf(6,0),m.totals)
                TemplateKind.SCORE -> assertEquals(listOf(4,0),m.totals)
                TemplateKind.CARDS -> assertEquals(4,m.cardIds.toSet().size)
                else -> assertEquals(listOf(12,-4),m.totals)
            }
            replay.undo(replay.revision)
            assertFalse(BuiltMatch.decode(replay.json()).finished)
        }
    }

    @Test fun quotaKeepsRulesAndSessionsIntact() {
        val book=BuilderBook(store)
        val a=Blueprint(TemplateKind.WORD)
        repeat(3) { book.save(a) }
        assertThrows(IllegalArgumentException::class.java) { book.save(a) }
        val id=book.save(a,unlimited=true)
        val m=BuiltMatch(book.template(id),names)
        book.storeMatch(m)
        assertThrows(IllegalArgumentException::class.java) { book.save(a,id) }
        book.save(a.copy(rounds=9),id,true)
        assertEquals(2,book.template(id).version)
        book.erase(id)
        assertEquals(a,book.match(m.id).rule)
        assertEquals(3,book.ids.size)
    }

    @Test fun importIsAdditiveAndIdempotent() {
        val book=BuilderBook(store)
        val r=Blueprint(TemplateKind.SCORE)
        val id=book.save(r)
        val m=BuiltMatch(r,names)
        m.play(0,-99)
        book.storeMatch(m)
        val repo=GameRepository(store)
        val exported=repo.exportBackup()
        book.erase(id)
        store.write(mapOf("built_ids" to null,"built_"+m.id to null))
        repeat(2) { repo.importBackup(exported,false) }
        assertEquals(listOf(id),book.ids)
        assertEquals(listOf(m.id),book.matches)
        assertEquals(-99,book.match(m.id).totals.first())
        exported.remove("builder")
        repo.importBackup(exported,true)
        assertEquals(r,book.template(id))
    }

    @Test fun invalidInputDoesNotChangeState() {
        val r=Blueprint(TemplateKind.GRID)
        val text=r.json().toString()
        for(bad in listOf(text+"{}",text+"x",r.json().put("url","bad").toString(),
            r.json().put("players",8).toString(),r.json().put("gain",0).toString(),
            r.json().put("name","<html>").toString(),"[".repeat(60000))) {
            assertTrue(runCatching { Blueprint.parse(bad) }.isFailure)
        }
        val m=BuiltMatch(r,names)
        m.play(0,0)
        assertThrows(IllegalArgumentException::class.java) { m.play(1,0) }
        assertEquals(1,m.revision)
        assertTrue(runCatching { BuiltMatch.decode(m.json().apply { getJSONArray("log").put(-1) }) }.isFailure)
    }

    @Test fun equalTurnsAndOvertime() {
        val r=Blueprint(TemplateKind.SCORE,target=4,rounds=1,extraRound=true)
        val m=BuiltMatch(r,names)
        listOf(4,4,0,1).forEachIndexed { i,x -> assertFalse(m.finished); m.play(i,x) }
        assertTrue(m.finished)
        assertEquals(listOf(1),m.leaders)
        val tie=BuiltMatch(r,names)
        repeat(8) { tie.play(it,0) }
        assertTrue(tie.finished)
    }
}
