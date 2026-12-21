package com.meysam.divanemtiaz.hearts

import com.meysam.divanemtiaz.Skill
import kotlin.random.Random

internal object HeartsBot {
    fun choose(view: HeartsSeat, skill: Skill, random: Random = Random.Default): HeartMove {
        return if (view.phase == HeartsPhase.PASS) HeartMove.Pass(view.seat, pass(view, skill, random).sorted())
        else HeartMove.Play(view.seat, play(view, skill, random))
    }

    private fun pass(view: HeartsSeat, skill: Skill, random: Random): List<Int> {
        require(view.seat !in view.passed && view.hand.size == 13)
        if (skill == Skill.EASY) return view.hand.shuffled(random).take(3)
        val suitSizes = view.hand.groupingBy(HeartsRules::suit).eachCount()
        fun risk(card: Int): Int {
            val suit = HeartsRules.suit(card)
            val rank = HeartsRules.rank(card)
            val danger = when {
                card == HeartsRules.QUEEN_SPADES -> 40
                suit == 0 && rank > 10 -> 32
                suit == 1 -> 10
                else -> 0
            }
            val voidBonus = if (skill != Skill.NORMAL && suit != 0 && suitSizes.getValue(suit) <= 2) 12 else 0
            return rank * 2 + danger + voidBonus
        }
        return view.hand.sortedByDescending(::risk).take(3)
    }

    private fun play(view: HeartsSeat, skill: Skill, random: Random): Int {
        val legal = view.legal
        require(view.phase == HeartsPhase.PLAY && view.turn == view.seat && legal.isNotEmpty())
        if (legal.size == 1 || skill == Skill.EASY) return legal.random(random)
        val trick = view.trick
        if (trick.isEmpty()) {
            if (skill != Skill.NORMAL && HeartsRules.QUEEN_SPADES !in view.hand && view.exposed.none { it.card == HeartsRules.QUEEN_SPADES }) {
                legal.filter { HeartsRules.suit(it) == 0 && HeartsRules.rank(it) < 10 }.minByOrNull(HeartsRules::rank)?.let { return it }
            }
            return legal.minBy(HeartsRules::rank)
        }
        val leader = HeartsRules.trickWinner(trick)
        val leadSuit = HeartsRules.suit(leader.card)
        if (legal.none { HeartsRules.suit(it) == leadSuit }) {
            return legal.maxBy { HeartsRules.penalty(it) * 30 + HeartsRules.rank(it) + if (it == 11 || it == 12) 13 else 0 }
        }
        val under = legal.filter { HeartsRules.rank(it) < HeartsRules.rank(leader.card) }
        val penalty = trick.sumOf { HeartsRules.penalty(it.card) }
        if (skill != Skill.NORMAL && trick.size == 3 && penalty == 0 && legal.none { HeartsRules.penalty(it) > 0 }) {
            return legal.maxBy(HeartsRules::rank)
        }
        return under.maxByOrNull(HeartsRules::rank) ?: legal.minBy(HeartsRules::rank)
    }
}
