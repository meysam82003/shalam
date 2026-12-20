package com.meysam.divanemtiaz.checkers

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CheckersTest {
    private val variant = CheckersVariant.ENGLISH

    private fun board(turn: Int = 1, vararg pieces: Pair<Int, Int>) =
        CheckersPosition.from(variant, IntArray(64).apply { pieces.forEach { (at, piece) -> this[at] = piece } }, turn)

    private fun move(vararg squares: Int) = CheckersMove(squares.toList())

    @Test fun openingAndMovementDirection() {
        val opening = CheckersPosition.initial()
        assertEquals(8, opening.size)
        assertEquals(12, opening.count(1))
        assertEquals(12, opening.count(2))
        assertEquals(1, opening.turn)
        assertEquals(7, opening.legalMoves().size)
        val piece = board(1, 26 to 1, 62 to -1)
        assertEquals(setOf(move(26, 33), move(26, 35)), piece.legalMoves().toSet())
        val king = board(1, 26 to 2, 62 to -1)
        assertEquals(setOf(move(26, 17), move(26, 19), move(26, 33), move(26, 35)), king.legalMoves().toSet())
    }

    @Test fun jumpIsCompulsoryAndMustFinishButLongestPathIsOptional() {
        val start = board(1, 17 to 1, 26 to -1, 44 to -1, 33 to 2)
        val short = move(33, 19)
        val chain = move(17, 35, 53)
        assertTrue(start.mustCapture())
        assertEquals(setOf(short, chain), start.legalMoves().toSet())
        assertThrows(IllegalArgumentException::class.java) { start.play(move(17, 35)) }
        assertThrows(IllegalArgumentException::class.java) { start.play(move(17, 24)) }
        val result = start.play(chain)
        assertEquals(1, result.cell(53))
        assertEquals(0, result.cell(26))
        assertEquals(0, result.cell(44))
        assertEquals(CheckersResult(1, CheckersEnd.NO_MOVES), result.result)
    }

    @Test fun selectionPreviewsTheWholeJumpWithoutCommittingAPartialTurn() {
        val position = board(1, 17 to 1, 26 to -1, 44 to -1)
        val moves = position.legalMoves()
        val selection = CheckersSelection()
        assertEquals(setOf(17), selection.next(moves))
        assertNull(selection.tap(17, moves))
        assertNull(selection.tap(35, moves))
        assertEquals(1, selection.display(position, 35))
        assertEquals(0, selection.display(position, 26))
        assertEquals(-1, position.cell(26))
        assertEquals(setOf(53), selection.next(moves))
        assertEquals(move(17, 35, 53), selection.tap(53, moves))
    }

    @Test fun crowningEndsCaptureAndKingCanCaptureBackwardOnLaterTurn() {
        val start = board(1, 40 to 1, 49 to -1, 51 to -1)
        assertEquals(listOf(move(40, 58)), start.legalMoves())
        val crowned = start.play(move(40, 58))
        assertEquals(2, crowned.cell(58))
        assertEquals(-1, crowned.cell(51))
        assertEquals(2, crowned.turn)
        assertEquals(listOf(move(58, 44)), board(1, 58 to 2, 51 to -1).legalMoves())
    }

    @Test fun blockedAndRepetitionHaveDifferentTerminalResults() {
        assertEquals(CheckersResult(2, CheckersEnd.NO_MOVES), board(1, 56 to 1, 1 to -1).result)
        var game = board(1, 1 to 2, 62 to -2)
        repeat(2) {
            for (step in listOf(move(1, 8), move(62, 55), move(8, 1), move(55, 62))) game = game.play(step)
        }
        assertEquals(CheckersResult(0, CheckersEnd.REPETITION), game.result)
        assertTrue(game.legalMoves().isEmpty())
    }

    @Test fun kingOnlyDeadlineAppliesAfterEightyQuietPlies() {
        // Kings stay in opposite columns; the scripted walk avoids a third repetition.
        val red = listOf(1, 10, 1, 10, 17, 24, 33, 40, 33, 40, 33, 26, 17, 8, 1, 10, 17, 26, 33, 42,
            49, 42, 49, 58, 49, 56, 49, 58, 49, 56, 49, 40, 33, 26, 33, 24, 17, 8, 1, 10, 17)
        val white = listOf(62, 55, 46, 53, 46, 39, 30, 21, 14, 5, 14, 21, 30, 39, 30, 39, 46, 53,
            46, 53, 62, 55, 46, 37, 30, 37, 30, 39, 46, 53, 62, 53, 62, 55, 62, 55, 62, 55, 62, 55, 62)
        var game = board(1, red.first() to 2, white.first() to -2)
        for (i in 0 until 40) {
            assertNull(game.result)
            game = game.play(move(red[i], red[i + 1]))
            assertNull(game.result)
            game = game.play(move(white[i], white[i + 1]))
        }
        assertEquals(CheckersResult(0, CheckersEnd.QUIET_LIMIT), game.result)
    }

    @Test fun botFindsCertainWinAndCancellationStillSuppliesALegalTurn() {
        val position = board(1, 17 to 1, 26 to -1, 44 to -1, 33 to 2)
        for (level in CheckersLevel.values()) {
            val winning = CheckersBot.choose(position, level, random = Random(44))
            assertEquals(move(17, 35, 53), winning)
        }
        assertTrue(CheckersBot.choose(position, CheckersLevel.STRONG, budgetMs = 0) in position.legalMoves())
        assertTrue(CheckersBot.choose(position, CheckersLevel.STRONG, stopped = { true }) in position.legalMoves())
    }

    @Test fun restoreRejectsWrongVariantHalfMoveIllegalMoveAndTrailingSyntax() {
        val match = CheckersMatch.new().play(1, 0, move(17, 26))
        val raw = match.snapshot()
        assertEquals(variant.id, raw.substringBefore(':'))
        assertEquals(listOf(move(17, 26)), CheckersMatch.restore(raw).history)
        for (invalid in listOf(raw.replace(variant.id, "other"), "$raw,", "${variant.id}:0.1", "${variant.id}:h")) {
            assertThrows(RuntimeException::class.java) { CheckersMatch.restore(invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) { match.play(1, 1, move(17, 26)) }
        assertThrows(IllegalArgumentException::class.java) { match.play(2, 0, move(40, 33)) }
    }

    @Test fun completedGameKeepsBothPeersInSyncAndSurvivesReconnect() {
        var owner = CheckersMatch.new()
        var guest = CheckersLan.Guest()
        CheckersLan.chunks(owner).forEachIndexed { index, frame -> assertEquals(index, guest.receiveLog(frame)) }
        val random = Random(314)
        var longest = 0
        while (owner.position.result == null) {
            val side = owner.position.turn
            val revision = owner.revision
            val move = owner.position.legalMoves().random(random)
            longest = maxOf(longest, move.path.size)
            if (side == 2) {
                val proposed = guest.propose(move)
                assertEquals(revision to move, CheckersLan.readMove(proposed, "move:turn"))
                assertThrows(IllegalArgumentException::class.java) { guest.propose(move) }
            }
            owner = owner.play(side, revision, move)
            val state = CheckersLan.command("state:turn", revision, move)
            guest.receiveTurn(state)
            guest.receiveTurn(state) // Exact duplicate is harmless.
            assertEquals(owner.snapshot(), guest.match!!.snapshot())
            if (owner.revision == 20) {
                owner = CheckersMatch.restore(owner.snapshot())
                guest = CheckersLan.Guest()
                CheckersLan.chunks(owner).forEach(guest::receiveLog)
            }
        }
        assertTrue(owner.revision > 20)
        assertTrue(longest >= 3)
        assertEquals(owner.position.result, guest.match!!.position.result)
        assertEquals(owner.position.result, CheckersMatch.restore(owner.snapshot()).position.result)
        println("Dama complete and restored: ${owner.revision} turns, ${owner.position.result}, longest path $longest squares")
    }

    @Test fun guestRejectsOutOfOrderLogAndUnrequestedTurn() {
        val guest = CheckersLan.Guest()
        assertThrows(IllegalArgumentException::class.java) { guest.receiveLog("state:log:1:2:bad") }
        val opening = CheckersMatch.new()
        CheckersLan.chunks(opening).forEach(guest::receiveLog)
        val red = opening.position.legalMoves().first()
        guest.receiveTurn(CheckersLan.command("state:turn", 0, red))
        val white = guest.match!!.position.legalMoves().first()
        assertThrows(IllegalArgumentException::class.java) { guest.receiveTurn(CheckersLan.command("state:turn", 1, white)) }
    }

    @Test fun seriesRestoresAndSwapsColorsAfterCompletedRound() {
        var series = CheckersSeries.new(3)
        val random = Random(8)
        while (series.match.position.result == null) series = series.play(series.match.position.legalMoves().random(random))
        assertEquals(1, series.rounds.size)
        assertFalse(series.done)
        val saved = CheckersSeries.decode(series.encode())
        assertEquals(series.rounds, saved.rounds)
        assertEquals(series.match.position.result, saved.match.position.result)
        val second = saved.nextRound()
        assertEquals(2, second.player(1))
        assertEquals(1, second.player(2))
        assertEquals(0, second.match.revision)
    }
}
