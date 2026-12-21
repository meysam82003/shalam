package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DoloBookTest {
    private class Memory:KeyValueStore{
        private val data=mutableMapOf<String,String>();override fun get(key:String)=data[key]
        override fun write(changes:Map<String,String?>){changes.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v}}
    }
    private fun create(mode:String="local",n:Int=3,seed:Int=42)=DoloMatch(DoloRoster(List(n){"p$it"},List(n){10001+it},List(n){it!=0&&mode!="network"},
        DoloRules(0,0,0,handsPerRound=1),mode,finalTwoMinimum=0),firstDeck=DoloDeck.cards(n).shuffled(Random(seed)))
    private fun play(m:DoloMatch,bids:Map<Int,Int>){m.chooseTrump(m.holder,m.rev,3);m.active.forEach{m.declare(it,m.rev,bids[it]?:0)}
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);m.play(v.seat,v.rev,v.legal.first())}}
    private fun finish(m:DoloMatch,book:DoloBook){
        while(!m.complete){val probe=DoloMatch.decode(m.encode());play(probe,emptyMap());val victim=m.active.first{probe.view(-1).wins[it]<m.handSize}
            play(m,mapOf(victim to m.handSize));book.save(m);m.eliminate(m.rev,listOf(victim));book.save(m)}
    }
    private fun fails(block:()->Unit){try{block();fail("invalid archive or checkpoint accepted")}catch(_:IllegalArgumentException){}}
    @Test fun publicResultAndPrivateCheckpointMergeExactlyOnce(){
        val a=Memory();val b=Memory();val first=DoloBook(a);val other=DoloBook(b);val m=create()
        first.save(m);b.write(other.merge(first.backup()));assertEquals(m.view(0),other.read(m.id)!!.view(0))
        finish(m,first);assertNull(first.read(m.id));val result=first.result(m.id)!!;assertEquals(result,DoloResult.read(result.encode()))
        val j=JSONObject(result.encode());assertFalse(j.has("orders"));assertFalse(j.has("journal"));assertFalse(j.has("hand"))
        b.write(other.merge(first.backup()));b.write(other.merge(first.backup()));assertEquals(listOf(m.id),other.ids());assertEquals(result,other.result(m.id));assertNull(other.read(m.id))
        first.save(m);assertEquals(1,first.ids().size)
    }
    @Test fun practiceAndNetworkCheckpointNeverEnterBackupAndStaleCannotOverwrite(){
        val mem=Memory();val book=DoloBook(mem);val m=create();book.save(m)
        val stale=DoloMatch.decode(m.encode());m.chooseTrump(m.holder,m.rev,0);book.save(m);fails{book.save(stale)}
        val practice=create("practice");book.save(practice);val network=create("network");book.save(network);assertEquals(1,book.backup().length())
    }
    @Test fun conflictAndTamperedScoreAreRejectedWithoutDiscardingLocalProgress(){
        val a=Memory();val b=Memory();val book=DoloBook(a);val other=DoloBook(b);val m=create();val fork=DoloMatch.decode(m.encode())
        fork.chooseTrump(fork.holder,fork.rev,2);other.save(fork);finish(m,book)
        fails{other.merge(book.backup())};assertEquals(fork.view(0),other.read(fork.id)!!.view(0))
        val r=book.result(m.id)!!;val j=JSONObject(r.encode());j.getJSONArray("rounds").getJSONObject(0).getJSONArray("s").put(0,9999)
        fails{DoloResult.read(j.toString())}
    }
    @Test fun fiveBotPoliciesUseOwnLegalProjectionOnly(){
        for(n in listOf(3,5,12))for(skill in Skill.values()){
            val m=create(n=n);val hv=m.view(m.holder);m.chooseTrump(hv.seat,hv.rev,DoloBot.trump(hv,skill))
            for(seat in m.active){val v=m.view(seat);m.declare(seat,v.rev,DoloBot.bid(v,skill))}
            while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn);val move=DoloBot.play(v,skill,budgetMs=30);assertTrue(move in v.legal);m.play(v.seat,v.rev,move)}
            assertTrue(m.conservesCards());assertEquals(1,m.rounds.size)
        }
    }
    @Test fun sampledAssignmentsRespectPublicCountsAndVoidSuits(){
        val m=create(n=5);m.chooseTrump(m.holder,m.rev,1);m.active.forEach{m.declare(it,m.rev,0)}
        var sampled=0;var voidSeen=false
        while(m.phase==DoloPhase.PLAY){val v=m.view(m.turn)
            val known=(v.played.map{it.cards}+listOf(v.trick)).flatten().map{it.card}.toSet()+v.removed
            val sample=DoloBot.sample(v,Random(v.rev))
            if(sample!=null){sampled++;assertEquals(v.counts,sample.map{it.size});assertEquals(v.hand,sample[v.seat]);assertEquals(sample.flatten().size,sample.flatten().toSet().size)
                assertTrue(sample.flatten().none{it in known})
                for(trick in v.played.map{it.cards}+listOf(v.trick))if(trick.isNotEmpty())for(p in trick.drop(1))if(p.card/13!=trick.first().card/13){voidSeen=true;assertTrue(sample[p.seat].none{it/13==trick.first().card/13})}}
            assertTrue(DoloBot.play(v,Skill.SULTAN,stop={true}) in v.legal)
            m.play(v.seat,v.rev,v.legal.first())
        }
        assertTrue(sampled>10);assertTrue(voidSeen)
    }
    @Test fun realRepositoryBackupRoundTripPreservesManualHistoryAndDolo(){
        val a=Memory();val b=Memory();val repoA=GameRepository(a);val repoB=GameRepository(b)
        val manual=GameSession(123L,GameType.DOLO,listOf(Side("M1",1),Side("M2",2),Side("M3",3)),rules=GameRules())
        repoA.save(manual);val book=DoloBook(a);val match=create();book.save(match)
        repoB.importBackup(repoA.exportBackup(),false)
        assertNotNull(repoB.session(123L));assertEquals(match.view(0),DoloBook(b).read(match.id)!!.view(0))
        finish(match,book);repoB.importBackup(repoA.exportBackup(),false);repoB.importBackup(repoA.exportBackup(),false)
        assertEquals(1,repoB.sessions().size);assertEquals(1,DoloBook(b).ids().size);assertEquals(book.result(match.id),DoloBook(b).result(match.id))
    }

}
