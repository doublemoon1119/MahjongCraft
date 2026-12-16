package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlin.uuid.Uuid

/**
 * 流局結算的演出：記下揭曉身分、排定演出、捕捉桌子來源、準備請求、揭曉結果，再交給 [ExhaustiveDrawDisplay] 擺出舞台。
 *
 * - 確認場地仍是產生流局的那一局之後才準備請求，不符時不準備、不揭曉。
 * - 準備丟錯時記錄警告，略過這次的揭曉與舞台；揭曉丟錯只記錄，不擋舞台。
 * - 每次排定都以 [WinPresentationProbes.exhaustiveDrawFinished] 通知一個結果，見 [ExhaustiveDrawOutcome]；
 *   演出本體結束時先通知 [WinPresentationProbes.exhaustiveDrawBodyEnded]。
 *
 * @param W 執行演出的伺服器執行緒。
 * @property probes 開發工具的探針。
 * @property captureIdentity 記下揭曉身分，參數依序是場地、場次、開局世代與局。場地已不是這一局時為 null。
 * @property captureTicket 捕捉場地目前的桌子來源。沒有時為 null。
 * @property reveal 揭曉流局結果，回傳結果交付接受的局結算；沒有揭曉時為 null。
 * @property launch 把演出排進這一局的演出佇列。
 */
internal class ExhaustiveDrawPresentation<W : PresentationServerThread>(
    private val probes: WinPresentationProbes,
    private val captureIdentity: (venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int) -> ObserverResultPublication.RevealIdentity?,
    private val captureTicket: (venueId: Uuid) -> TableStateTicket?,
    private val reveal: (
        identity: ObserverResultPublication.RevealIdentity?,
        ticket: TableStateTicket,
        game: Game,
        request: ExhaustiveDrawSettlementPresentationRequest,
    ) -> RoundResultKey?,
    private val launch: ExhaustiveDrawLaunch<W>,
) {
    private val logger = mahjongCraftLogger(ExhaustiveDrawPresentation::class)

    /**
     * 記下揭曉身分並排定演出。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param openingGeneration 產生流局的開局世代。
     * @param roundSerial 產生流局的局。
     * @param preparation 建立流局結算請求。
     * @param display 揭曉之後擺出舞台。
     * @throws Throwable 記下身分或排定時同步丟出的例外照樣丟出：記下身分丟出時通知發布失敗，之後丟出時通知結果為失敗。
     */
    fun publish(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
        display: ExhaustiveDrawDisplay<W>,
    ) {
        val identity = try {
            captureIdentity(venueId, matchId, openingGeneration, roundSerial)
        } catch (failure: Throwable) {
            probes.exhaustiveDrawPublicationFailed(venueId, failure)
            throw failure
        }
        val publication = ExhaustiveDrawPublication(
            tableId = venueId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = roundSerial,
            loadGeneration = identity?.loadGeneration,
        )
        try {
            schedule(publication, identity, preparation, display)
        } catch (failure: Throwable) {
            probes.exhaustiveDrawFinished(publication, ExhaustiveDrawOutcome.Failed(failure))
            throw failure
        }
    }

    /**
     * 排定 [publish] 的演出工作，工作結算時通知結果。
     *
     * @param publication 這次演出。
     * @param identity 排定時記下的揭曉身分。場地已不是這一場時為 null。
     * @param preparation 建立流局結算請求。
     * @param display 揭曉之後擺出舞台。
     */
    private fun schedule(
        publication: ExhaustiveDrawPublication,
        identity: ObserverResultPublication.RevealIdentity?,
        preparation: ExhaustiveDrawSettlementPreparation,
        display: ExhaustiveDrawDisplay<W>,
    ) {
        val venueId = publication.tableId
        probes.exhaustiveDrawScheduled(publication)
        val ticket = if (probes.suppressesExhaustiveDrawCapture(publication)) null else captureTicket(venueId)
        // 每次執行準備都先經過探針，開發工具看到的就是實際建立請求的次數。
        val observedPreparation = if (probes.isActive) {
            ExhaustiveDrawSettlementPreparation {
                probes.beforeExhaustiveDrawPreparation(publication)
                preparation.prepare()
            }
        } else {
            preparation
        }
        val progress = ExhaustiveDrawProgress()
        val settled = launch.launch(
            publication = publication,
            onAccepted = { progress.accepted = true },
            onStart = { probes.exhaustiveDrawStarted(publication) },
            onStale = { current ->
                progress.staleRoundSerial = current
                    ?.takeIf { it.matchId == publication.matchId && it.openingGeneration == publication.openingGeneration }
                    ?.tableState
                    ?.roundSerial
                progress.stale = true
            },
            onSkipped = { progress.skipped = true },
        ) { world, presentationKey, game ->
            val ran = ExhaustiveDrawOutcome.Ran(
                captured = ticket != null,
                preparationFailure = null,
                prepared = false,
                revealed = null,
                staged = false,
                failure = null,
            )
            progress.ran = ran
            try {
                val request = try {
                    observedPreparation.prepare()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (cause: Exception) {
                    progress.ran = ran.copy(preparationFailure = cause)
                    logger.warn("Skipped the exhaustive draw settlement for game {} because preparing it failed", venueId, cause)
                    return@launch
                }
                progress.ran = ran.copy(prepared = true)
                ticket?.let { revealIsolated(venueId) { progress.ran = progress.ran?.copy(revealed = reveal(identity, it, game, request)) } }
                display.show(world = world, presentationKey = presentationKey, game = game, request = request) {
                    progress.ran = progress.ran?.copy(staged = true)
                }
            } catch (failure: Throwable) {
                progress.ran = progress.ran?.copy(failure = failure)
                throw failure
            } finally {
                probes.exhaustiveDrawBodyEnded(publication)
            }
        }
        settled.invokeOnCompletion { probes.exhaustiveDrawFinished(publication, progress.outcome()) }
    }

    /**
     * 揭曉結果。一般例外只記錄，演出照常進行；取消例外照常往外丟。
     *
     * @param venueId 場地。
     * @param reveal 揭曉。
     */
    private inline fun revealIsolated(venueId: Uuid, reveal: () -> Unit) {
        try {
            reveal()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Revealing the round result for game {} failed; the presentation continues (step: {})", venueId, OPERATION, cause)
        }
    }

    internal companion object {
        /** 演出佇列與診斷記錄使用的名稱。 */
        const val OPERATION = "publishExhaustiveDrawSettlement"
    }
}

/**
 * 把流局演出排進一局的演出佇列，見 [TablePresentationOwnership.launchForRound]。
 *
 * @param W 執行演出的伺服器執行緒。
 */
internal fun interface ExhaustiveDrawLaunch<W : PresentationServerThread> {
    /**
     * 排進演出佇列。
     *
     * @param publication 這次演出。
     * @param onAccepted 佇列接受工作時、這個呼叫返回之前執行。
     * @param onStart 項目開始時執行。
     * @param onStale 確認局時場地已不是這一局時執行，收到場地當下的對局。
     * @param onSkipped 開始後沒有執行 [block] 時執行。
     * @param block 確認過局之後在伺服器執行緒執行，收到伺服器、表演識別碼（場地已不是這一場時為 null）與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun launch(
        publication: ExhaustiveDrawPublication,
        onAccepted: () -> Unit,
        onStart: () -> Unit,
        onStale: (Game?) -> Unit,
        onSkipped: () -> Unit,
        block: (W, Uuid?, Game) -> Unit,
    ): Job

    companion object {
        /**
         * 排進 [ownership] 這一局的佇列，整桌忙碌到結算；加入時以 [admit] 取得表演識別碼。
         *
         * @param W 執行演出的伺服器執行緒。
         * @param ownership 演出佇列的歸屬。
         * @param admit 取得場地這一場的表演識別碼，參數依序是場地與場次。場地已不是這一場時為 null。
         * @return 排進佇列的方式。
         */
        fun <W : PresentationServerThread> of(ownership: TablePresentationOwnership<W>, admit: (venueId: Uuid, matchId: Uuid) -> Uuid?): ExhaustiveDrawLaunch<W> = ExhaustiveDrawLaunch { publication, onAccepted, onStart, onStale, onSkipped, block ->
            ownership.launchForRound(
                venueId = publication.tableId,
                matchId = publication.matchId,
                openingGeneration = publication.openingGeneration,
                roundSerial = publication.roundSerial,
                operation = ExhaustiveDrawPresentation.OPERATION,
                blocksTable = true,
                capture = { admit(publication.tableId, publication.matchId) },
                onAccepted = onAccepted,
                onStart = onStart,
                onStale = onStale,
                onSkipped = onSkipped,
                block = block,
            )
        }
    }
}

/**
 * 揭曉之後擺出流局舞台。
 *
 * @param W 執行演出的伺服器執行緒。
 */
internal fun interface ExhaustiveDrawDisplay<W : PresentationServerThread> {
    /**
     * 擺出舞台。擺好之後、延長演出時間之前呼叫 [staged]。
     *
     * @param world 伺服器。
     * @param presentationKey 表演識別碼。場地已不是這一場時為 null。
     * @param game 確認過的對局。
     * @param request 準備好的請求。
     * @param staged 舞台擺好時呼叫。
     */
    fun show(world: W, presentationKey: Uuid?, game: Game, request: ExhaustiveDrawSettlementPresentationRequest, staged: () -> Unit)
}

/**
 * [ExhaustiveDrawPresentation] 一次演出走到哪裡，在工作結算時換成 [ExhaustiveDrawOutcome]。佇列在伺服器執行緒以外結算時也從那裡讀取，
 * 欄位都是 volatile。
 */
internal class ExhaustiveDrawProgress {
    /** 佇列是否接受了工作。 */
    @Volatile
    var accepted = false

    /** 開始後確認局時是否略過。 */
    @Volatile
    var skipped = false

    /** 確認局時場地是否已不是這一局。 */
    @Volatile
    var stale = false

    /** [stale] 時場地目前的局，只在仍是同一場、同一開局時有值。 */
    @Volatile
    var staleRoundSerial: Int? = null

    /** 確認過局之後的進度。沒有走到確認過局時為 null。 */
    @Volatile
    var ran: ExhaustiveDrawOutcome.Ran? = null

    /**
     * 目前的結果。
     *
     * @return 依目前進度的結果。
     */
    fun outcome(): ExhaustiveDrawOutcome = ran ?: when {
        !accepted -> ExhaustiveDrawOutcome.Refused
        skipped -> ExhaustiveDrawOutcome.Skipped(stale = stale, currentRoundSerial = staleRoundSerial)
        else -> ExhaustiveDrawOutcome.NotStarted
    }
}
