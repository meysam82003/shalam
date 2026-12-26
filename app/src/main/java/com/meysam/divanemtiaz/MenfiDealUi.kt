package com.meysam.divanemtiaz

import android.view.Gravity
import android.view.View

fun MenfiDeal.dealerName(sides: List<Side>, handIndex: Int): String = menfiSeatName(sides, dealer(handIndex))

fun menfiSeatName(sides: List<Side>, seat: Int): String {
    val side = sides[seat / 2]
    return side.members.getOrNull(seat % 2) ?: "نفر ${PersianText.digits(seat % 2 + 1)} از ${side.name}"
}

fun Screen.chooseMenfiDeal(sides: List<Side>, previous: MenfiDeal?, onDone: (MenfiDeal) -> Unit): android.app.Dialog {
    var selection=previous ?: MenfiDeal.default
    val body=seatPicker(sides,selection) { selection=it }
    return kit.dialog("چیدمان میز منفی", null, body, listOf(
        DialogAction("تأیید چیدمان", ButtonKind.PRIMARY) { onDone(selection) },
        DialogAction("لغو")
    )).also { it.show() }
}

/** Both tables use the same physical seats and swaps. The preview describes the event that advances the order. */
internal fun Screen.seatPicker(sides:List<Side>,previous:MenfiDeal,hokmAvatars:List<Int>?=null,
    changed:(MenfiDeal)->Unit):View {
    val hokm=hokmAvatars!=null
    val seats = previous.seats.toMutableList()
    var direction = previous.direction
    var first = previous.order.first()
    val body = kit.vertical()
    val directions = listOf("چپ", "بالا", "راست", "پایین")

    fun rebuild() {
        body.removeAllViews()
        body.addView(kit.text(if(hokm)"حاکم اول را انتخاب کنید" else "دست‌دهندهٔ اول را انتخاب کنید", TextStyle.HEADING, Royal.goldLight, Gravity.CENTER))
        body.addView(kit.text("هم‌تیمی‌ها روبه‌روی هم می‌نشینند.", TextStyle.CAPTION, Royal.muted, Gravity.CENTER))
        fun seat(position: Int): View {
            val player = seats[position]
            val selected = if (first == player) " ✓" else ""
            val label = "${directions[position]} · ${menfiSeatName(sides, player)}$selected"
            return kit.button(label, if (first == player) ButtonKind.PRIMARY else ButtonKind.SECONDARY, height = 44) {
                first = player
                rebuild()
            }
        }
        body.addView(kit.panel(PanelStyle.FLAT, 8).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(seat(1), kit.fill())
            // Physical left/right positions must stay in place in the RTL app.
            addView(kit.horizontal(Gravity.CENTER).apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                addView(kit.weight(seat(0)))
                addView(kit.hgap(7))
                addView(kit.weight(seat(2)))
            }, kit.spaced(6))
            addView(seat(3), kit.fill())
        }, kit.spaced(8))

        fun swap(a: Int, b: Int) {
            val old = seats[a]
            seats[a] = seats[b]
            seats[b] = old
            rebuild()
        }
        body.addView(kit.grid(2, listOf(
            kit.button("↔  چپ و راست", ButtonKind.SECONDARY, height = 44) { swap(0, 2) },
            kit.button("↕  بالا و پایین", ButtonKind.SECONDARY, height = 44) { swap(1, 3) }
        ), 5), kit.spaced(5))
        body.addView(kit.button("چرخش جای تیم‌ها", ButtonKind.SECONDARY, RoyalIcon.UNDO, 44) {
            seats.add(seats.removeAt(0))
            rebuild()
        }, kit.spaced(9))

        body.addView(kit.text(if(hokm)"جهت گردش حاکم" else "جهت گردش دست‌دهنده", TextStyle.LABEL_BOLD, Royal.muted, Gravity.CENTER))
        body.addView(kit.grid(2, listOf(
            MenfiDirection.CLOCKWISE to "↻  ساعت‌گرد",
            MenfiDirection.COUNTERCLOCKWISE to "↺  پادساعت‌گرد"
        ).map { (item, label) ->
            kit.button(label, if (direction == item) ButtonKind.SUCCESS else ButtonKind.SECONDARY, height = 44) {
                direction = item
                rebuild()
            }
        }, 6), kit.spaced(6))
        val order = MenfiDeal.fromSeats(seats, first, direction)
        changed(order)
        if(hokmAvatars!=null) {
            body.addView(kit.panel(PanelStyle.FLAT, 10).apply {
                addView(kit.text("ترتیب حکومت",TextStyle.HEADING,Royal.title,Gravity.CENTER))
                addView(kit.text("فقط با شکست تیم حاکم، نفر بعدی حاکم می‌شود.",TextStyle.CAPTION,Royal.muted,Gravity.CENTER))
                order.order.forEachIndexed { index,player ->
                    val name=menfiSeatName(sides,player)
                    val role=when(index){0->"حاکم اول";1->"حاکم بعدی";else->"نفر "+kit.n(index+1)}
                    addView(kit.horizontal().apply {
                        tag="order-$index"
                        contentDescription="$role • $name"
                        addView(kit.avatar(hokmAvatars[hokmIndex(player)],34))
                        addView(kit.hgap(7))
                        addView(kit.weight(kit.text(name,TextStyle.BODY_BOLD,Royal.ivory,maxLines=1)))
                        addView(kit.text(role,TextStyle.LABEL_BOLD,if(index<2) Royal.goldLight else Royal.muted))
                    },kit.spaced(3))
                }
            },kit.spaced(5))
            return
        }
        body.addView(kit.panel(PanelStyle.FLAT, 14).apply {
            addView(kit.text("نوبت دست‌دادن", TextStyle.HEADING, Royal.title), kit.spaced(6))
            order.order.forEachIndexed { index, player ->
                val name = menfiSeatName(sides, player)
                val number = kit.n(index + 1)
                addView(kit.horizontal().apply {
                    contentDescription = "نوبت $number، $name"
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    addView(kit.text(number, TextStyle.BODY_BOLD, Royal.gold, Gravity.CENTER), kit.dp(28), -2)
                    addView(kit.hgap(8))
                    addView(kit.weight(kit.text(name, TextStyle.BODY_BOLD, Royal.ivory)))
                }, kit.fill())
                if (index < order.order.lastIndex) {
                    addView(kit.horizontal().apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        addView(kit.text("↓", TextStyle.CAPTION, Royal.gold, Gravity.CENTER).apply {
                            includeFontPadding = false
                        }, kit.dp(28), -2)
                        addView(kit.hgap(8))
                        addView(kit.weight(View(host).apply {
                            setBackgroundColor(Royal.alpha(Royal.muted, 0.20f))
                        }, height = kit.dp(1)))
                    }, kit.fill())
                }
            }
        }, kit.spaced(8))
    }
    rebuild()
    return body
}
