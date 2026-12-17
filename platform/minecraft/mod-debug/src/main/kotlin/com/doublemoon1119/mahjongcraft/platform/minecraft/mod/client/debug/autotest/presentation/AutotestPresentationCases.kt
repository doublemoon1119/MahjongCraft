package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.MatchOwnedTableProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.worldTime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TableOwnedPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationEntitySpawn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugRecordingMark
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecording
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import java.lang.ref.WeakReference
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 執行一步收拾，一般例外記為失敗的檢查，取消照常往外丟。
 *
 * @param T 結果的型別。
 * @param name 案例名稱。
 * @param step 收拾步驟的名稱。
 * @param block 收拾內容。
 * @return 結果。丟出一般例外時為 null。
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun <T> AutotestContext.cleanupStep(name: String, step: String, block: suspend () -> T): T? = try {
    block()
} catch (cause: CancellationException) {
    throw cause
} catch (cause: Exception) {
    check("[$name] The cleanup can $step", false, cause.toString())
    null
}

/**
 * 同步界線：伺服器在下一個遊戲刻結束時，在牌桌旁播一個對照聲音，等客戶端收到。
 *
 * - 呼叫之前伺服器已做的變化，包括實體追蹤在那一刻送出的封包，客戶端都已處理。
 * - 還在排隊、尚未送出的發布（例如還在等演出佇列的牌桌狀態）不在保證內，呼叫端要先等到它送出。
 *
 * @return 收到對照聲音時為 true。
 */
internal suspend fun AutotestContext.awaitSyncBoundary(): Boolean {
    val baseline = syncSoundCount()
    // 在下一個遊戲刻結束時才播：那一刻的實體追蹤已把之前的實體變化送出，對照聲音排在它們之後。
    onServer { server -> SyncChime.request(AutotestWorldServices.runtime(server)) }
    return waitUntil { syncSoundCount() > baseline }
}

/**
 * 同步界線的對照聲音：每個存檔的執行環境只登記一個遊戲刻結束的監聽，要求之後的第一個遊戲刻結束時播一次。只在伺服器執行緒上使用。
 */
private object SyncChime {
    /** 已登記監聽的執行環境。存檔換掉後不保留舊的。 */
    private var registeredFor: WeakReference<WorldRuntime>? = null

    /** 下一個遊戲刻結束時是否要播。 */
    private var requested = false

    /**
     * 要求在下一個遊戲刻結束時播一次。
     *
     * @param runtime 目前存檔的執行環境。
     */
    fun request(runtime: WorldRuntime) {
        if (registeredFor?.get() !== runtime) {
            registeredFor = WeakReference(runtime)
            requested = false
            runtime.events.onServerTickEnd { server ->
                if (requested && registeredFor?.get() === runtime) {
                    requested = false
                    server.overworld().playSound(null, AutotestTable.POSITION, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1f)
                }
            }
        }
        requested = true
    }
}

/**
 * 客戶端記下的對照聲音次數。
 *
 * @return 次數。
 */
private fun syncSoundCount(): Int = AutotestRuntime.peekSounds().count { it.soundId == SYNC_SOUND_ID }

/** 客戶端收到、含有局結算玩家行的訊息則數。一則局結算訊息算一則。 */
internal fun roundResultLines(): Int = AutotestRuntime.peekChat().count { it.mentionsKey(MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE) }

/**
 * 這則訊息、後接的部分、翻譯參數或滑鼠移上去時顯示的說明文字中，是否有部分使用 [key] 翻譯。
 *
 * @param key 翻譯鍵。
 * @return 使用時為 true。
 */
private fun Component.mentionsKey(key: String): Boolean = (contents as? TranslatableContents)?.key == key ||
    (contents as? TranslatableContents)?.args.orEmpty().any { it is Component && it.mentionsKey(key) } ||
    style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT)?.mentionsKey(key) == true ||
    siblings.any { it.mentionsKey(key) }

/**
 * 伺服器收下這一場的局結算次數。
 *
 * @param tableId 牌桌。
 * @param matchId 場次。
 * @return 次數。
 */
internal suspend fun AutotestContext.revealedRounds(tableId: Uuid, matchId: Uuid): Int = onServer { _ ->
    AutotestWorldServices.debug().resultDelivery.revealedRoundCount(tableId, matchId)
}

/**
 * 伺服器目前的世界時間。客戶端看到的時間見 [worldTime]。
 *
 * @return 世界時間。
 */
internal suspend fun AutotestContext.serverWorldTime(): Long = onServer { server -> server.overworld().gameTime }

/**
 * 開始在伺服器上記錄牌桌，捨棄它之前的紀錄。範圍與收拾牌桌演出的範圍相同。
 *
 * @param tableId 牌桌。
 */
internal fun watchTableTicks(tableId: Uuid) {
    AutotestWorldServices.debug().tableTickRecorder.watch(tableId, AutotestTable.POSITION, TablePresentationCleaner.SEARCH_RADIUS)
}

/**
 * 停止記錄牌桌並捨棄紀錄。
 *
 * @param tableId 牌桌。
 */
internal fun stopWatchingTableTicks(tableId: Uuid) {
    AutotestWorldServices.debug().tableTickRecorder.stop(tableId)
}

/**
 * 等伺服器在比現在晚的遊戲時間再取樣一次，回傳那時的紀錄。呼叫之前已在伺服器上完成的變化都在紀錄中。
 *
 * @param tableId 牌桌。
 * @return 紀錄。牌桌沒有在記錄，或時限內沒有新的取樣時為 null。
 */
internal suspend fun AutotestContext.tableRecordingAfterNow(tableId: Uuid): DebugTableTickRecording? {
    val now = serverWorldTime()
    return tableRecordingUntil(tableId, now + 1)
}

/**
 * 等伺服器在 [gameTime] 或之後取樣，回傳那時的紀錄。
 *
 * @param tableId 牌桌。
 * @param gameTime 至少要取樣到的遊戲時間。
 * @return 紀錄。等待沒能結束時為 null，原因已記為一項檢查。
 */
internal suspend fun AutotestContext.tableRecordingUntil(tableId: Uuid, gameTime: Long): DebugTableTickRecording? {
    var recording: DebugTableTickRecording? = null
    waitUntil {
        recording = AutotestWorldServices.debug().tableTickRecorder.recording(tableId)?.takeIf { (it.lastSampleAt ?: Long.MIN_VALUE) >= gameTime }
        recording != null
    }
    return recording
}

/**
 * 在伺服器上標出現在，並在同一個伺服器工作中打開牌桌的等待點。
 *
 * @param tableId 牌桌。
 * @return 打開之前的標記。牌桌沒有在記錄時為 null。
 */
internal suspend fun AutotestContext.openGateMarked(tableId: Uuid): DebugRecordingMark? = onServer { server ->
    val debug = AutotestWorldServices.debug()
    debug.tableTickRecorder.mark(server, tableId).also { debug.presentationGate.open(tableId) }
}

/**
 * 在伺服器上標出現在。
 *
 * @param tableId 牌桌。
 * @return 標記。牌桌沒有在記錄時為 null。
 */
internal suspend fun AutotestContext.markTableRecording(tableId: Uuid): DebugRecordingMark? = onServer { server ->
    AutotestWorldServices.debug().tableTickRecorder.mark(server, tableId)
}

/**
 * 這個案例記到的演出實體都經過正式生成通道，而且在等待點打開之後才生成；沒有來源不明的同識別碼實體。
 *
 * @param name 案例名稱。
 * @param recording 伺服器上的紀錄。
 * @param release 打開等待點之前的標記。
 * @return 檢查通過時為 true。
 */
internal fun AutotestContext.checkPresentationSpawnsAfterRelease(name: String, recording: DebugTableTickRecording, release: DebugRecordingMark): Boolean = check(
    name = "[$name] Every presentation entity in the case spawns after the gate opens",
    passed = recording.entities.all { record ->
        !record.unattributed && record.spawns.isNotEmpty() && record.spawns.all { it.sequence > release.sequence && !it.whileHeld }
    },
    detail = "release=$release entities=${recording.entities}",
)

/**
 * 紀錄中經過正式生成通道確實加入世界的每一次生成。
 *
 * @receiver 伺服器上的紀錄。
 * @return 加入世界的生成，包含之後已移除的實體，依先後排列。
 */
internal fun DebugTableTickRecording.spawnedEntities(): List<DebugPresentationEntitySpawn> = entities.flatMap { record -> record.spawns.filter { it.inserted } }.sortedBy { it.sequence }

/**
 * 讀伺服器上這張牌桌目前的權威對局，和牌或流局演出停在閘門上之後，用來取得停住的那一局。
 *
 * - 演出在結束這一局的寫入提交、權威狀態換上新狀態之後才排入，停在閘門上時直接讀權威狀態一定看得到那筆寫入。
 * - 只在對局仍是送出指令前的那一局（同一場、同一局序與開局世代）時回傳，避免把別的寫入換上的另一局當成停住的局。
 *
 * @param tableId 牌桌。
 * @param matchId 送出指令前的場次。
 * @param roundSerial 送出指令前的局序。
 * @param openingGeneration 送出指令前的開局世代。
 * @return 停住的那一局；牌桌沒有對局或已不是那一局時為 null。
 */
internal suspend fun heldRoundGame(tableId: Uuid, matchId: Uuid, roundSerial: Int, openingGeneration: Long): Game? = AutotestWorldServices.services().gameRepository.getGame(tableId)?.takeIf { game ->
    game.matchId == matchId && game.tableState.roundSerial == roundSerial && game.openingGeneration == openingGeneration
}

/**
 * 局序前進的方式。
 */
internal enum class AutotestRoundAdvance {
    /** 局序加一。 */
    ROUND_SERIAL,

    /** 開局世代加一。 */
    OPENING_GENERATION,
}

/**
 * 在拋棄式的開發用對局上合成局序前進：同一場、同一個來源，局序或開局世代加一，並清掉舊局的待完成流程、規則選擇、本局結算摘要與
 * 規則選擇成立的和牌。呈現佇列、表演識別碼與忙碌標記不動。之後只用來中止對局。
 *
 * 寫入時以當下的對局為準，只要求它仍是 [expected] 那一局（同一場、同一局序與開局世代）。上面清掉的欄位以外，停住期間其他寫入造成的
 * 變動照樣保留。寫入被拒時，報告列出與 [expected] 不同的欄位名稱與局的身分，不列欄位內容（可能含有暗牌）。
 *
 * 寫入後確認只有局的身分改變：讀回的局序與開局世代各是預期的值、權威狀態的載入代數不變、表演識別碼不變，
 * 牌桌狀態在寫入前擷取的送出來源仍有效（同一次執行與同一筆位置登記）。
 *
 * 這次寫入直接進入世界的權威狀態，不經應用作用域，關服不會等它。案例被關服打斷時，合成的局可能留在存檔裡；
 * 只在每次執行都重新建立的測試世界上使用。
 *
 * @param name 案例名稱。
 * @param tableId 牌桌。
 * @param expected 停住的那一局。當下的對局已不是這一局時不寫入。
 * @param advance 前進的方式。
 * @param expectedLoadGeneration 停住的那一局所在的權威狀態載入代數，寫入時也要求它。為 null 時以呼叫當下的載入代數為準。
 * @return 寫入且上述確認都通過時為 true。
 */
internal suspend fun AutotestContext.advanceRoundIdentity(
    name: String,
    tableId: Uuid,
    expected: Game,
    advance: AutotestRoundAdvance,
    expectedLoadGeneration: Long? = null,
): Boolean {
    val services = AutotestWorldServices.services()
    val delivery = AutotestWorldServices.debug().tableStateDelivery
    val presentationBefore = onServer { _ -> services.activeTablePresentations.current(tableId) }
    val loadGenerationBefore = expectedLoadGeneration ?: services.authoritativeStore.published.value.loadGeneration
    val source = onServer { _ -> delivery.capture(tableId) }
    if (!check("[$name] The table has a state delivery source", source != null) || source == null) return false
    val expectedSerial = expected.tableState.roundSerial + if (advance == AutotestRoundAdvance.ROUND_SERIAL) 1 else 0
    val expectedGeneration = expected.openingGeneration + if (advance == AutotestRoundAdvance.OPENING_GENERATION) 1 else 0
    var rejected: Game? = null
    val written = services.authoritativeStore.writeVenue(tableId) { proof ->
        services.authoritativeStore.update(held = proof) { state ->
            val game = state.games[tableId]
            // 權威狀態只在沒有場地寫入時重新載入，寫入持有內讀到的載入代數就是這次寫入所在的代數。
            val sameRound = services.authoritativeStore.published.value.loadGeneration == loadGenerationBefore &&
                game != null &&
                game.matchId == expected.matchId &&
                game.tableState.roundSerial == expected.tableState.roundSerial &&
                game.openingGeneration == expected.openingGeneration
            if (!sameRound) {
                rejected = game
                return@update AuthoritativeStateUpdate(state, null)
            }
            val advanced = game.copy(
                tableState = game.tableState.copy(roundSerial = expectedSerial),
                openingGeneration = expectedGeneration,
                pendingTransition = null,
                pendingRuleDecision = null,
                roundCompletion = null,
                ruleDecisionWin = null,
            )
            AuthoritativeStateUpdate(state.copy(games = state.games + (tableId to advanced)), advanced)
        }
    }
    val changed = rejected?.let { current ->
        "round ${current.matchId}/${current.tableState.roundSerial}/${current.openingGeneration}; changed fields: ${gameFieldDifferences(expected, current)}"
    } ?: "no game at the table"
    if (!check("[$name] The round identity advances on the same match", written != null, if (written == null) "the held round is no longer current: $changed" else null)) return false
    val after = services.gameRepository.getGame(tableId)
    val identity = after?.let { Triple(it.matchId, it.tableState.roundSerial, it.openingGeneration) }
    val checks = listOf(
        check(
            name = "[$name] The game reads back the advanced round",
            passed = identity == Triple(expected.matchId, expectedSerial, expectedGeneration),
            detail = "read=$identity expected=${Triple(expected.matchId, expectedSerial, expectedGeneration)}",
        ),
        check("[$name] The load generation stays the same", services.authoritativeStore.published.value.loadGeneration == loadGenerationBefore),
        check("[$name] The presentation identity stays valid", onServer { _ -> services.activeTablePresentations.current(tableId) } == presentationBefore),
        check("[$name] The table state delivery source stays the same", onServer { _ -> delivery.hasSameSource(source) }),
    )
    return checks.all { it }
}

/**
 * 回到房間之前記下的一場桌上內容。
 *
 * @property tiles 這一場的牌。
 * @property props 這一場的桌面物件、點棒與桌中央的局況顯示。
 */
internal data class RecordedTableContent(val tiles: Set<UUID>, val props: Set<UUID>) {
    /** 全部的實體。 */
    val all: Set<UUID>
        get() = tiles + props
}

/**
 * 回到房間之前記下牌桌上這一場的牌與桌面物件，並等到客戶端也在追蹤它們。
 *
 * @param name 案例名稱。
 * @param tableId 牌桌。
 * @param matchId 這一場。
 * @return 記下的內容；沒有牌或客戶端沒有在時限內追蹤到時為 null。
 */
internal suspend fun AutotestContext.recordTableContent(name: String, tableId: Uuid, matchId: Uuid): RecordedTableContent? {
    val recorded = onServer { server ->
        val level = server.overworld()
        val area = AABB(AutotestTable.POSITION).inflate(TablePresentationCleaner.SEARCH_RADIUS)
        val tiles = level.getEntitiesOfClass(MahjongTileEntity::class.java, area) { it.managedTableId == tableId && it.managedMatchId == matchId }
        val propPresenter = AutotestWorldServices.debug().tablePropPresenter as TableWorldEntityClearer
        val tableProps = propPresenter.findIn(level, tableId, AutotestTable.POSITION).filter { (it as? MatchOwnedTableProp)?.managedMatchId == matchId }
        val sticks = level.getEntitiesOfClass(MahjongScoringStickEntity::class.java, area) { it.managedTableId == tableId && it.managedMatchId == matchId }
        val roundInfo = level.getEntitiesOfClass(MahjongRoundInfoEntity::class.java, area) { it.managedTableId == tableId && it.managedMatchId == matchId }
        val props = tableProps + sticks + roundInfo
        RecordedTableContent(tiles = tiles.map(Entity::getUUID).toSet(), props = props.map(Entity::getUUID).toSet())
    }
    if (!check("[$name] The match has tiles at the table before the room return", recorded.tiles.isNotEmpty())) return null
    val tracked = waitUntil { recorded.all.all(::clientHasEntity) }
    val missing = recorded.all.count { !clientHasEntity(it) }
    return recorded.takeIf { check("[$name] The client tracks the recorded tiles and table props", tracked, "$missing of ${recorded.all.size} missing") }
}

/**
 * 回到房間後的牌桌已收乾淨：先在呈現佇列加入一個空的項目並等它開始，所以之前加入的回房清桌已經執行；之後這張桌子沒有待完成的
 * 呈現工作與停在閘門上的工作，表演識別碼已換掉，正式清桌的範圍內沒有這張桌子的牌與演出實體。回房前記下的實體都已不在伺服器，
 * 客戶端也在時限內移除。
 *
 * @param name 案例名稱。
 * @param tableId 牌桌。
 * @param presentationBefore 回到房間之前那一場的表演識別碼。那一場沒有識別碼時為 null。
 * @param recorded 回到房間之前記下的實體。
 * @return 時限內收乾淨時為 true。
 */
internal suspend fun AutotestContext.checkTableCleared(name: String, tableId: Uuid, presentationBefore: Uuid?, recorded: RecordedTableContent): Boolean {
    val services = AutotestWorldServices.services()
    val gate = AutotestWorldServices.debug().presentationGate
    if (!check("[$name] The presentation queue reaches a barrier after the room return", awaitPresentationQueueBarrier())) return false
    var leftover: String? = null
    val cleared = waitUntil {
        leftover = onServer { server ->
            val area = AABB(AutotestTable.POSITION).inflate(TablePresentationCleaner.SEARCH_RADIUS)
            val level = server.overworld()
            val tiles = level.getEntitiesOfClass(MahjongTileEntity::class.java, area) { it.managedTableId == tableId }.size
            val presentations = level.getEntitiesOfClass(Entity::class.java, area) { (it as? TableOwnedPresentationEntity)?.managedTableId == tableId }.size
            val remaining = recorded.all.count { id -> level.getEntity(id) != null }
            val pending = services.presentationBusyTracker.pendingOperations(tableId)
            val held = gate.held(tableId)
            val keyChanged = presentationBefore == null || !services.activeTablePresentations.isActive(tableId, presentationBefore)
            "tiles=$tiles presentations=$presentations recorded=$remaining pending=$pending held=$held keyChanged=$keyChanged"
                .takeUnless { tiles == 0 && presentations == 0 && remaining == 0 && pending.isEmpty() && held.isEmpty() && keyChanged }
        }
        leftover == null
    }
    if (!check("[$name] The table is cleared for the room", cleared, leftover)) return false
    val clientCleared = waitUntil { recorded.all.none(::clientHasEntity) }
    return check("[$name] The client removes the recorded tiles and table props", clientCleared, "${recorded.all.count(::clientHasEntity)} remain")
}

/**
 * 客戶端世界中是否有這個實體。
 *
 * @param id 實體識別碼。
 * @return 有時為 true。
 */
private fun AutotestContext.clientHasEntity(id: UUID): Boolean = client.level?.entitiesForRendering()?.any { it.uuid == id } == true

/**
 * 在呈現佇列加入一個空的項目，等它開始。佇列依加入順序開始項目，所以之前加入、本體不暫停的項目（例如回房清桌）都已執行完。
 *
 * @return 項目被接受而且開始時為 true。
 */
internal suspend fun AutotestContext.awaitPresentationQueueBarrier(): Boolean {
    val reached = CompletableDeferred<Unit>()
    val accepted = AutotestWorldServices.services().presentationQueue.submit(BARRIER_OPERATION) { _ ->
        PresentationAdmission(body = { _ -> reached.complete(Unit) })
    }
    return accepted && waitUntil { reached.isCompleted }
}

/** 佇列界線項目的診斷名稱。 */
private const val BARRIER_OPERATION = "autotestQueueBarrier"

/** 對照聲音的識別碼。 */
private const val SYNC_SOUND_ID = "minecraft:block.amethyst_block.chime"

/**
 * 列出兩份牌局不同的欄位名稱，牌桌狀態另外列出局序與玩家，供寫入被拒時說明牌局哪裡變了。只列名稱，不列內容。
 *
 * @param before 先前讀到的牌局。
 * @param after 之後讀到的牌局。
 * @return 不同欄位的名稱，以逗號分隔。
 */
private fun gameFieldDifferences(before: Game, after: Game): String {
    val fields = listOf<Pair<String, (Game) -> Any?>>(
        "tableState.roundSerial" to { it.tableState.roundSerial },
        "tableState.players" to { it.tableState.players },
        "tableState" to { it.tableState },
        "flowConfig" to { it.flowConfig },
        "remainingReserveByPlayerId" to { it.remainingReserveByPlayerId },
        "forcedAutoPlayPlayerIds" to { it.forcedAutoPlayPlayerIds },
        "enabledAutomaticControlIdsByPlayerId" to { it.enabledAutomaticControlIdsByPlayerId },
        "automaticControlRevision" to { it.automaticControlRevision },
        "isMatchOver" to { it.isMatchOver },
        "pendingTransition" to { it.pendingTransition },
        "roundCompletion" to { it.roundCompletion },
        "matchEndReasonId" to { it.matchEndReasonId },
        "matchResult" to { it.matchResult },
        "pendingRuleDecision" to { it.pendingRuleDecision },
        "ruleDecisionWin" to { it.ruleDecisionWin },
        "hostId" to { it.hostId },
        "roomPlayerIds" to { it.roomPlayerIds },
        "aiPlayerStrategyKeys" to { it.aiPlayerStrategyKeys },
        "interruptedBaseByPlayerId" to { it.interruptedBaseByPlayerId },
        "matchId" to { it.matchId },
        "roomAdmission" to { it.roomAdmission },
        "matchSeed" to { it.matchSeed },
        "roundActivity" to { it.roundActivity },
        "inactiveRoundStreak" to { it.inactiveRoundStreak },
        "offlinePauseElapsed" to { it.offlinePauseElapsed },
        "openingGeneration" to { it.openingGeneration },
        "decisionRevision" to { it.decisionRevision },
    )
    return fields.filter { (_, read) -> read(before) != read(after) }.joinToString { (name, _) -> name }
}
