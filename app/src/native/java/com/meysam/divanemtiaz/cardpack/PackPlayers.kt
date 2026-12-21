package com.meysam.divanemtiaz.cardpack

import android.view.View
import com.meysam.divanemtiaz.*
import org.json.JSONArray

/** A display snapshot keyed by the offline table ID. No names enter rule or wire payloads. */
internal class PackRoster(private val screen:PlayScreen) {
    private val names=MutableList(6){"نفر "+screen.kit.n(it+1)}
    private val avatars=MutableList(6){10001+it}
    fun picker(bots:List<Boolean>):View=with(screen) {
        kit.vertical().apply {
            addView(kit.section("بازیکنان روی یک گوشی"))
            bots.forEachIndexed { i,bot->
                if(!bot)addView(kit.horizontal().apply {
                    addView(kit.avatar(avatars[i],36))
                    addView(kit.weight(kit.text(kit.n(i+1)+" • "+names[i],TextStyle.LABEL_BOLD)))
                    addView(pickSeat(i,bots.size,names,avatars))
                },kit.spaced(2))
            }
            addView(kit.button("سرعت ربات و حرکت ورق",ButtonKind.GHOST){TableLook(screen).options()})
        }
    }
    fun remember(id:String,bots:List<Boolean>) {
        val rows=JSONArray()
        bots.forEachIndexed { i,bot->
            rows.put(JSONArray().put(if(bot)"ربات "+screen.kit.n(i+1) else names[i])
                .put(if(bot)10001+i else avatars[i]).put(bot))
        }
        screen.host.getSharedPreferences("card_seats",0).edit().putString(id,rows.toString()).apply()
    }
}

internal class PackPeople(private val screen:PlayScreen,id:String?) {
    private val rows=id?.let { screen.host.getSharedPreferences("card_seats",0).getString(it,null) }
        ?.let { runCatching { JSONArray(it) }.getOrNull() }
    fun name(i:Int)=rows?.optJSONArray(i)?.optString(0)?:"نفر "+screen.kit.n(i+1)
    fun avatar(i:Int)=rows?.optJSONArray(i)?.optInt(1,10001+i)?:10001+i
    fun sheet(n:Int,columns:List<String>,values:(Int)->List<String>)=
        screen.scoreSheet(List(n,::name),List(n,::avatar),List(n){false},columns,values=values)
    fun seats(n:Int,viewer:Int,active:Int?,detail:(Int)->String)=List(n) { offset->
        val i=(viewer+offset)%n
        PackSeat(name(i),screen.kit.n(detail(i)),active==i,avatar(i))
    }
}

internal interface LocalSeats { val people:PackPeople }
internal fun PlayScreen.tablePlayers()=(this as? LocalSeats)?.people?:PackPeople(this,null)
internal fun PlayScreen.packDelay()=host.getSharedPreferences("divan_court",0).getInt("speed",1600).coerceIn(120,1600).toLong()
