package com.meysam.divanemtiaz.rummy

import com.meysam.divanemtiaz.Skill
import kotlin.math.abs
import kotlin.random.Random

internal object RummyBot {
    fun choose(view: RummySeat, skill: Skill, random: Random = Random.Default): RummyMove {
        require(view.active)
        if (view.phase == RummyPhase.DRAW) return draw(view, skill, random)
        val choice = if (view.canMeld) groups(view.hand).filter { cards ->
            RummyRules.canLeave(view.hand - cards.toSet(), view.barred, view.melds + RummyMeld(view.seat, cards))
        } else emptyList()
        if (choice.isNotEmpty() && (skill != Skill.EASY || random.nextInt(4) != 0)) {
            val meld = if (skill == Skill.EASY) choice.random(random) else choice.maxBy { it.sumOf(RummyRules::value) }
            return RummyMove.Meld(view.seat, meld.sorted())
        }
        val additions = view.melds.indices.flatMap { index ->
            view.hand.mapNotNull { card ->
                val added = (view.melds[index].cards + card).sorted()
                if (!RummyRules.valid(added)) return@mapNotNull null
                val table = view.melds.mapIndexed { pos, m -> if (pos == index) m.copy(cards = added) else m }
                if (RummyRules.canLeave(view.hand - card, view.barred, table)) RummyMove.Add(view.seat, index, card) else null
            }
        }
        val legalDiscard = view.hand.filterNot { it == view.barred }
        if (additions.isNotEmpty() && (legalDiscard.isEmpty() || skill != Skill.EASY || random.nextBoolean())) {
            return additions.maxBy { RummyRules.value(it.card) }
        }
        val discard = if (skill == Skill.EASY) legalDiscard.random(random) else legalDiscard.maxBy { card ->
            val connection = links(card, view.hand - card)
            if (skill == Skill.NORMAL) RummyRules.value(card) - connection * 2
            else RummyRules.value(card) * 2 - connection * 7 - if (view.melds.any { RummyRules.valid(it.cards + card) }) 9 else 0
        }
        return RummyMove.Discard(view.seat, discard)
    }

    private fun draw(view: RummySeat, skill: Skill, random: Random): RummyMove.Draw {
        val top = view.top
        val fromDiscard = when {
            !view.canStock -> true
            top == null -> false
            skill == Skill.EASY -> random.nextInt(4) == 0
            skill == Skill.NORMAL -> links(top, view.hand) >= 2
            else -> groups(view.hand + top).any { top in it } || view.melds.any { RummyRules.valid(it.cards + top) }
        }
        return RummyMove.Draw(view.seat, fromDiscard)
    }

    private fun links(card: Int, hand: List<Int>): Int = hand.count { other ->
        val rank = RummyRules.rank(card)
        val next = RummyRules.rank(other)
        rank == next || (card / 13 == other / 13 && abs(rank - next) <= 2)
    }

    private fun groups(hand: List<Int>): List<List<Int>> {
        val groups = hand.groupBy(RummyRules::rank).values.filter { it.size >= 3 }.toMutableList()
        for (suit in 0..3) {
            val cards = hand.filter { it / 13 == suit }.sortedBy(RummyRules::rank)
            for (i in cards.indices) for (j in i + 2 until cards.size) {
                val run = cards.subList(i, j + 1)
                if (RummyRules.valid(run)) groups.add(run) else break
            }
        }
        return groups
    }
}
