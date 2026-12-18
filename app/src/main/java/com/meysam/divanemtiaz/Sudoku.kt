package com.meysam.divanemtiaz

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

internal enum class PuzzleTier(val title:String,val box:Int) {
    MINI("چهار در چهار",2), EASY("آسان",3), STANDARD("میانه",3), HARD("چالش",3)
}

/** The bank is generated offline from scratch. Preserve indices for old saves and shared boards. */
internal object SudokuBank {
    val seeds=listOf(
        listOf(
            "2001010300100230",
            "0420020323000030",
            "2300000004001243",
            "4100000412003020",
            "0200301000400123",
            "0300013400203200"
        ),
        listOf(
            "000000004005002900970460321500901076067054009001687040006043090180076030423019065",
            "100900560460002807798645001920800003607500100350201080070420010240009005009056042",
            "008005234600342800342908567000109000029000040086453010031897056060000009897000020",
            "879321500040000203203050079708009000090000060435870090650000324304765080900032650",
            "890000007567091000204000801000305670005608910608012045080103050056000020123406789",
            "032400000000000564000780230900005000087012053350670009006800342243567908810230075"
        ),
        listOf(
            "006000018100006042020819070800300129000000000034020000000098004900400201000130897",
            "060032007798005200100700564240000670070203900810000000900000053000001000087004009",
            "000010000065203900000006024010000035800304090003900700000130000001008046900005203",
            "040506000500800040019240070350007900001000080007900050132005000460700032000130400",
            "090700050768000000400009700901005340004008075600042000070064230040031800000800500",
            "000900607100600320050020080000006210302800000040203070000000008000035100001760035"
        ),
        listOf(
            "000687120001050000687021003500010000000076908010003005000102000000465007065090001",
            "091500000500230800034001000000000790000000032100089000040000000000005921902600000",
            "190000070000090500030807200040008300070310054003000900000109000320700100081423000",
            "219000060043708001000000000098000700402050000700900023004000002980010005300006070",
            "020009500650020019000700000010070005500300098009005102400290600708034000002000000",
            "006000010203560070800001000000000050020670981007010300000000400030780100092000768"
        ),
    )
    fun layout(tier:PuzzleTier,seed:Int):List<Int> {
        val b=tier.box
        val n=b*b
        val random=Random(seed)
        val patterns=seeds[tier.ordinal]
        val src=patterns[(seed and Int.MAX_VALUE)%patterns.size]
        val digits=(1..n).shuffled(random)
        fun order()=(0 until b).shuffled(random).flatMap { band -> (0 until b).shuffled(random).map { band*b+it } }
        val rows=order()
        val cols=order()
        val transpose=random.nextBoolean()
        return List(n*n) { i ->
            val y=rows[i/n]
            val x=cols[i%n]
            val digit=src[if(transpose) x*n+y else y*n+x]-'0'
            if(digit==0) 0 else digits[digit-1]
        }
    }
}

internal class SudokuGrid(val tier:PuzzleTier,val seed:Int) {
    val box=tier.box
    val n=box*box
    val clues=SudokuBank.layout(tier,seed)
    fun region(i:Int)=(i/n/box)*box+i%n/box
    fun near(i:Int,j:Int)=i/n==j/n || i%n==j%n || region(i)==region(j)
    val units=List(3*n) { u -> clues.indices.filter { i ->
        when(u/n) { 0 -> i/n==u; 1 -> i%n==u%n; else -> region(i)==u%n }
    } }
    val peers=clues.indices.map { i -> clues.indices.filter { j -> i!=j && near(i,j) } }
    fun mask(a:List<Int>,i:Int):Int {
        var bits=(1 shl (n+1))-2
        for(j in peers[i]) bits=bits and (1 shl a[j]).inv()
        return bits
    }
    fun valid(a:List<Int>)=a.size==n*n && a.indices.all { i ->
        a[i] in 1..n && (clues[i]==0 || a[i]==clues[i]) && peers[i].none { a[it]==a[i] }
    }
    /** Exact search with a two-solution cutoff, only on the built-in clue sets. */
    fun solutions():List<List<Int>> {
        val a=clues.toMutableList()
        val found=mutableListOf<List<Int>>()
        fun search() {
            var next=-1
            var best=n+1
            var bits=0
            for(i in a.indices) if(a[i]==0) {
                val m=mask(a,i)
                val size=m.countOneBits()
                if(size==0) return
                if(size<best) { next=i;best=size;bits=m }
            }
            if(next<0) { if(valid(a)) found.add(a.toList());return }
            for(v in 1..n) if(bits and (1 shl v)!=0) {
                a[next]=v
                search()
                a[next]=0
                if(found.size>1) return
            }
        }
        search()
        return found
    }
    val answer by lazy { solutions().single() }
    // A naked single has one candidate. A hidden single has one possible position in a unit.
    fun deduction(a:List<Int>):Triple<Int,Int,Int>? {
        val allowed=a.indices.map { if(a[it]==0) mask(a,it) else 0 }
        for(i in allowed.indices) if(allowed[i].countOneBits()==1)
            return Triple(i,allowed[i].countTrailingZeroBits(),0)
        for(unit in units) for(v in 1..n) {
            val pos=unit.singleOrNull { allowed[it] and (1 shl v)!=0 }
            if(pos!=null) return Triple(pos,v,1)
        }
        return null
    }
}

internal class SudokuRun(val grid:SudokuGrid,val id:String=java.util.UUID.randomUUID().toString()) {
    private val values=grid.clues.toMutableList()
    private val notes=MutableList(values.size) { 0 }
    private val undo=mutableListOf<Pair<List<Int>,List<Int>>>()
    var hints=0
        private set
    var checks=0
        private set
    var elapsed=0L
        private set
    var selected=values.indexOf(0)
        private set
    val done get()=grid.valid(values)
    val empty get()=values.count { it==0 }
    val canUndo get()=undo.isNotEmpty() && !done
    init { require(id.length==36 && id.all { it in "0123456789abcdef-" }) }
    fun value(i:Int)=values[i]
    fun marks(i:Int)=(1..grid.n).filter { notes[i] and (1 shl it)!=0 }
    fun conflict(i:Int)=values[i]!=0 && grid.peers[i].any { values[it]==values[i] }
    fun select(i:Int) { require(i in values.indices);selected=i }
    fun tick(ms:Long) { require(ms>=0);elapsed+=ms }
    fun check():List<Int> {
        require(!done)
        checks++
        return values.indices.filter { values[it]!=0 && values[it]!=grid.answer[it] }
    }
    fun hint():String {
        val errors=checkWithoutCounting()
        require(!done)
        if(errors!=null) { checks++; select(errors);return "ابتدا عدد این خانه را بازبینی کنید" }
        val step=grid.deduction(values)
        val i=step?.first?:values.indexOf(0)
        select(i)
        hints++
        put(grid.answer[i],false)
        return when(step?.third) {
            0 -> "تنها عدد ممکن برای این خانه"
            1 -> "تنها جای این عدد در ردیف، ستون یا بخش"
            else -> "یک خانه از راه‌حل یکتا روشن شد"
        }
    }
    private fun checkWithoutCounting()=values.indices.firstOrNull { values[it]!=0 && values[it]!=grid.answer[it] }
    fun put(v:Int,pencil:Boolean) {
        val i=selected
        require(!done && grid.clues[i]==0 && v in 0..grid.n)
        if(pencil && v>0) require(values[i]==0 && grid.mask(values,i) and (1 shl v)!=0)
        if(!pencil && values[i]==v && notes[i]==0) return
        undo.add(values.toList() to notes.toList())
        if(undo.size>80) undo.removeAt(0)
        if(pencil && v>0) notes[i]=notes[i] xor (1 shl v)
        else {
            values[i]=v
            notes[i]=0
            if(v>0) for(j in grid.peers[i]) notes[j]=notes[j] and (1 shl v).inv()
        }
    }
    fun back() {
        require(canUndo)
        val (old,marks)=undo.removeAt(undo.lastIndex)
        for(i in values.indices) { values[i]=old[i];notes[i]=marks[i] }
    }
    fun encode()=JSONObject().put("v",1).put("id",id).put("tier",grid.tier.name).put("seed",grid.seed)
        .put("time",elapsed).put("hints",hints).put("checks",checks).put("selected",selected)
        .put("values",JSONArray(values)).put("notes",JSONArray(notes))
    companion object {
        fun read(o:JSONObject):SudokuRun {
            require(o.getInt("v")==1)
            val g=SudokuGrid(PuzzleTier.valueOf(o.getString("tier")),o.getInt("seed"))
            val m=SudokuRun(g,o.getString("id"))
            m.select(o.getInt("selected"))
            m.tick(o.getLong("time"))
            m.hints=o.getInt("hints")
            m.checks=o.getInt("checks")
            require(m.hints>=0 && m.checks>=0)
            val numbers=o.getJSONArray("values").points()
            val marks=o.getJSONArray("notes").points()
            require(numbers.size==g.clues.size && marks.size==numbers.size)
            for(i in numbers.indices) {
                require(numbers[i] in 0..g.n && (g.clues[i]==0 || numbers[i]==g.clues[i]))
                require(if(numbers[i]!=0) marks[i]==0 else marks[i] and g.mask(numbers,i)==marks[i])
                m.values[i]=numbers[i];m.notes[i]=marks[i]
            }
            return m
        }
    }
}

internal class SudokuBook(private val store:KeyValueStore) {
    val ids get()=JSONArray(store.get("sudoku_index")?:"[]").words()
    fun read(id:String)=SudokuRun.read(JSONObject(requireNotNull(store.get("sudoku_"+id))))
    fun time(id:String)=store.get("sudoku_at_"+id)?.toLongOrNull()?:0L
    fun save(m:SudokuRun) {
        store.write(mapOf("sudoku_"+m.id to m.encode().toString(),"sudoku_at_"+m.id to System.currentTimeMillis().toString(),
            "sudoku_index" to JSONArray((listOf(m.id)+ids).distinct()).toString()))
    }
    fun backup()=JSONArray(ids.map { read(it).encode().put("at",time(it)) })
    fun merge(data:JSONArray):Map<String,String?> {
        val known=ids.toMutableSet()
        val changes=mutableMapOf<String,String?>()
        repeat(data.length()) { i ->
            val o=data.getJSONObject(i)
            val m=SudokuRun.read(o)
            if(known.add(m.id)) {
                changes["sudoku_"+m.id]=m.encode().toString()
                changes["sudoku_at_"+m.id]=o.getLong("at").toString()
            }
        }
        changes["sudoku_index"]=JSONArray(known.toList()).toString()
        return changes
    }
}
