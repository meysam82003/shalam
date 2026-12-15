package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** Vector pips keep all four suits legible on Android releases without the same symbol fonts. */
private object SuitPaths {
    private fun stem(p: Path) = with(p) {
        moveTo(-.11f,.18f); quadTo(-.10f,.73f,-.47f,.96f)
        lineTo(.47f,.96f); quadTo(.10f,.73f,.11f,.18f); close()
    }
    val shapes = arrayOf(
        Path().apply {
            moveTo(0f,-1f)
            cubicTo(-.22f,-.63f,-.96f,-.2f,-.96f,.17f)
            cubicTo(-.96f,.77f,-.24f,.81f,0f,.35f)
            cubicTo(.24f,.81f,.96f,.77f,.96f,.17f)
            cubicTo(.96f,-.2f,.22f,-.63f,0f,-1f); close(); stem(this)
        },
        Path().apply {
            moveTo(0f,.95f)
            cubicTo(-.2f,.65f,-1f,.09f,-1f,-.38f)
            cubicTo(-1f,-1.05f,-.32f,-1.13f,0f,-.59f)
            cubicTo(.32f,-1.13f,1f,-1.05f,1f,-.38f)
            cubicTo(1f,.09f,.2f,.65f,0f,.95f); close()
        },
        Path().apply { moveTo(0f,-1.06f); lineTo(.81f,0f); lineTo(0f,1.06f); lineTo(-.81f,0f); close() },
        Path().apply {
            addCircle(0f,-.50f,.5f,Path.Direction.CCW)
            addCircle(-.49f,.15f,.49f,Path.Direction.CCW)
            addCircle(.49f,.15f,.49f,Path.Direction.CCW)
            addCircle(0f,.02f,.3f,Path.Direction.CCW); stem(this)
        }
    )
}

/** Shared artwork for the hand, centre tricks, zoom and deck previews. */
internal class CourtInk(private val owner: View, private val art: DeckArt) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val images = mutableMapOf<Int, Bitmap?>()
    private val r = RectF()
    private val mask = Path()
    private val gold = 0xffc09242.toInt()
    private val night = art == DeckArt.ROYAL
    private val edge = if (night) 0xffe8be76.toInt() else 0xffc6ad76.toInt()
    private val paper = LinearGradient(0f,0f,75f,144f,when(art) {
        DeckArt.ROYAL -> intArrayOf(0xff293e5e.toInt(),0xff101f38.toInt(),0xff20344d.toInt())
        DeckArt.CLASSIC -> intArrayOf(Color.WHITE,Color.WHITE,0xfff2f3f4.toInt())
        DeckArt.MODERN -> intArrayOf(0xffeffcfd.toInt(),Color.WHITE,0xffdbf2f1.toInt())
        DeckArt.QAJAR -> intArrayOf(0xfffff1d4.toInt(),0xfffffcf3.toInt(),0xfff6e4bd.toInt())
    },null,Shader.TileMode.CLAMP)
    private val pipMap = (2..10).associateWith { TableDesign.pips(it) }
    private val titleFont = Typeface.create(if (art==DeckArt.MODERN) Typeface.SANS_SERIF else Typeface.SERIF,Typeface.BOLD)

    fun fill(color: Int): Paint {
        p.shader = null; p.style = Paint.Style.FILL; p.color = color
        return p
    }
    fun stroke(color: Int, line: Float) = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = line }
    fun suit(c: Canvas, suit: Int, x: Float, y: Float, radius: Float, color: Int) {
        val save = c.save()
        c.translate(x,y); c.scale(radius,radius)
        c.drawPath(SuitPaths.shapes[suit],fill(color))
        c.restoreToCount(save)
    }
    fun portrait(c: Canvas, id: Int, x: Float, y: Float, size: Float) {
        if (id !in images || (AvatarImages.web && images[id] == null)) images[id] = AvatarImages.get(owner.context,id,2) { ready ->
            images[id] = ready?.bitmap
            owner.invalidate()
        }?.bitmap
        val b = images[id] ?: return
        if (b.width <= 0 || b.height <= 0) return
        val s = size / maxOf(b.width,b.height)
        val w = b.width*s*.5f
        val h = b.height*s*.5f
        r.set(x-w,y-h,x+w,y+h)
        mask.reset(); mask.addRoundRect(r,size*.22f,size*.22f,Path.Direction.CW)
        val save = c.save()
        c.clipPath(mask)
        c.drawBitmap(b,null,r,fill(Color.WHITE))
        c.restoreToCount(save)
    }
    private fun emblem(c: Canvas, rank: Int, ink: Int) {
        val path = Path()
        when (rank) {
            11 -> { // five-point crown
                path.moveTo(31f,31f); path.lineTo(27f,15f); path.lineTo(40f,23f)
                path.lineTo(50f,10f); path.lineTo(60f,23f); path.lineTo(73f,15f)
                path.lineTo(69f,31f); path.close()
                c.drawPath(path,fill(gold)); c.drawLine(31f,35f,69f,35f,stroke(gold,3f))
                c.drawCircle(50f,24f,3.5f,fill(ink))
            }
            10 -> {
                repeat(8) { c.rotate(45f,50f,24f); c.drawOval(47f,9f,53f,23f,fill(gold)) }
                c.drawCircle(50f,24f,5f,fill(ink))
            }
            else -> {
                suit(c,2,50f,23f,12f,gold); suit(c,2,50f,23f,6f,ink)
                c.drawCircle(35f,23f,2f,fill(ink)); c.drawCircle(65f,23f,2f,fill(ink))
            }
        }
    }
    fun face(c: Canvas, id: Int, x: Float, y: Float, w: Float, selected: Boolean = false, legal: Boolean = false) {
        val save = c.save()
        c.translate(x-w*.5f, y-w*.72f); c.scale(w/100f,w/100f)
        val s = id/13
        val rank = id%13
        val red = s==1 || s==2
        val ink = if (red) (if (night) 0xffff878b else 0xffb31e38).toInt()
            else if (night) 0xffffefc0.toInt() else 0xff112942.toInt()
        c.drawRoundRect(1f,4f,99f,148f,11f,11f,fill(0x52000000))
        fill(Color.WHITE).shader = paper
        c.drawRoundRect(0f,0f,100f,144f,11f,11f,p)
        val rim = if (selected) 0xffffbc34.toInt() else if (legal) 0xff19d9b5.toInt() else edge
        c.drawRoundRect(1f,1f,99f,143f,10f,10f,stroke(rim,if (legal || selected) 4.6f else 2f))
        if (art == DeckArt.QAJAR || night) {
            c.drawRoundRect(5f,5f,95f,139f,7f,7f,stroke(edge,1f))
        }
        repeat(2) {
            fill(ink); p.typeface = titleFont; p.textSize = if (rank==8) 21f else 27f
            c.drawText(Tricks.ranks[rank],17.5f,28f,p)
            suit(c,s,17.5f,41f,9.3f,ink)
            c.rotate(180f,50f,72f)
        }
        val avatar = TableDesign.portrait(id)
        if (avatar != null) {
            c.drawOval(13f,37f,87f,107f,fill(if (night) 0xff435777.toInt() else 0x22ae7729))
            c.drawOval(13f,37f,87f,107f,stroke(gold,1.8f))
            portrait(c,avatar,50f,71f,72f)
            emblem(c,rank,ink)
            suit(c,s,50f,122f,12f,ink)
        } else if (rank==12 || art==DeckArt.MODERN) {
            if (rank==12) {
                c.drawCircle(50f,72f,33f,stroke(gold,1.7f))
                repeat(12) { c.rotate(30f,50f,72f); c.drawCircle(50f,35f,1.5f,fill(gold)) }
            }
            suit(c,s,50f,72f,25f,ink)
        } else {
            for ((px,py) in pipMap.getValue(rank+2)) {
                val radius = when(rank) { 0,1 -> 15f; 2,3 -> 10.5f; else -> 9f }
                val n = c.save()
                if (py>72) c.rotate(180f,px.toFloat(),py.toFloat())
                suit(c,s,px.toFloat(),py.toFloat(),radius,ink)
                c.restoreToCount(n)
            }
        }
        c.restoreToCount(save)
    }
}

internal class CourtCardView(context: Context, private val id: Int, art: DeckArt,
    private val chosen: Boolean = false, private val legal: Boolean = false,
    private val limit: Int = 120) : View(context) {
    private val ink = CourtInk(this,art)
    private val maxWidth = resources.displayMetrics.density*limit
    init {
        contentDescription = TableDesign.spoken(id) + when { chosen -> "، انتخاب شده"; legal -> "، مجاز"; else -> "" }
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = (min(w.toFloat(),maxWidth) * 1.62f).roundToInt()
        setMeasuredDimension(w, if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else h)
    }
    override fun onDraw(canvas: Canvas) {
        val w = min(min(width*.94f,maxWidth),height*.62f)
        ink.face(canvas,id,width*.5f,height*(if(chosen) .45f else .51f),w,chosen,legal)
    }
}

/** Preferences are local to this device. A Pro style already active stays put during the hand. */
internal class TableLook(private val screen: PlayScreen) {
    private val host = screen.host
    private val kit = screen.kit
    private val prefs = host.getSharedPreferences("divan_court", Context.MODE_PRIVATE)
    private fun allowed(art: DeckArt) = !art.premium || ProState.access("deck."+art.name.lowercase()).allowed
    private fun backAllowed() = ProState.access("deck.back").allowed
    var art = DeckArt.values().firstOrNull { it.name == prefs.getString("deck",null) && allowed(it) } ?: DeckArt.QAJAR
        private set
    var blue = !backAllowed() || prefs.getBoolean("blue",true)
        private set
    var large = prefs.getBoolean("large",false)
        private set
    var byRank = prefs.getBoolean("rank",false)
        private set
    var speed = prefs.getInt("speed",480).coerceIn(120,1050)
        private set

    fun sort() {
        byRank = !byRank
        prefs.edit().putBoolean("rank",byRank).apply()
        host.refresh()
    }
    fun zoom(id: Int) {
        kit.dialog(TableDesign.spoken(id),body=CourtCardView(host,id,art,limit=200),
            actions=listOf(DialogAction("بستن"))).show()
    }
    fun options() {
        var newLarge = large
        var newBlue = blue
        var newSpeed = speed
        var newArt = art
        val body = kit.vertical()
        fun previews() = kit.grid(4,listOf(12,24,36,48).map { CourtCardView(host,it,newArt) },3)
        body.addView(previews(),kit.spaced(6))
        val choices = DeckArt.values().filter { allowed(it) || it == art }
        body.addView(kit.choiceRow("طرح ورق",null,choices.map { it.ordinal to it.title },art.ordinal) {
            newArt = DeckArt.values()[it]
            body.removeViewAt(0)
            body.addView(previews(),0,kit.spaced(6))
        })
        if (backAllowed()) {
            body.addView(kit.choiceRow("پشت ورق",null,listOf(0 to "لاجوردی",1 to "زرشکی"),if(blue) 0 else 1) { newBlue=it==0 })
        }
        val locked = Features.courtExtras.filter { !ProState.access(it).allowed && ProState.access(it).mode != "disabled" }
        if (locked.isNotEmpty()) {
            body.addView(kit.button(locked.joinToString("، ") { Features.titles[it] ?: it }+" • Pro",ButtonKind.GHOST,height=44) {
                kit.dismissDialogs()
                Gate.open(screen,locked.first()) {}
            },kit.spaced(4))
        }
        body.addView(kit.choiceRow("اندازهٔ دست","برای دیدن جزئیات، ورق را نگه دارید.",
            listOf(0 to "معمولی",1 to "بزرگ"),if(large) 1 else 0) { newLarge=it==1 })
        body.addView(kit.choiceRow("حرکت ربات",null,listOf(120 to "سریع",480 to "عادی",1050 to "آرام"),speed) { newSpeed=it })
        kit.dialog("ورق و میز",body=body,actions=listOf(DialogAction("ذخیره",ButtonKind.PRIMARY) {
            val edit = prefs.edit()
            if (newArt != art && allowed(newArt)) {
                art=newArt
                edit.putString("deck",art.name)
            }
            if (backAllowed()) { blue=newBlue; edit.putBoolean("blue",blue) }
            large=newLarge
            speed=newSpeed
            edit.putBoolean("large",large).putInt("speed",speed).apply()
            host.refresh()
        },DialogAction("بستن"))).show()
    }
}
