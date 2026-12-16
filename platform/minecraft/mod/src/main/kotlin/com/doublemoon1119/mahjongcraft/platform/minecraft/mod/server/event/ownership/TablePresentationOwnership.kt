package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationBatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSubmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationQueue
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * 對局呈現工作的場次歸屬，以及加入存檔呈現佇列的入口。
 *
 * - 每份工作屬於「場地 + 場次」，加入 [queue] 成為一個項目。項目依加入順序在伺服器執行緒開始，開始之後各自執行。
 * - 要阻擋整桌的工作在加入時同步取得忙碌標記，項目結算時釋放；沒有被接受時當場釋放。
 * - 歸屬確認場地仍是這一場，不符就略過。牌牆、擲骰、發牌、桌況步驟與清牌另外屬於一個開局：帶開局世代的方法同時確認
 *   場地目前的對局仍是這個開局。
 * - 寫入在佇列的效果區段內執行，區段的條件就是歸屬確認：
 *   - 不掛起的工作整段一個區段，只在區段內確認歸屬。
 *   - 中途要等待的工作（[launchSuspending]）開始時先確認一次，之後每一段寫入各自一個區段，各自再確認。
 *   - 開局項目與不限定場次的工作自己包區段。
 * - 佇列截止之後不再開始新的區段；有上限的放棄不等已在執行的區段，那個區段可能在放棄之後才結束。
 * - 開局的座位、牌牆、擲骰、發牌以 [submitOpening] 加入，自己決定何時等待 holds 與確認歸屬；佇列依加入順序開始項目，
 *   所以後發布的項目不會越過先發布的項目，即使後發布的呼叫本身就在伺服器執行緒上。
 * - 帶擷取（`capture`）的加入在佇列的加入準備內擷取，與開局項目的安裝有先後順序，所以擷取到的是加入當下的確切狀態。
 * - 屬於場次的工作（[launch]、[launchSuspending]、[launchForRound]）在加入準備內記下場地目前的重建識別碼（[activations]），
 *   每次確認歸屬時場地的識別碼必須仍是它：加入時場地不可用，或之後桌子消失、重建過，工作都略過。不限定場次的工作與開局項目不記。
 *
 * @param W 呈現佇列擷取的伺服器執行緒型別。
 * @property queue 存檔的呈現佇列。
 * @property matchLookup 查詢場地目前的對局。
 * @property busyTracker 加入時取得的忙碌標記。
 * @property holds 工作確認歸屬前的等待點，供開發工具固定工作之間的先後。沒有登記時不等待。
 * @property settlementListeners 以 [launch]、[launchSuspending] 與 [launchForRound] 加入的工作結算時通知開發工具。
 * @property activations 場地目前的重建識別碼。
 * @property outstanding 各場地加入後還沒結算的工作，三種加入方式都計入。
 */
class TablePresentationOwnership<W : PresentationServerThread>(
    private val queue: TablePresentationQueue<W>,
    private val matchLookup: PresentationMatchLookup,
    private val busyTracker: TablePresentationBusyTracker,
    private val holds: TablePresentationHolds,
    private val settlementListeners: TablePresentationSettlementListeners,
    private val activations: TableActivations,
    val outstanding: OutstandingVenueWork = OutstandingVenueWork(),
) {
    /** 記錄因場次不符而略過的工作與被拒絕的加入。 */
    private val logger = mahjongCraftLogger(TablePresentationOwnership::class)

    /**
     * 場地目前是否就是 [matchId] 這一場。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @return 場地目前的對局屬於 [matchId] 時為 true。
     */
    fun hosts(venueId: Uuid, matchId: Uuid): Boolean = ownedGame(venueId, matchId) != null

    /**
     * 場地目前是否就是 [matchId] 這一場的 [openingGeneration] 這個開局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @return 場地目前的對局屬於這個開局時為 true。
     */
    fun hosts(venueId: Uuid, matchId: Uuid, openingGeneration: Long): Boolean = ownedGame(venueId, matchId, openingGeneration) != null

    /**
     * 場地目前屬於 [matchId] 的對局。同一段工作只用這一份對局取桌況，不再按場地讀第二次。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @return 場地目前的對局。場地已沒有對局或換成別場時為 null。
     */
    fun ownedGame(venueId: Uuid, matchId: Uuid): Game? = matchLookup.currentGame(venueId)?.takeIf { it.matchId == matchId }

    /**
     * 場地目前屬於 [matchId] 這一場、[openingGeneration] 這個開局的對局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @return 場地目前的對局。場地已沒有對局、換成別場或換成另一個開局時為 null。
     */
    fun ownedGame(venueId: Uuid, matchId: Uuid, openingGeneration: Long): Game? = ownedGame(venueId, matchId)?.takeIf { it.openingGeneration == openingGeneration }

    /**
     * 場地目前屬於 [matchId] 這一場、[openingGeneration] 這個開局、[roundSerial] 這一局的對局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param roundSerial 工作所屬的局（`TableState.roundSerial`）。
     * @return 場地目前的對局。場地已沒有對局、換成別場、另一個開局或下一局時為 null。
     */
    fun ownedRound(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): Game? = ownedGame(venueId, matchId, openingGeneration)?.takeIf { it.tableState.roundSerial == roundSerial }

    /**
     * 場地目前的對局，供不屬於特定一場的環境刷新在執行時決定要畫哪一場。
     *
     * @param venueId 場地。
     * @return 場地目前的對局。沒有對局時為 null。
     */
    fun currentGame(venueId: Uuid): Game? = matchLookup.currentGame(venueId)

    /**
     * 加入屬於 [matchId] 的工作。開始時場地已不是這一場就略過。
     *
     * - [blocksTable] 為 true 時，加入當下同步取得忙碌標記，項目結算時釋放；沒有被接受時當場釋放。
     * - [block] 在一個效果區段內執行，區段的條件就是場地仍是這一場；收到確認時取得的對局。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param block 要在伺服器執行緒執行的不掛起工作，收到擷取的伺服器與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun launch(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        block: (W, Game) -> Unit,
    ): Job = launch(
        venueId = venueId,
        matchId = matchId,
        operation = operation,
        blocksTable = blocksTable,
        capture = {},
    ) { world, _, game -> block(world, game) }

    /**
     * 加入屬於 [matchId] 的工作，並在加入準備內（等待 holds 之前）擷取 [capture]。其餘同 [launch]。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param capture 在佇列鎖內執行，不存取世界，例如取得桌子目前的表演識別碼（沒有時建立）。
     * @param block 要在伺服器執行緒執行的不掛起工作，收到擷取的伺服器、擷取的內容與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun <T> launch(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        capture: () -> T,
        block: (W, T, Game) -> Unit,
    ): Job = submitOwned(
        venueId = venueId,
        matchId = matchId,
        operation = operation,
        blocksTable = blocksTable,
        owned = { ownedGame(venueId, matchId) },
        checkAtStart = false,
        onStart = {},
        capture = capture,
    ) { work, captured -> work.effectOrSkip(venueId, matchId, operation) { game -> block(work.world, captured, game) } }

    /**
     * 加入屬於 [matchId] 這一場、[openingGeneration] 這個開局的工作。開始時場地已不是這個開局就略過；區段的條件同時確認開局。
     * 其餘同 [launch]。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param block 要在伺服器執行緒執行的不掛起工作，收到擷取的伺服器與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun launch(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        blocksTable: Boolean,
        block: (W, Game) -> Unit,
    ): Job = launch(
        venueId = venueId,
        matchId = matchId,
        openingGeneration = openingGeneration,
        operation = operation,
        blocksTable = blocksTable,
        capture = {},
    ) { world, _, game -> block(world, game) }

    /**
     * 加入屬於 [matchId] 這一場、[openingGeneration] 這個開局的工作，並在加入準備內擷取 [capture]。其餘同 [launch]。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param capture 在佇列鎖內執行，只讀取狀態。
     * @param block 要在伺服器執行緒執行的不掛起工作，收到擷取的伺服器、擷取的內容與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun <T> launch(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        blocksTable: Boolean,
        capture: () -> T,
        block: (W, T, Game) -> Unit,
    ): Job = submitOwned(
        venueId = venueId,
        matchId = matchId,
        operation = operation,
        blocksTable = blocksTable,
        owned = { ownedGame(venueId, matchId, openingGeneration) },
        checkAtStart = false,
        onStart = {},
        capture = capture,
    ) { work, captured -> work.effectOrSkip(venueId, matchId, operation) { game -> block(work.world, captured, game) } }

    /**
     * 加入屬於 [matchId] 這一場、[openingGeneration] 這個開局、[roundSerial] 這一局的工作，並在加入準備內擷取 [capture]。
     * 開始時場地已不是這一局就略過，不讀新一局的桌況；區段的條件同時確認局。其餘同 [launch]。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param roundSerial 工作所屬的局（`TableState.roundSerial`）。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param capture 在佇列鎖內執行，只讀取狀態。
     * @param onAccepted 佇列接受工作時、這個呼叫返回之前執行。佇列沒有接受時不執行。
     * @param onStart 項目開始時、等待 holds 之前執行。
     * @param onStale 確認局時場地已不是這一局時執行，收到確認當下場地的對局（沒有對局時為 null）。之後 [block] 不執行。
     * @param onSkipped 開始後確認局時場地已不是這一局，或佇列已不允許這份工作，[block] 不執行時執行。
     * @param block 要在伺服器執行緒執行的不掛起工作，收到擷取的伺服器、擷取的內容與確認過的對局。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun <T> launchForRound(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        operation: String,
        blocksTable: Boolean,
        capture: () -> T,
        onAccepted: () -> Unit = {},
        onStart: () -> Unit = {},
        onStale: (Game?) -> Unit = {},
        onSkipped: () -> Unit = {},
        block: (W, T, Game) -> Unit,
    ): Job = submitOwned(
        venueId = venueId,
        matchId = matchId,
        operation = operation,
        blocksTable = blocksTable,
        owned = { ownedRound(venueId, matchId, openingGeneration, roundSerial) ?: null.also { onStale(currentGame(venueId)) } },
        checkAtStart = false,
        onStart = onStart,
        capture = capture,
        onAccepted = onAccepted,
    ) { work, captured ->
        if (!work.effectOrSkip(venueId, matchId, operation) { game -> block(work.world, captured, game) }) onSkipped()
    }

    /**
     * 加入屬於 [matchId] 這一場、[openingGeneration] 這個開局、中途要等待的工作。開始時場地已不是這個開局就略過。
     *
     * - 每一段寫入經 [OwnedPresentationWork.effect]，在效果區段內再確認一次仍是這個開局。
     * - 忙碌標記同 [launch]。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param onStart 項目開始時、等待 holds 之前執行，例如擷取這時已存在的依賴。
     * @param block 要在伺服器執行緒執行的工作。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun launchSuspending(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        blocksTable: Boolean,
        onStart: () -> Unit = {},
        block: suspend (OwnedPresentationWork<W>) -> Unit,
    ): Job = launchSuspending(
        venueId = venueId,
        matchId = matchId,
        openingGeneration = openingGeneration,
        operation = operation,
        blocksTable = blocksTable,
        onStart = onStart,
        capture = {},
    ) { work, _ -> block(work) }

    /**
     * 同 [launchSuspending]，另外在加入準備內（等待 holds 之前）擷取 [capture]。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param onStart 項目開始時、等待 holds 之前執行，例如擷取這時已存在的依賴。
     * @param capture 在佇列鎖內執行，不存取世界，例如取得桌子目前的表演識別碼（沒有時建立）。
     * @param block 要在伺服器執行緒執行的工作，收到擷取的內容。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    fun <T> launchSuspending(
        venueId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        blocksTable: Boolean,
        onStart: () -> Unit = {},
        capture: () -> T,
        block: suspend (OwnedPresentationWork<W>, T) -> Unit,
    ): Job = submitOwned(
        venueId = venueId,
        matchId = matchId,
        operation = operation,
        blocksTable = blocksTable,
        owned = { ownedGame(venueId, matchId, openingGeneration) },
        checkAtStart = true,
        onStart = onStart,
        capture = capture,
    ) { work, captured -> block(work, captured) }

    /**
     * 加入不限定場次的工作，例如桌子環境改變後的重新整理。工作在伺服器執行緒開始時才自己決定要處理哪一場。
     *
     * @param venueId 場地。
     * @param operation 診斷記錄使用的名稱。
     * @param block 要在伺服器執行緒執行的工作，收到項目的佇列環境，寫入自己經效果區段。
     */
    fun launchForVenue(venueId: Uuid, operation: String, block: (PresentationEntryContext<W>) -> Unit) {
        launchForVenue(venueId, operation, capture = {}) { context, _ -> block(context) }
    }

    /**
     * 加入不限定場次的工作，並在加入準備內擷取 [capture]，例如回房清桌擷取加入當下的開局控制。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param operation 診斷記錄使用的名稱。
     * @param capture 在佇列鎖內執行，只讀取狀態。
     * @param block 要在伺服器執行緒執行的工作，收到項目的佇列環境與擷取的內容，寫入自己經效果區段。
     */
    fun <T> launchForVenue(venueId: Uuid, operation: String, capture: () -> T, block: (PresentationEntryContext<W>, T) -> Unit) {
        val batch = PresentationBatch.current()
        val submission = queue.submitDetailed(operation) { preparation ->
            val outstandingWork = outstanding.begin(venueId, preparation, operation)
            val captured = capture()
            PresentationAdmission<W>(
                body = { context ->
                    block(context, captured)
                    outstandingWork.finished()
                },
                settlement = listOf(outstandingWork.settlement),
            ).trackedBy(batch)
        }
        if (submission != PresentationSubmission.ACCEPTED) {
            if (submission == PresentationSubmission.CLOSED) batch?.noteClosed()
            logger.debug("The presentation queue refused work for venue {} (operation: {})", venueId, operation)
        }
    }

    /**
     * 加入開局的一個項目（座位、牌牆、擲骰或發牌）。項目自己決定何時等待 holds、何時確認歸屬，並自己補完依賴結果。
     *
     * - [prepare] 在佇列鎖內執行，回傳 null 表示不加入。[blocksTable] 為 true 時先取得忙碌標記，項目結算時釋放；
     *   沒有被接受時當場釋放。
     * - 項目的結算動作在忙碌標記釋放之前執行。
     *
     * @param venueId 場地。
     * @param matchId 項目所屬場次，也是忙碌標記所屬的場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param prepare 建立項目內容。
     * @return 項目被接受時為 true。
     */
    internal fun submitOpening(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        prepare: () -> OpeningAdmission<W>?,
    ): Boolean {
        val batch = PresentationBatch.current()
        val submission = queue.submitDetailed(operation) { preparation ->
            val lease = if (blocksTable) busyTracker.beginPending(venueId, matchId, operation) else null
            lease?.let { preparation.onRollback("release the busy lease of $operation") { it.complete() } }
            val outstandingWork = outstanding.begin(venueId, preparation, operation)
            val opening = prepare() ?: return@submitDetailed null
            PresentationAdmission(
                body = { context ->
                    opening.body(context) { holds.await(venueId, matchId, operation) }
                    outstandingWork.finished()
                },
                settlement = opening.settlement + listOfNotNull(
                    lease?.let { PresentationSettlementAction("release the busy lease of $operation", worldAffine = false) { it.complete() } },
                    outstandingWork.settlement,
                ),
                publish = opening.publish,
                onClaim = opening.onClaim,
            ).trackedBy(batch)
        }
        if (submission == PresentationSubmission.CLOSED) batch?.noteClosed()
        val accepted = submission == PresentationSubmission.ACCEPTED
        if (!accepted) logger.debug("The presentation queue refused opening work for venue {} (operation: {})", venueId, operation)
        return accepted
    }

    /**
     * 以效果區段執行不掛起的工作；區段沒有執行時記錄略過。
     *
     * @param venueId 場地。
     * @param matchId 工作所屬場次。
     * @param operation 診斷記錄使用的名稱。
     * @param block 收到確認過的對局。
     * @return 區段是否執行。
     */
    private fun OwnedPresentationWork<W>.effectOrSkip(venueId: Uuid, matchId: Uuid, operation: String, block: (Game) -> Unit): Boolean {
        val ran = effect(block)
        if (!ran) {
            logger.debug("Skipped a presentation of another match or opening, or one the queue no longer allows: venueId={} matchId={} operation={}", venueId, matchId, operation)
        }
        return ran
    }

    /**
     * [launch] 與 [launchSuspending] 的共用實作。
     *
     * @param T 擷取的內容。
     * @param venueId 場地。
     * @param matchId 工作所屬場次，也是忙碌標記所屬的場次。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     * @param blocksTable 是否在加入至結算期間讓整桌忙碌。
     * @param owned 取得確認過的對局。不屬於這份工作時回傳 null。每個效果區段內確認一次。
     * @param checkAtStart 是否在 holds 之後、[block] 之前先確認一次，不符就略過。
     * @param onStart 項目開始時、等待 holds 之前執行。
     * @param capture 在佇列鎖內執行，只讀取狀態。
     * @param onAccepted 佇列接受工作時、這個呼叫返回之前執行。
     * @param block 開始時確認過歸屬之後執行的工作。
     * @return 項目結算時完成的工作。沒有被接受時已完成。
     */
    private fun <T> submitOwned(
        venueId: Uuid,
        matchId: Uuid,
        operation: String,
        blocksTable: Boolean,
        owned: () -> Game?,
        checkAtStart: Boolean,
        onStart: () -> Unit,
        capture: () -> T,
        onAccepted: () -> Unit = {},
        block: suspend (OwnedPresentationWork<W>, T) -> Unit,
    ): Job {
        val settled = Job()
        val batch = PresentationBatch.current()
        val submission = try {
            queue.submitDetailed(operation) { preparation ->
                val lease = if (blocksTable) busyTracker.beginPending(venueId, matchId, operation) else null
                lease?.let { preparation.onRollback("release the busy lease of $operation") { it.complete() } }
                val outstandingWork = outstanding.begin(venueId, preparation, operation)
                val captured = capture()
                val activation = activations.current(venueId)
                val ownedNow = { if (activation != null && activations.current(venueId) == activation) owned() else null }
                var failure: Throwable? = null
                PresentationAdmission(
                    body = @Suppress("SuspendFunSwallowedCancellation") { context ->
                        // 記下本體丟出的例外（含取消）給結算通知，再把同一個例外往外丟，取消沒有被吞掉。
                        try {
                            onStart()
                            holds.await(venueId, matchId, operation)
                            if (checkAtStart && ownedNow() == null) {
                                logger.debug("Skipped a presentation of another match or opening: venueId={} matchId={} operation={}", venueId, matchId, operation)
                            } else {
                                block(OwnedPresentationWork(context, ownedNow), captured)
                            }
                            outstandingWork.finished()
                        } catch (thrown: Throwable) {
                            failure = thrown
                            throw thrown
                        }
                    },
                    settlement = listOfNotNull(
                        lease?.let { PresentationSettlementAction("release the busy lease of $operation", worldAffine = false) { it.complete() } },
                        outstandingWork.settlement,
                        PresentationSettlementAction("notify the settlement of $operation", worldAffine = false) {
                            settlementListeners.notifySettled(venueId, matchId, operation, failure)
                        },
                        PresentationSettlementAction("complete $operation", worldAffine = false) { settled.complete() },
                    ),
                ).trackedBy(batch)
            }
        } catch (fatal: Throwable) {
            settled.complete()
            throw fatal
        }
        if (submission == PresentationSubmission.CLOSED) batch?.noteClosed()
        if (submission == PresentationSubmission.ACCEPTED) {
            onAccepted()
        } else {
            logger.debug("The presentation queue refused work for venue {} (operation: {})", venueId, operation)
            try {
                settlementListeners.notifySettled(venueId, matchId, operation, failure = null)
            } catch (cause: Exception) {
                logger.error("Notifying the refusal of presentation work '{}' failed", operation, cause)
            } finally {
                // 拒絕時撤銷已先放掉忙碌標記，通知之後才完成，與接受後的結算順序相同。
                settled.complete()
            }
        }
        return settled
    }

    /**
     * 提交時有進行中的 [PresentationBatch] 時，讓項目被接受時登記為它的成員：在提交回呼的最後登記，本體記錄開始與例外，
     * 最後一個結算動作回報。沒有批次時原樣回傳。
     *
     * @receiver 項目原本的內容。
     * @param batch 提交時進行中的批次。
     * @return 追蹤後的內容。
     */
    private fun PresentationAdmission<W>.trackedBy(batch: PresentationBatch?): PresentationAdmission<W> {
        batch ?: return this
        val original = this
        val member = AtomicReference<PresentationBatch.Member?>()
        return PresentationAdmission(
            body = { context -> checkNotNull(member.get()) { "Batch member is not registered" }.run { original.body(context) } },
            settlement = original.settlement + PresentationSettlementAction("report to the presentation batch", worldAffine = false) {
                member.get()?.settle()
            },
            publish = {
                original.publish()
                member.set(batch.register())
            },
            onClaim = original.onClaim,
        )
    }
}
