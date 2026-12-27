package com.meysam.divanemtiaz

import android.view.View
import android.widget.LinearLayout

internal data class ParticipantLine(val name:String,val avatars:List<Int>,val score:String="",val won:Boolean=false,val detail:String="")
internal fun Screen.participant(row:ParticipantLine):View=kit.horizontal().apply{
    row.avatars.take(2).forEach{addView(kit.avatar(it,29));addView(kit.hgap(5))}
    addView(kit.weight(kit.vertical().apply{
        addView(kit.text(kit.n(row.name)+if(row.won)"  ♛" else "",TextStyle.LABEL_BOLD,if(row.won)Royal.goldLight else Royal.ivory,maxLines=2))
        if(row.detail.isNotBlank())addView(kit.text(kit.n(row.detail),TextStyle.CAPTION,Royal.muted,maxLines=3))
    }))
    if(row.score.isNotEmpty()){
        addView(kit.hgap(5))
        addView(kit.text(kit.n(row.score),TextStyle.BODY_BOLD,if(row.score.startsWith("-"))Royal.crimsonLight else Royal.turquoiseLight))
    }
}
internal fun Screen.matchCard(key:String,title:String,time:Long,done:Boolean,lines:List<ParticipantLine>,
    footer:String="",remove:(()->Unit)?=null,open:()->Unit):View=kit.panel(PanelStyle.NORMAL,11).apply{
    layoutParams=kit.spaced(8)
    tag="record-$key"
    addView(kit.horizontal().apply{
        addView(GameLogoView(host,key),GameLogoSize.HISTORY.bounds(kit))
        addView(kit.hgap(9))
        addView(kit.weight(kit.vertical().apply{
            addView(kit.text(kit.n(title),TextStyle.BODY_BOLD,Royal.goldLight,maxLines=2))
            if(time>0)addView(kit.text(JalaliDate.format(time,settings.general.persianDigits),TextStyle.CAPTION,Royal.muted))
        }))
        addView(if(done)kit.badge("پایان‌یافته",Royal.gold) else kit.badge("در جریان",Royal.turquoise,true))
        if(remove!=null){
            addView(kit.hgap(5))
            addView(kit.iconButton(RoyalIcon.TRASH,"حذف بازی",ButtonKind.CHIP,40){
                kit.confirm("حذف از تاریخچه","گزارش این مسابقه حذف شود؟","حذف",true){remove();host.refresh()}
            })
        }
    })
    lines.take(4).forEach{addView(participant(it),kit.spaced(5))}
    if(lines.size>4)addView(hint("و ${lines.size-4} مورد دیگر"))
    if(footer.isNotBlank())addView(kit.text(kit.n(footer),TextStyle.CAPTION,Royal.muted,maxLines=3),kit.spaced(6))
    contentDescription="باز کردن بازی $title"
    isFocusable=true
    setOnClickListener{kit.tap(it);open()}
}
internal fun Screen.knownAvatar(name:String,team:Boolean=false):Int=
    host.repo.roster().singleOrNull{it.name==name && it.isTeam==team}?.avatar?:0
internal fun Screen.courtTeams(id:String,names:List<String>):List<String>{
    if(!id.startsWith("hk_"))return emptyList()
    val book=HokmLeagues(host.repo.store)
    val league=book.ids().firstOrNull{id.startsWith("hk_"+it+"_")}?:return emptyList()
    return runCatching{
        val teams=book.read(league).teams
        List(2){t->teams.single{it.players.toSet()==setOf(names[t],names[t+2])}.name}
    }.getOrDefault(emptyList())
}
internal fun Screen.courtLines(id:String,names:List<String>,avatars:List<Int>,totals:List<Int>,high:Boolean?,hidden:Boolean=false):List<ParticipantLine>{
    val labels=courtTeams(id,names)
    return List(2){i->
        val seats=listOf(i,i+2)
        val members=seats.joinToString(" و "){names[it]}
        ParticipantLine(labels.getOrElse(i){members},seats.map{avatars.getOrNull(it)?:knownAvatar(names[it])},
            if(hidden)"•••" else totals[i].toString(),high!=null && totals[i]!=totals[1-i] && (totals[i]>totals[1-i])==high,
            if(i in labels.indices && labels[i]!=members)members else "")
    }
}
internal fun Screen.reviewCard(r:CourtReview,title:String=r.game.title):View=
    matchCard(r.game.name.lowercase(),title,r.at,true,courtLines(r.id,r.names,r.avatars,r.total(r.scores.size),r.highWins),
        (if(r.id.startsWith("hk_"))"لیگ • " else "")+"${r.scores.size} دور"+if(r.game==TableGame.HOKM && !r.highWins)" • باخت با عبور از هدف" else "",
        if(r.id.startsWith("hk_"))null else ({LocalTables(host).removeSingle(r.id)}) ){
        host.push(host.archivedCourt(r))
    }
internal fun StudioState.displayLines():List<ParticipantLine>{
    val leader=resultLeader()
    val times=log.filter{it.event.kind==Move.DRAW}.groupingBy{it.event.player}.eachCount()
    val ids=people.indices.filter{people[it].group || people[it].team<0 || d.mode!=Subject.TEAM}.sortedByDescending{people[it].group}
    return ids.map{i->
        val p=people[i]
        val detail=if(p.group)people.filter{it.team==i}.joinToString(" و "){it.name} else people.getOrNull(p.team)?.name.orEmpty()
        val status=when{i in losses->losses.getValue(i).rule;p.reserve->"ذخیره";else->""}
        ParticipantLine(p.name,listOf(p.avatar),when{
            !d.scored->"${times[i]?:0} نوبت"
            d.metrics[0].hidden && !finished->"•••"
            else->value(i,0,Window.TOTAL).printed()
        },leader==i,listOf(detail,status).filter{it.isNotBlank()}.joinToString(" • "))
    }
}
internal fun HezarRoster.historyLines(scores:List<Int>,winners:List<Int>):List<ParticipantLine>{
    if(!rules.team)return names.indices.map{ParticipantLine(names[it],listOf(avatars[it]),scores[it].toString(),it in winners)}
    return List(2){i->
        val members=names.indices.filter{teams[it]==i}
        ParticipantLine("تیم "+(i+1),members.map{avatars[it]},members.sumOf{scores[it]}.toString(),i in winners,members.joinToString(" و "){names[it]})
    }
}
