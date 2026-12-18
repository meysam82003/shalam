package com.meysam.divanemtiaz

/** Only fixed teaching problems use scripted rolls. No match or random source is shared. */
internal class NardLesson(val roll:Int,val target:Int,val clue:String,val reason:String) {
    companion object {
        val openings=listOf(
            NardLesson(61,7,"با ۶ و ۱ خانهٔ هفت را ببندید.","کنار خانهٔ شش سد می‌سازید. حریف برای فرار راه کمتری دارد."),
            NardLesson(31,5,"با ۳ و ۱ خانهٔ پنج را ببندید.","با بستن پنج، یکی از راه‌های ورود حریف از بار بسته می‌شود."),
            NardLesson(42,4,"با ۴ و ۲ خانهٔ چهار را ببندید.","دو مهرهٔ تک در زمین خودی به جا نمی‌گذارید.")
        )
    }
    val g=NardGame(NardRules(practice=true)).apply { applyHostEvent(0,roll) }
    val solved get()=g.board.stack(target)>=2
    val choices get()=if(solved) emptyList() else g.moves
    fun tryMove(move:NardMove):Boolean {
        if(move !in choices || move.to!=target) return false
        g.play(g.revision,move)
        return true
    }
    fun reset()=NardLesson(roll,target,clue,reason)
}

internal object NardCoach {
    fun explain(p:NardPosition,s:Int,m:NardMove):String {
        val result=p.after(s,m)
        val facts=mutableListOf<String>()
        if(m.from==25) facts.add("تا وقتی روی بار مهره دارید باید ابتدا وارد شوید.")
        if(m.to==0) facts.add("یک مهره از بازی خارج می‌شود.")
        else when(p.stack(m.to)*s) {
            -1 -> facts.add("تک‌مهرهٔ حریف به بار می‌رود.")
            1 -> facts.add("با مهرهٔ دوم، مقصد را می‌بندید.")
            0 -> facts.add("در مقصد یک مهرهٔ تک می‌ماند.")
        }
        if(m.from!=25 && result.stack(m.from)*s==1) facts.add("در مبدأ هم یک مهرهٔ تک می‌ماند.")
        if(m.from!=25 && NardPosition.distance(s,m.from)>18) facts.add("از خانه‌های داخلی حریف دور می‌شوید.")
        facts.add("پیپ شما از ${p.pip(s)} به ${result.pip(s)} می‌رسد.")
        return facts.joinToString(" ")
    }
}
