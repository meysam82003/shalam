package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Render only controls and cards for the seat that has actually revealed its hand. */
internal fun PlayScreen.bidFrame(table:View,title:String,prompt:String,fan:CourtFan,
                                 options:List<View>,consent:View?,centered:Boolean=false):View {
    val dm=host.resources.displayMetrics
    val wide=dm.widthPixels>dm.heightPixels
    val columns=when {
        options.size<=4 -> options.size
        wide || options.size>25 -> 6
        else -> 5
    }
    val keys=kit.vertical()
    options.chunked(columns).forEach { group ->
        keys.addView(kit.horizontal().apply {
            group.forEach { key ->
                key.tag="bid"
                key.minimumHeight=0
                key.setPadding(kit.dp(1),0,kit.dp(1),kit.dp(2))
                ((key as? LinearLayout)?.getChildAt(0) as? TextView)?.apply {
                    includeFontPadding=false
                    setLineSpacing(0f,1f)
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,if(text.length>4)12f else 15f)
                }
                addView(key,LinearLayout.LayoutParams(0,-1,1f).apply {
                    setMargins(kit.dp(2),kit.dp(2),kit.dp(2),kit.dp(2))
                })
            }
        },LinearLayout.LayoutParams(-1,0,1f))
    }
    val head=kit.horizontal().apply {
        addView(kit.iconButton(RoyalIcon.BACK,"بازگشت",ButtonKind.SECONDARY,40){host.onBackPressedCompat()})
        addView(kit.weight(kit.text(title,TextStyle.HEADING,Royal.goldLight,Gravity.CENTER,2)))
    }
    val text=kit.text(prompt,TextStyle.BODY_BOLD,Royal.ivory,Gravity.CENTER,2)
    val pane=kit.panel(PanelStyle.RAISED,8)
    if(wide) {
        pane.orientation=LinearLayout.HORIZONTAL
        pane.addView(kit.weight(keys,1.3f,-1))
        pane.addView(kit.weight(kit.vertical(Gravity.CENTER).apply {
            addView(head)
            addView(text)
            consent?.let{addView(it)}
            addView(fan,LinearLayout.LayoutParams(-1,0,1f))
        },1f,-1))
    } else {
        pane.addView(head)
        pane.addView(text)
        pane.addView(keys,LinearLayout.LayoutParams(-1,0,1f))
        consent?.let{pane.addView(it)}
        pane.addView(fan)
    }
    val margin=kit.dp(if(wide)4 else 8)
    return object:FrameLayout(host) {
        override fun onMeasure(w:Int,h:Int) {
            if(!wide) {
                val desired=kit.dp(228+keys.childCount*52+if(consent==null)0 else 48)
                pane.layoutParams.height=minOf((MeasureSpec.getSize(h)-2*margin).coerceAtLeast(0),desired)
            }
            super.onMeasure(w,h)
        }
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            super.onLayout(changed,l,t,r,b)
            if(!wide && !centered) {
                val peek=minOf(pane.top,table.height*2/3)
                table.offsetTopAndBottom(pane.top-peek-table.top)
            }
        }
    }.apply {
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        val tableGravity=if(centered && !wide) Gravity.TOP else Gravity.CENTER
        addView(table,FrameLayout.LayoutParams(-1,-2,tableGravity).apply { setMargins(margin,0,margin,0) })
        addView(pane,FrameLayout.LayoutParams(-1,-1,if(wide || centered)Gravity.CENTER else Gravity.BOTTOM).apply{
            setMargins(margin,margin,margin,margin)
        })
    }
}
