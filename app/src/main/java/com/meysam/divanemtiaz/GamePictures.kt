package com.meysam.divanemtiaz

/** Per-match overrides are keyed by physical member index, never by display name. */
internal fun Screen.seatPicture(s:GameSession,seat:Int):Int {
    val team=s.sides[seat/2]
    return team.memberPictures[seat%2] ?: team.members.getOrNull(seat%2)?.let { name ->
        host.repo.roster().singleOrNull { !it.isTeam && it.name==name }?.avatar
    } ?: team.avatar
}

internal fun Screen.pickGamePicture(s:GameSession,index:Int,member:Int?=null) {
    val current=if(member==null)host.repo.currentAvatar(s.sides[index],s.game.isTeamGame)
        else seatPicture(s,index*2+member)
    avatarPicker(current) { picture ->
        if(host.current!==this)return@avatarPicker
        val side=s.sides[index]
        s.sides[index]=if(member==null)side.copy(localAvatar=picture)
            else side.copy(memberPictures=side.memberPictures+(member to picture))
        host.repo.save(s)
        host.refresh()
    }
}

private fun Screen.pictureList(items:List<Pair<String,Int>>,change:(Int)->Unit) {
    val list=kit.vertical()
    items.forEachIndexed { index,(name,id) ->
        list.addView(kit.horizontal().apply {
            addView(kit.avatar(id,44))
            addView(kit.hgap(8))
            addView(kit.weight(kit.text(name,TextStyle.BODY_BOLD)))
            addView(kit.button("تغییر",ButtonKind.SECONDARY,height=44) {
                kit.dismissDialogs()
                change(index)
            })
        },kit.spaced(8))
    }
    kit.dialog("عکس‌های بازی","تغییرات فقط برای همین بازی ذخیره می‌شوند.",list,listOf(DialogAction("بستن"))).show()
}

internal fun Screen.gamePictures(s:GameSession) {
    val team=s.game.isTeamGame
    val items=mutableListOf<Pair<String,Int>>()
    s.sides.forEachIndexed { index,side ->
        items+=side.name to host.repo.currentAvatar(side,team)
        if(team)for(seat in index*2..index*2+1)
            items+=menfiSeatName(s.sides,seat) to seatPicture(s,seat)
    }
    pictureList(items) { if(team)pickGamePicture(s,it/3,(it%3-1).takeIf { n->n>=0 }) else pickGamePicture(s,it) }
}

internal fun Screen.pickTablePicture(m:TableMatch,i:Int) {
    avatarPicker(m.avatars[i]) { picture ->
        if(host.current===this && !m.network && !m.complete) {
            m.changePortrait(i,picture)
            LocalTables(host).save(m,confirmEnd=false)
            host.refresh()
        }
    }
}

internal fun Screen.tablePictures(m:TableMatch) =
    pictureList(m.names.zip(m.avatars)) { pickTablePicture(m,it) }
