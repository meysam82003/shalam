package com.meysam.divanemtiaz

/** Teams are stored in the order of the draw. Standings are a projection, never an incrementing ledger. */
internal enum class CupFormat(val title:String) {
    LEAGUE("دوره‌ای"), KNOCKOUT("حذفی"), GROUPS("گروهی و حذفی")
}

internal data class CupScore(val first:Int,val second:Int) {
    init { require(first>=0 && second>=0 && first!=second) }
}
internal data class CupBoard(val key:String,val home:Int,val away:Int,val player:Int,val leg:Int,val decider:Boolean=false)
internal data class CupTie(val stage:String,val a:Int,val b:Int,val boards:List<CupBoard>,
    val winsA:Int,val winsB:Int,val finished:Boolean) {
    val winner get()=if(!finished || winsA==winsB) null else if(winsA>winsB) a else b
    val loser get()=winner?.let { if(it==a) b else a }
}
internal data class CupStanding(val index:Int,var played:Int=0,var points:Int=0,var won:Int=0,
    var drawn:Int=0,var forBoards:Int=0,var againstBoards:Int=0) {
    val diff get()=forBoards-againstBoards
}
internal data class CupState(val ties:List<CupTie>,val tables:List<List<CupStanding>>,
    val champion:Int?,val runnerUp:Int?,val bronze:Int?) {
    val boards get()=ties.flatMap { it.boards }
}
internal data class DivanCup(val count:Int,val members:Int,val format:CupFormat,val groups:Int=1,
    val advance:Int=1,val returning:Boolean=false,val third:Boolean=false,val winsFirst:Boolean=false) {
    init {
        require(count in 2..32 && members in 1..5)
        if(format==CupFormat.GROUPS) require(groups in listOf(2,4,8) && advance in 1..2 && count/groups>advance)
        else require(groups==1 && advance==1)
        require(!third || format!=CupFormat.LEAGUE && (if(format==CupFormat.GROUPS) groups*advance else count)>=4)
    }
    fun project(scores:Map<String,CupScore>):CupState {
        val ties=mutableListOf<CupTie>()
        val tables=mutableListOf<List<CupStanding>>()
        fun fixture(stage:String,id:String,a:Int,b:Int,eliminate:Boolean):CupTie {
            var wa=0
            var wb=0
            var finished=true
            val boards=mutableListOf<CupBoard>()
            fun board(i:Int,leg:Int,extra:Boolean=false) {
                val reverse=(i+leg)%2!=0
                val key="$id.$a.$b.$leg.$i"
                boards.add(CupBoard(key,if(reverse)b else a,if(reverse)a else b,i,leg,extra))
                val score=scores[key]
                if(score==null) finished=false
                else if((score.first>score.second)!=reverse) wa++ else wb++
            }
            repeat(if(returning) 2 else 1) { leg -> repeat(members) { board(it,leg) } }
            // One nominated captain per team (the first roster slot) plays a tied knockout.
            if(eliminate && finished && wa==wb) board(0,2,true)
            return CupTie(stage,a,b,boards,wa,wb,finished).also { ties.add(it) }
        }
        fun state(first:Int?=null,second:Int?=null,thirdPlace:Int?=null)=CupState(ties,tables,first,second,thirdPlace)
        val seeds=mutableListOf<Int>()
        if(format==CupFormat.KNOCKOUT) seeds.addAll(0 until count)
        else {
            for(g in 0 until groups) {
                val rows=(g until count step groups).map { CupStanding(it) }
                for(i in rows.indices) for(j in i+1 until rows.size) {
                    val a=rows[i]
                    val b=rows[j]
                    val match=fixture(if(groups==1) "لیگ" else "گروه "+(g+1),"g$g",a.index,b.index,false)
                    if(!match.finished) continue
                    fun credit(row:CupStanding,won:Int,lost:Int) {
                        row.played++
                        row.forBoards+=won
                        row.againstBoards+=lost
                        if(won>lost) { row.won++; row.points+=3 }
                        if(won==lost) { row.drawn++; row.points++ }
                    }
                    credit(a,match.winsA,match.winsB)
                    credit(b,match.winsB,match.winsA)
                }
                tables.add(rows.sortedWith(compareByDescending<CupStanding> { it.points }
                    .thenByDescending { if(winsFirst) it.won else it.diff }
                    .thenByDescending { if(winsFirst) it.diff else it.won }
                    .thenByDescending { it.forBoards }.thenBy { it.index }))
            }
            if(ties.any { !it.finished }) return state()
            if(format==CupFormat.LEAGUE) return state(tables[0][0].index,tables[0][1].index,tables[0].getOrNull(2)?.index)
            // Cross group winners with runners-up. Keep teams from the same group in opposite halves.
            if(advance==1) seeds.addAll(tables.map { it[0].index })
            else for(parity in 0..1) for(i in parity until groups step 2) {
                seeds.add(tables[i][0].index)
                seeds.add(tables[i xor 1][1].index)
            }
        }
        var field=seeds.toList()
        var size=2
        while(size<field.size) size*=2
        var bronze:CupTie?=null
        while(size>=2) {
            val byes=size-field.size
            val next=field.take(byes).toMutableList()
            val round=mutableListOf<CupTie>()
            val stage=when(size) { 2->"فینال"; 4->"نیمه‌نهایی"; 8->"یک‌چهارم نهایی"; else->"مرحلهٔ $size نفر" }
            for(i in byes until field.size step 2) round.add(fixture(stage,"k$size",field[i],field[i+1],true))
            if(round.any { !it.finished }) return state(null,null,bronze?.winner)
            if(size==4 && third) bronze=fixture("رده‌بندی","b",round[0].loser!!,round[1].loser!!,true)
            if(size==2) return state(round[0].winner,round[0].loser,bronze?.winner)
            next.addAll(round.map { it.winner!! })
            field=next
            size/=2
        }
        error("empty bracket")
    }
}

internal data class CupEntry(val name:String,val players:List<String>)
internal fun org.json.JSONArray.words()=List(length()) { getString(it) }
internal fun org.json.JSONArray.points()=List(length()) { getInt(it) }
