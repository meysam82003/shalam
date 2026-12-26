package com.meysam.divanemtiaz

import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import kotlin.math.*

/** A single sheet under the header, score rows, controls and footer. All units in dp. */
internal class LedgerStock(private val s:ScoreDesign,private val u:Float):SimpleDrawable() {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private val grain=FloatArray(1800).also { val seed=java.util.Random(37);for(i in it.indices)it[i]=seed.nextFloat() }
    private var ground:Shader?=null
    override fun onBoundsChange(bounds:Rect) {
        val w=bounds.width()/u
        val h=bounds.height()/u
        if(w<=0 || h<=0)return
        val v=if(s.light) .07f else .12f
        ground=LinearGradient(0f,0f,w,h,intArrayOf(s.mix(s.accent,v),s.ground,s.mix(s.accent,v*.6f)),null,Shader.TileMode.CLAMP)
    }
    override fun draw(c:Canvas) {
        val w=bounds.width()/u
        val h=bounds.height()/u
        if(w<=0 || h<=0)return
        c.save();c.translate(bounds.left.toFloat(),bounds.top.toFloat());c.scale(u,u)
        c.clipRect(0f,0f,w,h)
        p.style=Paint.Style.FILL;p.color=s.ground;p.shader=ground
        c.drawRect(0f,0f,w,h,p);p.shader=null
        fun tint(a:Float,color:Int=s.accent) {p.color=Royal.alpha(color,a)}
        fun line(x:Float,y:Float,r:Float,b:Float){c.drawLine(x,y,r,b,p)}
        fun frame(d:Float,r:Float=0f){c.drawRoundRect(d,d,w-d,h-d,r,r,p)}
        fun polygon(x:Float,y:Float,r:Float,n:Int,offset:Float=0f){
            path.rewind()
            for(i in 0 until n){
                val angle=2*PI*i/n+offset
                val dx=x+cos(angle).toFloat()*r;val dy=y+sin(angle).toFloat()*r
                if(i==0)path.moveTo(dx,dy) else path.lineTo(dx,dy)
            }
            path.close();c.drawPath(path,p)
        }
        fun mesh(step:Float,both:Boolean) {
            var a=step
            while(a<h){line(0f,a,w,a);a+=step}
            a=step
            if(both)while(a<w){line(a,0f,a,h);a+=step}
        }
        fun flecks(a:Float,r:Float){
            tint(a);p.strokeWidth=r
            for(i in grain.indices step 2)c.drawPoint(grain[i]*w,grain[i+1]*h,p)
        }
        p.strokeWidth=.8f;p.style=Paint.Style.STROKE;tint(.12f)
        when(s) {
            ScoreDesign.PAPER -> {
                mesh(30f,false);tint(.38f,s.red)
                line(w-11,0f,w-11,h);line(w-8,0f,w-8,h)
                for(i in 0..(h/36).toInt()){
                    val y=i*36f+20
                    p.style=Paint.Style.FILL;tint(.32f,s.text);c.drawCircle(6f,y,2.4f,p)
                    tint(.7f,s.text);p.strokeWidth=1.5f;line(0f,y,6f,y)
                }
            }
            ScoreDesign.CHALK -> {
                tint(.9f,0xffac7d49.toInt());p.strokeWidth=7f;frame(3f)
                tint(.7f);p.strokeWidth=.9f;frame(9f,3f);flecks(.22f,1.1f)
            }
            ScoreDesign.SEAL -> {
                tint(.65f);frame(5f,10f);frame(9f,8f);tint(.10f)
                repeat(9){polygon(w/2,h/2,w*.43f,4,it*.175f)}
            }
            ScoreDesign.GRID -> {mesh(16f,true);tint(.19f);mesh(80f,true)}
            ScoreDesign.TICKET -> {
                tint(.58f);p.strokeWidth=1.3f
                for(i in 0..(h/9).toInt())for(x in listOf(9f,w-9))line(x,i*9f,x,i*9f+4)
                p.style=Paint.Style.FILL
                for(i in 0..(h/50).toInt())for(x in listOf(0f,w))c.drawCircle(x,i*50f,5f,p)
            }
            ScoreDesign.STARS -> {
                flecks(.32f,1.1f)
                repeat(19){
                    val x=grain[it]*w;val y=grain[it+21]*h
                    tint(.35f);line(x-3,y,x+3,y);line(x,y-4,x,y+4)
                    tint(.1f);line(x,y,grain[it+1]*w,grain[it+22]*h)
                }
            }
            ScoreDesign.NEWS -> {
                tint(.6f);frame(7f);p.strokeWidth=2f
                line(7f,11f,w-7,11f);line(7f,h-11,w-7,h-11)
                tint(.06f);p.strokeWidth=.5f;mesh(6f,false)
            }
            ScoreDesign.BLOOM -> {
                p.style=Paint.Style.FILL
                for(i in 0..(h/94).toInt())for(x in listOf(4f,w-4)){
                    tint(.14f);c.save();c.translate(x,i*94f+25)
                    repeat(5){c.rotate(72f);c.drawOval(-7f,1f,7f,23f,p)}
                    c.restore()
                }
                flecks(.14f,.8f)
            }
            ScoreDesign.PLAN -> {
                tint(.09f);mesh(12f,true);tint(.21f);mesh(60f,true)
                for(i in 0..(h/5).toInt())line(0f,i*5f,if(i%5==0)12f else 6f,i*5f)
                c.drawCircle(w*.5f,h*.5f,w*.34f,p)
            }
            ScoreDesign.WOOD -> {
                for(i in 0..(h/7).toInt()){
                    val y=i*7f
                    tint(.06f+.13f*grain[i%grain.size]);path.rewind();path.moveTo(0f,y)
                    path.cubicTo(w*.44f,y+14*grain[(i+3)%grain.size],w*.68f,y-9,w,y+4)
                    c.drawPath(path,p)
                }
                tint(.4f);mesh(98f,false)
            }
            ScoreDesign.PALACE,ScoreDesign.TILE -> {
                val r=if(s==ScoreDesign.PALACE)42f else 25f
                for(i in 0..(h/r).toInt()+1)for(j in 0..(w/r).toInt()+1){
                    val x=j*r;val y=i*r
                    if(s==ScoreDesign.TILE) {polygon(x,y,r*.54f,4);polygon(x,y,r*.54f,4,.7854f)}
                    else {c.drawCircle(x,y,r*.6f,p);polygon(x,y,r*.36f,6)}
                }
                tint(.55f);frame(6f,8f)
            }
            ScoreDesign.DOTS -> {
                p.strokeWidth=1.6f;tint(.22f)
                for(i in 0..(h/15).toInt())for(j in 0..(w/15).toInt())c.drawPoint(6+j*15f,6+i*15f,p)
            }
            ScoreDesign.TARTAN -> {
                tint(.08f);p.strokeWidth=13f;mesh(56f,true);tint(.15f);p.strokeWidth=1f;mesh(28f,true)
            }
            ScoreDesign.OCEAN -> {
                for(i in 0..(h/26).toInt()){
                    path.rewind();val y=i*26f;path.moveTo(0f,y)
                    repeat((w/66).toInt()+1){path.rCubicTo(16f,-14f,50f,14f,66f,0f)}
                    c.drawPath(path,p)
                }
            }
            ScoreDesign.NEON -> {
                for(i in 5 downTo 1){
                    p.strokeWidth=i*2f;tint(.055f,0xfffa59fc.toInt());frame(7f,16f)
                }
                p.strokeWidth=1.25f;tint(.88f);frame(7f,16f);tint(.1f)
                for(i in -12..12)line(w*.5f,h*.6f,w*.5f+i*60,h)
            }
            ScoreDesign.HONEY -> {
                for(i in 0..(w/33).toInt()+1)for(j in 0..(h/38).toInt()+1)polygon(i*33f,j*38.1f+(i%2)*19.05f,22f,6)
            }
            ScoreDesign.INK -> {
                flecks(.23f,1f);tint(.27f);frame(10f)
                for(i in 0..6){p.strokeWidth=2f;tint(.22f-i*.026f);frame(1f+i*2f)}
            }
            ScoreDesign.COURT -> {
                p.strokeWidth=2f;tint(.21f);frame(10f);line(10f,h/2,w-10,h/2)
                c.drawCircle(w/2,h/2,w*.24f,p)
                for(y in listOf(10f,h-10)) {
                    val z=if(y<h/2)y+78 else y-78
                    c.drawRect(w*.23f,min(y,z),w*.77f,max(y,z),p)
                }
            }
            ScoreDesign.POST -> {
                p.strokeWidth=6f
                for(i in 0..(h/20).toInt()){
                    tint(.65f,if(i%2==0)s.red else s.accent)
                    for(x in listOf(0f,w-6))line(x,i*20f+6,x+6,i*20f-4)
                }
                tint(.13f);p.strokeWidth=1.2f;mesh(42f,false)
            }
            ScoreDesign.LEATHER -> {
                tint(.68f);p.pathEffect=DashPathEffect(floatArrayOf(5f,4f),0f);p.strokeWidth=1.4f
                frame(7f,13f);p.pathEffect=null;flecks(.16f,1.25f)
            }
            ScoreDesign.MOUNTAIN -> {
                repeat(4){j->
                    path.rewind();path.moveTo(0f,h)
                    repeat(14){i->path.lineTo(i*w/12,h*(.65f+.08f*j-.2f*grain[i+19*j]))}
                    path.lineTo(w,h);path.close();tint(.06f);p.style=Paint.Style.FILL;c.drawPath(path,p)
                }
                flecks(.21f,1f)
            }
            ScoreDesign.TAPE -> {
                mesh(27f,false);p.strokeWidth=8f
                for(i in 0..(h/60).toInt()){
                    tint(.24f,if(i%2==0)s.red else s.accent)
                    line(0f,i*60f+22,13f,i*60f+14);line(w-13,i*60f+46,w,i*60f+38)
                }
            }
            ScoreDesign.CLASSIC -> Unit
        }
        c.restore()
    }
}

internal fun ScoreDesign.mix(other:Int,weight:Float):Int {
    fun channel(offset:Int):Int = (((ground shr offset) and 255)*(1-weight)+((other shr offset) and 255)*weight).toInt()
    return Color.rgb(channel(16),channel(8),channel(0))
}

internal fun ScoreDesign.face(u:Float,fill:Int,edge:Int,radius:Float=11f)=GradientDrawable().apply {
    setColor(fill);setStroke(max(1,u.roundToInt()),edge)
    cornerRadius=u*when(this@face) {ScoreDesign.NEWS,ScoreDesign.PLAN->2f;ScoreDesign.TICKET->5f;else->radius}
}

internal val partyGames=linkedMapOf("panto" to "پانتومیم","spy" to "جاسوس","mafia" to "راوی مافیا")
internal val partyDesigns=listOf(ScoreDesign.PAPER,ScoreDesign.CHALK,ScoreDesign.SEAL,ScoreDesign.BLOOM,
    ScoreDesign.PLAN,ScoreDesign.POST,ScoreDesign.PALACE,ScoreDesign.LEATHER,ScoreDesign.STARS,ScoreDesign.NEON)
internal fun MainActivity.skin(key:String):ScoreDesign {
    GameType.values().firstOrNull { it.key==key }?.let { return design(it) }
    val chosen=scorePrefs.getString(key,null)
    return partyDesigns.firstOrNull { it.key==chosen } ?: when(key) {
        "mafia"->ScoreDesign.LEATHER
        "spy"->ScoreDesign.PLAN
        else->ScoreDesign.PAPER
    }
}

/** Scope colours to this screen. Never change global theme tokens or role-card artwork. */
internal fun ScoreDesign.dress(root:View,u:Float,stock:Boolean=true) {
    if(this==ScoreDesign.CLASSIC)return
    if(stock)root.background=LedgerStock(this,u)
    fun visit(v:View,foreground:Int?=null) {
        if(v is ScorePaper || v.tag=="design-preview" || v.tag=="skin-grid")return
        var fg=foreground
        when(val bg=v.background) {
            is ButtonDrawable -> {
                val filled=bg.kind in listOf(ButtonKind.PRIMARY,ButtonKind.SUCCESS,ButtonKind.DANGER,ButtonKind.CHIP_GOLD,ButtonKind.CHIP_SELECTED)
                val color=when(bg.kind){ButtonKind.DANGER->red;ButtonKind.SUCCESS->green;else->accent}
                val fill=if(filled)color else mix(color,.07f)
                fg=if(filled)ground else color
                v.background=StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed),face(u,mix(color,.57f),color))
                    addState(intArrayOf(),face(u,fill,if(filled)color else mix(color,.42f)))
                }
            }
            is PanelDrawable -> {
                val selected=bg.style==PanelStyle.SELECTED
                val color=when(bg.style){PanelStyle.DANGER->red;PanelStyle.SUCCESS->green;else->accent}
                v.background=face(u,Royal.alpha(mix(color,if(selected).21f else .04f),.88f),
                    Royal.alpha(color,if(selected).96f else .23f))
            }
        }
        if(v is TextView){
            val color=fg ?: when(v.currentTextColor) {
                Royal.crimson, Royal.crimsonLight -> red
                Royal.gold, Royal.goldLight -> accent
                Royal.turquoise, Royal.turquoiseLight -> green
                Royal.muted,Royal.dim -> mix(text,.75f)
                else -> text
            }
            if(v is EditText){
                v.background=face(u,mix(accent,.06f),mix(accent,.45f))
                v.setHintTextColor(mix(text,.6f))
            } else if(v.background is GradientDrawable && fg==null) {
                v.background=face(u,mix(color,.09f),mix(color,.3f))
            }
            v.setTextColor(color)
        }
        if(v is RingTimerView) v.ledgerStyle=this
        if(v is IconView) {v.color=fg ?: accent;v.invalidate()}
        if(v is ViewGroup)for(i in 0 until v.childCount)visit(v.getChildAt(i),fg)
    }
    visit(root)
}
