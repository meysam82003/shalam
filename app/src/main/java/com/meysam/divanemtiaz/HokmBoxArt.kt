package com.meysam.divanemtiaz

import android.graphics.*
import android.view.View
import kotlin.math.*

/** Drawer coordinates are in hundredths of the box width. Each stick has its
 * own slot from the start of the deal, including during a return flight. */
internal class HokmBoxArt(owner: View, private val ink:CourtInk) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val face=RoyalFonts.get(owner.context,true)
    private val wood=LinearGradient(-3f,0f,3f,0f,intArrayOf(0xff784523.toInt(),0xffe6aa66.toInt(),
        0xffffe2a8.toInt(),0xffebbe80.toInt(),0xff98613a.toInt()),null,Shader.TileMode.CLAMP)
    private val phosphorus=RadialGradient(-1.3f,-35.4f,6f,intArrayOf(0xffffb38c.toInt(),
        0xffe84d36.toInt(),0xff98281e.toInt(),0xff531617.toInt()),null,Shader.TileMode.CLAMP)
    private val cover=LinearGradient(-50f,5f,43f,95f,intArrayOf(0xffcd5a39.toInt(),
        0xff9f3628.toInt(),0xff702016.toInt()),null,Shader.TileMode.CLAMP)
    private val cardboard=LinearGradient(-49f,0f,49f,0f,intArrayOf(0xff97602e.toInt(),
        0xffffdfa1.toInt(),0xffdeb473.toInt(),0xfffdd895.toInt(),0xffaf773e.toInt()),null,Shader.TileMode.CLAMP)
    private val inset=LinearGradient(0f,-89f,0f,8f,intArrayOf(0xff56361f.toInt(),0xffba864e.toInt(),
        0xff966036.toInt(),0xff332013.toInt()),null,Shader.TileMode.CLAMP)
    private val brass=0xffffdc8d.toInt()
    private fun fill(color:Int)=p.apply { shader=null; style=Paint.Style.FILL; this.color=color }
    private fun shader(s:Shader)=fill(Color.WHITE).apply { shader=s }
    private fun line(color:Int,thickness:Float)=fill(color).apply { style=Paint.Style.STROKE; strokeWidth=thickness }
    private fun round(c:Canvas,x:Float,y:Float,r:Float,b:Float,corner:Float,paint:Paint) =
        c.drawRoundRect(x,y,r,b,corner,corner,paint)

    // The drawer extends slightly when a match lifts free. The sleeve stays on the felt.
    private fun drawer(c:Canvas) {
        round(c,-44f,-93f,52f,30f,6f,fill(0x41000000))
        round(c,-47f,-95f,49f,33f,5f,fill(0xff754724.toInt()))
        round(c,-48f,-98f,47f,30f,4f,shader(cardboard))
        round(c,-47f,-97f,46f,30f,4f,line(0xffebce91.toInt(),1.1f))
        round(c,-43f,-92f,42f,28f,2f,shader(inset))
        for(i in 0..24) {
            val x=-42f+i*3.4f
            c.drawLine(x,-91f,x+sin(i.toFloat())*1.6f,10f,line(0x1e371805,.7f))
        }
        round(c,-43f,-92f,42f,28f,2f,line(0xff53321e.toInt(),1.4f))
    }

    private fun sleeve(c:Canvas) {
        round(c,-47f,3f,53f,99f,5f,fill(0xff51331d.toInt()))
        round(c,-50f,-1f,50f,96f,4f,shader(cardboard))
        round(c,-49f,0f,49f,95f,3f,line(0xffffe7ad.toInt(),1.2f))
        round(c,-45f,4f,45f,75f,1.8f,shader(cover))
        round(c,-42f,7f,42f,72f,1f,line(0xc9f9cb7d.toInt(),1f))
        round(c,-39f,10f,39f,69f,1f,line(0x69edb76b,.65f))
        for(side in intArrayOf(-1,1)) {
            c.drawCircle(side*35f,14f,1.4f,fill(brass))
            c.drawCircle(side*35f,65f,1.4f,fill(brass))
            c.drawLine(side*18f,46f,side*33f,46f,line(brass,.9f))
            c.drawCircle(side*17f,46f,1.3f,fill(brass))
        }
        ink.suit(c,0,1f,28f,13f,0xff682115.toInt())
        ink.suit(c,0,0f,26f,13f,brass)
        fill(0xffffe6af.toInt()).apply { typeface=face; textSize=16f }
        c.drawText("حکم",0f,52f,p)
        p.typeface=Typeface.SERIF; p.textSize=7f
        c.drawText("D I V A N",0f,64f,p)
        round(c,-47f,80f,47f,92f,1f,fill(0xff512d21.toInt()))
        for(j in 0..2)for(i in 0..24)
            c.drawCircle(-44f+i*3.6f+(j%2)*1.6f,82.5f+j*3.4f,.93f,fill(0xffbb8756.toInt()))
        c.drawLine(-46f,93f,46f,93f,line(0xffffe2a0.toInt(),1f))
    }

    private fun stick(c:Canvas,id:Int,x:Float,y:Float,size:Float,angle:Float,lift:Float=0f,stretch:Float=1f) {
        c.save()
        c.translate(x,y)
        c.rotate(angle)
        c.scale(size,size*stretch)
        val shadow=1.6f+lift*5f
        round(c,-3f+shadow,-37f+shadow,3.8f+shadow,41f+shadow,2f,fill(0x55050000))
        round(c,-3f,-34f,3f,40f,1.35f,shader(wood))
        for(i in 0..2) {
            val a=i*1.64f-1.6f
            val b=sin((id*3+i).toFloat())*.55f
            c.drawLine(a,-28f,a+b,37f,line(0x50643616,.36f))
        }
        c.drawLine(-2f,39f,2f,39f,line(0xffbd864b.toInt(),.85f))
        c.drawOval(-4.2f,-41f,4.2f,-27.5f,shader(phosphorus))
        c.drawOval(-2.6f,-38.5f,-.5f,-35.4f,fill(0x70ffe1bd))
        c.restore()
    }

    private data class Pose(val x:Float,val y:Float,val scale:Float,val angle:Float)

    /** Draw static pieces first, then all airborne pieces on top of the sleeve.
     * Moving back is the same trajectory in reverse, staggered by slot. */
    fun draw(c:Canvas,cx:Float,cy:Float,boxWidth:Float,sideOffset:Float,trayWidth:Float,
             trayHeight:Float,before:List<Int>,after:List<Int>,t:Float) {
        // The teams take matches from opposite ends. Removing one rack never moves the other.
        val moving=before!=after
        val lift=if(moving)sin(t*PI).toFloat() else 0f
        val tilt=-3f+lift*1.6f
        val scale=boxWidth/100f
        val pull=-lift*5f
        val radians=tilt*PI.toFloat()/180f
        fun pocket(i:Int):Pose {
            val x=(i-6)*6.06f-.5f
            val y=-45f+(i%3-1)*1.6f+pull
            return Pose(cx+(x*cos(radians)-y*sin(radians))*scale,cy+(x*sin(radians)+y*cos(radians))*scale,
                scale*.714f,tilt+(i%3-1)*.65f)
        }
        fun placed(side:Int,index:Int):Pose {
            val size=min(trayHeight*.58f/82f,trayWidth*.014f)
            return Pose(cx+sideOffset*(if(side==0)-1 else 1)+(index-2)*trayWidth*.173f,
                cy+sin(index*3.4f)*size*2f,size,((index*5)%9-4)*.43f)
        }
        val slotInk=Royal.alpha(Royal.muted,.13f)
        for(team in 0..1)for(j in 0..4) {
            val a=placed(team,j)
            val h=a.scale*38f
            val r=a.scale*2.7f
            round(c,a.x-r,cy-h,a.x+r,cy+h,r,fill(slotInk))
        }
        c.save()
        c.translate(cx,cy); c.rotate(tilt); c.scale(scale,scale)
        for(j in 5 downTo 1)round(c,-48f-j,2f-j,53f+j,99f+j,5f,fill(0x13000000))
        c.translate(0f,pull); drawer(c); c.restore()
        for(i in 0..12) {
            val team=if(i<6)0 else 1
            val index=min(i,12-i)
            val a=rackSize(before[team])
            val b=rackSize(after[team])
            if(index>=max(a,b)) {
                val pos=pocket(i)
                stick(c,i,pos.x,pos.y,pos.scale,pos.angle,stretch=1.28f)
            } else if(index<min(a,b)) {
                val pos=placed(team,index)
                stick(c,i,pos.x,pos.y,pos.scale,pos.angle)
            }
        }
        c.save()
        c.translate(cx,cy); c.rotate(tilt); c.scale(scale,scale)
        sleeve(c); c.restore()
        for(team in 0..1) {
            val a=rackSize(before[team])
            val b=rackSize(after[team])
            val count=abs(b-a)
            for(j in 0 until count) {
                val index=if(b>a)a+j else a-1-j
                val i=if(team==0)index else 12-index
                val delay=if(count==1)0f else j*.48f/(count-1)
                val time=((t-delay)/(if(count==1)1f else .52f)).coerceIn(0f,1f)
                val u=if(b>a)time else 1f-time
                val k=u*u*(3f-2f*u)
                val arc=4f*u*(1f-u)
                val start=pocket(i)
                val end=placed(team,index)
                val dx=end.x-start.x
                val rise=min(trayHeight*.26f,boxWidth*.69f)
                stick(c,i,start.x+k*dx,start.y+k*(end.y-start.y)-arc*rise,
                    start.scale+k*(end.scale-start.scale)+arc*.21f,
                    start.angle+(end.angle-start.angle)*k+sign(dx)*arc*21f,arc,1.28f-.28f*k)
            }
        }
    }
}
