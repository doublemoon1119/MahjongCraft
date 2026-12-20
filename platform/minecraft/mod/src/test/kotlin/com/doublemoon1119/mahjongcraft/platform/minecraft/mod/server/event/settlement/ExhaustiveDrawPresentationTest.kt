package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.PresentationOwnershipFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ExhaustiveDrawPresentation] 每次排定只通知一個結果，結果反映演出走到哪裡，而且通知順序固定。 */
class ExhaustiveDrawPresentationTest {
    /** 正常演出：準備、揭曉、擺好舞台，演出本體結束的通知在結果之前，結果在租約釋放之後。 */
    @Test
    fun `a normal run is prepared, revealed and staged`() {
        val fixture = DrawFixture()

        fixture.publish()
        assertTrue(fixture.ownership.busyTracker.isBusy(fixture.venueId), "The pending draw holds the table busy")
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = null, prepared = true, revealed = fixture.revealedKey, staged = true, failure = null),
            actual = fixture.outcome(),
        )
        assertEquals(
            expected = listOf("scheduled", "ticket", "started", "probe prepare", "prepare", "reveal", "display", "staged", "body ended", "finished idle"),
            actual = fixture.events,
        )
    }

    /** 記下揭曉身分時丟錯：通知發布失敗，不排定，照樣丟出。 */
    @Test
    fun `a failing identity capture is reported and nothing is scheduled`() {
        val failure = IllegalStateException("identity")
        val fixture = DrawFixture(captureIdentity = { throw failure })

        assertSame(failure, assertFailsWith<IllegalStateException> { fixture.publish() })
        fixture.ownership.drain()

        assertEquals(listOf("publication failed"), fixture.events)
        assertEquals(emptyList(), fixture.outcomes)
    }

    /** 排進佇列時同步丟錯：只通知一次失敗的結果，照樣丟出。 */
    @Test
    fun `a throwing launch reports exactly one failure`() {
        val failure = IllegalStateException("launch")
        val fixture = DrawFixture(launch = { _ -> ExhaustiveDrawLaunch { _, _, _, _, _, _ -> throw failure } })

        assertSame(failure, assertFailsWith<IllegalStateException> { fixture.publish() })
        fixture.ownership.drain()

        assertEquals(listOf<ExhaustiveDrawOutcome>(ExhaustiveDrawOutcome.Failed(failure)), fixture.outcomes)
        assertEquals(listOf("scheduled", "ticket", "finished idle"), fixture.events)
    }

    /** 捕捉桌子來源之後佇列已關閉：不接受工作，結果為拒絕。 */
    @Test
    fun `a closed queue refuses after the ticket capture`() {
        val fixture = DrawFixture(
            captureTicket = { fixture ->
                fixture.ownership.queue.close()
                fixture.ticket
            },
        )

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(ExhaustiveDrawOutcome.Refused, fixture.outcome())
        assertTrue("ticket" in fixture.events)
    }

    /** 等待期間換到下一局：略過，帶回同一場同一開局的下一局。 */
    @Test
    fun `a round change while held skips with the next round`() {
        val fixture = DrawFixture(hold = true)
        fixture.publish()
        fixture.ownership.drain()
        val next = fixture.ownership.lookup.host(fixture.venueId, fixture.game.matchId, fixture.game.openingGeneration, roundSerial = fixture.game.tableState.roundSerial + 1)

        fixture.release()

        assertEquals(ExhaustiveDrawOutcome.Skipped(stale = true, currentRoundSerial = next.tableState.roundSerial), fixture.outcome())
        assertTrue("prepare" !in fixture.events)
    }

    /** 等待期間對局已移除：略過，沒有目前的局。 */
    @Test
    fun `a removed match skips without a round`() {
        val fixture = DrawFixture(hold = true)
        fixture.publish()
        fixture.ownership.drain()
        fixture.ownership.lookup.remove(fixture.venueId)

        fixture.release()

        assertEquals(ExhaustiveDrawOutcome.Skipped(stale = true, currentRoundSerial = null), fixture.outcome())
        assertEquals(listOf("scheduled", "ticket", "started", "finished idle"), fixture.events)
    }

    /** 佇列在演出本體開始之前關閉：沒有開始執行本體。 */
    @Test
    fun `closing before the body enters reports not started`() {
        val fixture = DrawFixture(hold = true)
        fixture.publish()
        fixture.ownership.drain()

        fixture.ownership.queue.close()
        fixture.release()

        assertEquals(ExhaustiveDrawOutcome.NotStarted, fixture.outcome())
        assertTrue("body ended" !in fixture.events)
    }

    /** 準備丟錯：記下準備失敗，不揭曉、不擺舞台，演出本體結束照樣通知。 */
    @Test
    fun `a failing preparation skips the reveal and the display`() {
        val failure = IllegalStateException("prepare")
        val fixture = DrawFixture(prepare = { throw failure })

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = failure, prepared = false, revealed = null, staged = false, failure = null),
            actual = fixture.outcome(),
        )
        assertEquals(listOf("scheduled", "ticket", "started", "probe prepare", "prepare", "body ended", "finished idle"), fixture.events)
    }

    /** 沒有捕捉到桌子來源：不揭曉，舞台照擺。 */
    @Test
    fun `a run without a ticket is staged without a reveal`() {
        val fixture = DrawFixture(captureTicket = { null })

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = false, preparationFailure = null, prepared = true, revealed = null, staged = true, failure = null),
            actual = fixture.outcome(),
        )
        assertTrue("reveal" !in fixture.events)
    }

    /** 探針要求不捕捉桌子來源時不捕捉、不揭曉，準備與舞台照常。 */
    @Test
    fun `a probe suppressing the capture skips the capture and the reveal`() {
        val fixture = DrawFixture(suppressCapture = true)

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = false, preparationFailure = null, prepared = true, revealed = null, staged = true, failure = null),
            actual = fixture.outcome(),
        )
        assertTrue("ticket" !in fixture.events && "reveal" !in fixture.events, "${fixture.events}")
    }

    /** 揭曉丟錯只記錄，舞台照擺。 */
    @Test
    fun `a failing reveal is isolated from the display`() {
        val fixture = DrawFixture(reveal = { throw IllegalStateException("reveal") })

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = null, prepared = true, revealed = null, staged = true, failure = null),
            actual = fixture.outcome(),
        )
    }

    /** 揭曉之後擺舞台丟錯：保留揭曉的結果與丟出的例外，只通知一次結果。 */
    @Test
    fun `a failing display keeps the reveal`() {
        val failure = IllegalStateException("display")
        val fixture = DrawFixture(display = { throw failure })

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = null, prepared = true, revealed = fixture.revealedKey, staged = false, failure = failure),
            actual = fixture.outcome(),
        )
        assertEquals(1, fixture.outcomes.size)
    }

    /** 擺好舞台之後才丟錯（例如延長演出時間失敗）：結果保留已擺好、揭曉的結果與丟出的例外。 */
    @Test
    fun `a display failing after placement keeps staged`() {
        val failure = IllegalStateException("extend")
        val fixture = DrawFixture(
            display = { staged ->
                staged()
                throw failure
            },
        )

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = null, prepared = true, revealed = fixture.revealedKey, staged = true, failure = failure),
            actual = fixture.outcome(),
        )
    }

    /** 記下的揭曉身分交給揭曉，它的載入代數出現在通知探針的演出上。 */
    @Test
    fun `the captured identity reaches the reveal and the probes`() {
        val identity = ObserverResultPublication.RevealIdentity(loadGeneration = 7L, matchId = Uuid.random(), openingGeneration = 0L, roundSerial = 0)
        val fixture = DrawFixture(captureIdentity = { identity })

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(listOf<ObserverResultPublication.RevealIdentity?>(identity), fixture.revealedIdentities)
        assertTrue(fixture.loadGenerations.isNotEmpty())
        assertTrue(fixture.loadGenerations.all { it == identity.loadGeneration }, "${fixture.loadGenerations}")
    }

    /** 準備前的探針丟錯時，準備與舞台都不執行，結果記下準備失敗。 */
    @Test
    fun `a probe fault before preparation stops preparation and display`() {
        val failure = IllegalStateException("probe")
        val fixture = DrawFixture(preparationFault = failure)

        fixture.publish()
        fixture.ownership.drain()

        assertEquals(
            expected = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = failure, prepared = false, revealed = null, staged = false, failure = null),
            actual = fixture.outcome(),
        )
        assertTrue("prepare" !in fixture.events && "display" !in fixture.events, "${fixture.events}")
    }

    /**
     * 一次流局演出與它的依賴，各依賴記錄被呼叫的事件。
     *
     * @param hold 為 true 時演出確認局之前停在等待點，直到 [release]。
     * @property captureIdentity 記下揭曉身分。
     * @property captureTicket 捕捉桌子來源，收到這個測試物件。
     * @property prepare 建立請求。
     * @property reveal 揭曉，預設交付接受、回傳 [revealedKey]。
     * @property preparationFault 準備前的探針丟出的例外。null 時不丟。
     * @property suppressCapture 探針是否要求不捕捉桌子來源。
     * @property display 擺舞台的步驟，收到擺好時的通知。
     * @param launch 依歸屬建立排進佇列的方式。
     */
    private class DrawFixture(
        hold: Boolean = false,
        private val captureIdentity: () -> ObserverResultPublication.RevealIdentity? = { null },
        private val captureTicket: (DrawFixture) -> TableStateTicket? = { it.ticket },
        private val prepare: () -> ExhaustiveDrawSettlementPresentationRequest = { REQUEST },
        private val reveal: DrawFixture.() -> RoundResultKey? = { revealedKey },
        private val preparationFault: Throwable? = null,
        private val suppressCapture: Boolean = false,
        private val display: DrawFixture.(staged: () -> Unit) -> Unit = { staged -> staged() },
        launch: (PresentationOwnershipFixture) -> ExhaustiveDrawLaunch<FakeServerThread> = { ExhaustiveDrawLaunch.of(it.ownership) { _, _ -> Uuid.random() } },
    ) {
        /** 演出等待點放行的訊號。 */
        private val released = CompletableDeferred<Unit>()

        /** 佇列與歸屬。 */
        val ownership = PresentationOwnershipFixture(hold = if (hold) { _, _, _ -> released.await() } else null)

        /** 演出的場地。 */
        val venueId: Uuid = ownership.venueId

        /** 產生流局的那一局。 */
        val game: Game = ownership.lookup.host(venueId)

        /** 捕捉到的桌子來源。 */
        val ticket = TableStateTicket(
            tableId = venueId,
            sessionId = Uuid.random(),
            entry = TableLocationEntry(tableId = venueId, location = TableLocation(dimensionId = "minecraft:overworld", x = 0, y = 0, z = 0), revision = 1L),
        )

        /** 正常揭曉時交付接受的局結算。 */
        val revealedKey = RoundResultKey(match = ResultMatchKey(loadGeneration = 1L, matchId = game.matchId), sequence = 0)

        /** 依序發生的事件。結果的事件記下當時整桌是否還忙碌。 */
        val events = mutableListOf<String>()

        /** 通知的結果。 */
        val outcomes = mutableListOf<ExhaustiveDrawOutcome>()

        /** 揭曉收到的身分，依呼叫順序。 */
        val revealedIdentities = mutableListOf<ObserverResultPublication.RevealIdentity?>()

        /** 探針每次收到的演出的載入代數。 */
        val loadGenerations = mutableListOf<Long?>()

        /** 受測物件。 */
        private val presentation = ExhaustiveDrawPresentation(
            probes = WinPresentationProbes().apply { register(RecordingProbe()) },
            captureIdentity = { _, _, _, _ -> captureIdentity() },
            captureTicket = { _ ->
                events += "ticket"
                captureTicket(this)
            },
            reveal = { identity, _, _, _ ->
                events += "reveal"
                revealedIdentities += identity
                reveal()
            },
            launch = launch(ownership),
        )

        /** 發布流局演出。 */
        fun publish() = presentation.publish(
            venueId = venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            preparation = {
                events += "prepare"
                prepare()
            },
        ) { _, _, _, _, staged ->
            events += "display"
            display {
                events += "staged"
                staged()
            }
        }

        /** 放行等待點並處理佇列。 */
        fun release() {
            released.complete(Unit)
            ownership.drain()
        }

        /**
         * 唯一通知的結果。
         *
         * @return 結果。
         */
        fun outcome(): ExhaustiveDrawOutcome = outcomes.single()

        /** 記錄探針通知的探針。 */
        private inner class RecordingProbe : WinPresentationProbe {
            override fun exhaustiveDrawScheduled(publication: ExhaustiveDrawPublication) {
                events += "scheduled"
                loadGenerations += publication.loadGeneration
            }

            override fun exhaustiveDrawStarted(publication: ExhaustiveDrawPublication) {
                events += "started"
                loadGenerations += publication.loadGeneration
            }

            override fun suppressesExhaustiveDrawCapture(publication: ExhaustiveDrawPublication): Boolean = suppressCapture

            override fun beforeExhaustiveDrawPreparation(publication: ExhaustiveDrawPublication) {
                events += "probe prepare"
                loadGenerations += publication.loadGeneration
                preparationFault?.let { throw it }
            }

            override fun exhaustiveDrawBodyEnded(publication: ExhaustiveDrawPublication) {
                events += "body ended"
                loadGenerations += publication.loadGeneration
            }

            override fun exhaustiveDrawFinished(publication: ExhaustiveDrawPublication, outcome: ExhaustiveDrawOutcome) {
                loadGenerations += publication.loadGeneration
                events += if (ownership.busyTracker.isBusy(venueId)) "finished busy" else "finished idle"
                outcomes += outcome
            }

            override fun exhaustiveDrawPublicationFailed(tableId: Uuid, failure: Throwable) {
                events += "publication failed"
            }
        }
    }

    private companion object {
        /** 測試的流局結算請求。 */
        val REQUEST = ExhaustiveDrawSettlementPresentationRequest(
            reasonId = "mahjongcraft:test",
            afterWins = false,
            earlierWinSettlements = emptyList(),
            players = listOf(
                element = ExhaustiveDrawSettlementPlayerPresentation(
                    ranking = ScoreRankingPlayer(
                        playerId = Uuid.random(),
                        seatIndex = 0,
                        isAi = false,
                        previousScore = 25000,
                        currentScore = 25000,
                        previousRank = 1,
                        currentRank = 1,
                    ),
                    seatWind = Wind.EAST,
                    handTileIds = emptyList(),
                    drawnTileId = null,
                    handDisclosure = ExhaustiveDrawHandDisclosure.CONCEALED,
                    revealedHandTileIds = emptyList(),
                    waitingTiles = emptyList(),
                    statusId = null,
                ),
            ),
        )
    }
}
