package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.WorldPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.advanceHeldWorldTo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.armHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.awaitHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.entitySectionManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.stepHeldWorldUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.whileWorldHeld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.AutotestDisplayConfirmations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.awaitSyncBoundary
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.loadSavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.savedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.chunkPosOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.entity.Visibility
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 開局擲骰時中止對局，這個開局留下的骰子、點數面板與桌中央預約都清掉，舊骰子重新載入也不會再顯示。
 *
 * - 回到房間後以房主身分開一場新的對局，本機玩家坐回原本的起家座位；等到這張牌桌的骰子出現、桌中央預約生效時中止對局回到房間。
 *   骰子第一次出現在客戶端時是隱藏的，等牌牆落下後才開始擲。
 * - 回到房間後：桌旁沒有這張牌桌的骰子與點數面板，桌中央沒有生效的預約，沒有還沒重擺的桌上物件，被中止的開局已不在牌桌上。
 * - 緊接著載入被中止那一次投擲存下的骰子與點數面板，兩者都移除、從未顯示，見 [checkReloadedAbortedRoll]。
 * - 開新的一場，照常擲骰、發牌到可以操作。
 * - 在新的一場進行中模擬重新載入：屬於這一場的骰子與點數面板經過存檔再載入，載入後是未確認的，見 [checkReloadedRolls]。
 * - 同一個實體停止追蹤再重新追蹤時也是未確認的，見 [checkRetrackedEntities]。
 * - 屬於新的一場的牌與點棒在那一場進行中保留，那一場結束後自己移除，見 [spawnMatchOwnedEntities]。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓這個步驟的牌桌回到房間。
 * - 有期限的檢查（開局擲骰、重新載入與重新追蹤）在觀察暫停中一刻一刻推進世界（見 [WorldPace.Held]）：每停一次用戶端都已
 *   處理那一刻之前送出的狀態，用掉的刻數每次都一樣，與加速、原速或機器快慢無關。其餘部分照常運行。
 * - 「客戶端從未顯示」以 [AutotestDisplayConfirmations] 判斷，不靠輪詢；讀取之前先過一次同步界線。整個步驟共用一份紀錄，
 *   沿用同一個識別碼的重新載入與重新追蹤另用一份在原本實例的確認都套用之後才開始的紀錄。
 *   步驟的紀錄與重新追蹤的紀錄各有應該顯示、也確實記到的對照；中止開局的重新載入沿用步驟紀錄的對照。
 */
internal object AutotestOpeningRetirementStep : AutotestStep {
    override val id: String = "opening-retirement"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = stepTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        AutotestDisplayConfirmations.observe { confirmations -> context.run(tableId, confirmations) }
    }

    /**
     * 步驟本體，見類別說明。
     *
     * @param tableId 牌桌識別碼。
     * @param confirmations 整個步驟期間的客戶端確認紀錄。
     */
    private suspend fun AutotestContext.run(tableId: Uuid, confirmations: AutotestDisplayConfirmations) {
        val context = this
        var matchOwned: List<Entity>? = null
        val retired = context.abortDuringDice(tableId)
        if (retired != null) {
            context.checkRetiredOpening(tableId, retired)
            context.whileWorldHeld("the reloaded aborted roll") { context.checkReloadedAbortedRoll(retired, confirmations, heldPace("the reloaded aborted roll")) }
            // 骰子屬於場地目前的那一場才會留下，所以之後建立的骰子屬於新的一場。
            if (context.check("A new match opens and can take the next action", context.ensureGameRunning())) {
                val matchId = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId]?.matchId }
                context.check("The table has a current match", matchId != null)
                matchId?.let { current ->
                    context.whileWorldHeld("the reloaded rolls") { context.checkReloadedRolls(tableId, current, confirmations, heldPace("the reloaded rolls")) }
                    context.whileWorldHeld("the re-tracked entities") { context.checkRetrackedEntities(tableId, current, confirmations, heldPace("the re-tracked entities")) }
                    matchOwned = context.spawnMatchOwnedEntities(tableId, current)
                }
            }
        }
        val inRoom = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the opening retirement step")
        context.check("The table is a room at the end of the step", inRoom)
        matchOwned?.let { entities ->
            val removed = context.waitUntil { context.onServer { _ -> entities.all(Entity::isRemoved) } }
            context.check("A tile and a point stick of the ended match remove themselves", removed)
            context.onServer { _ -> entities.forEach(Entity::discard) }
        }
    }

    /**
     * 在牌桌旁邊的區塊建立屬於 [matchId] 的牌與點棒，等它們經過伺服器的擁有者判斷仍保留。
     *
     * 位置在各呈現機制的搜尋範圍之外，對局結束時的清除找不到它們，只能由自己的擁有者判斷移除。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 牌桌目前的場次。
     * @return 加入世界的牌與點棒。檢查失敗時為 null。
     */
    private suspend fun AutotestContext.spawnMatchOwnedEntities(tableId: Uuid, matchId: Uuid): List<Entity>? {
        val tableChunk = chunkPosOf(stepTable.position)
        val chunk = ChunkPos(tableChunk.x, tableChunk.z + 1)
        val tableCenter = Vec3.atCenterOf(stepTable.position)
        val origin = Vec3(tableCenter.x + MATCH_OWNED_OFFSET, tableCenter.y + 1.0, chunk.minBlockZ + RETRACK_INSET)
        val entities = onServer { server ->
            val level = server.overworld()
            if (!entitySectionManager(level).canPositionTick(chunk)) return@onServer null
            listOf(
                ManagedTileEntityIds.create(ModEntities.mahjongTile, level, tableId, matchId, Uuid.random(), TableTileLayoutProfile.STANDARD.tileScale),
                MahjongScoringStickEntity(type = ModEntities.mahjongScoringStick, world = level).apply { assignMatchOwner(tableId, matchId) },
            ).mapIndexed { index, entity ->
                entity.placeAt(origin.x + index, origin.y, origin.z, 0f, 0f)
                entity.takeIf { level.addFreshEntity(it) }
            }
        }
        if (!check("The match-owned tile and point stick enter a ticking chunk", entities != null && entities.all { it != null })) {
            onServer { _ -> entities?.filterNotNull()?.forEach(Entity::discard) }
            return null
        }
        val added = checkNotNull(entities).filterNotNull()
        // 遊戲刻在呼叫 tick 前遞增 tickCount，到 2 時第一個遊戲刻的判斷已經跑過。
        val ticked = waitUntil { onServer { _ -> added.all { it.isRemoved || it.tickCount >= 2 } } }
        check("A tile and a point stick of the current match stay", ticked && onServer { _ -> added.none(Entity::isRemoved) })
        return added
    }

    /**
     * 從房間開一場新的對局，在骰子出現、桌中央預約生效時中止對局，等牌桌回到房間。
     *
     * - 開局前先登記在這張牌桌的骰子出現的那一刻停住世界；之後每推進一刻停一次，記下客戶端是否在開始擲之前顯示骰子，直到
     *   客戶端收到全部骰子。
     * - 仍停住時讀取開局並中止對局（中止直接寫入場地，不需要世界運行），所以中止時開局一定還在進行。
     *
     * @param tableId 牌桌識別碼。
     * @return 中止的開局。檢查失敗時為 null。
     */
    private suspend fun AutotestContext.abortDuringDice(tableId: Uuid): AbortedOpening? {
        try {
            return abortHeldDice(tableId)
        } finally {
            withContext(NonCancellable) { releaseWorld() }
        }
    }

    /**
     * [abortDuringDice] 的本體；結束時可能仍在觀察暫停中，由呼叫端放行。
     *
     * @param tableId 牌桌識別碼。
     * @return 中止的開局。檢查失敗時為 null。
     */
    private suspend fun AutotestContext.abortHeldDice(tableId: Uuid): AbortedOpening? {
        if (!check("A match is ready at the table", ensureGameRunning())) return null
        val previous = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seat = previous.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
        if (!check("The player sits in the current match", seat != null)) return null
        if (!check("The table returns to its room before the new match", endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest prepares a new opening"))) return null
        if (!check("No dice of the table are left before the new match", onServer { server -> managedDice(server, tableId).isEmpty() })) return null
        val sightings = DiceSightings()
        // 每顆骰子加入世界之前記下它是否已隱藏、還沒開始擲；觀察只在這次開局期間有效。
        val spawnFault = AutotestWorldServices.debug().spawnFault
        spawnFault.observe(tableId, DICE_SPAWN_SOURCE) { entity ->
            (entity as? MahjongDiceEntity)?.let { dice -> sightings.atSpawn[dice.uuid] = dice.isInvisible && dice.animationStartGameTime == NOT_STARTED }
        }
        val rolling = try {
            val armed = armHold { server -> managedDice(server, tableId).isNotEmpty() }
            if (!runCheckedCommand("mahjongcraft debug room start $seat")) return null
            if (!awaitHold("the new match's dice", armed)) return null
            // 從骰子出現的那一刻起每一刻停住，記下客戶端是否在開始擲之前顯示骰子，直到客戶端收到全部骰子。
            val seen = stepHeldWorldUntil("the new match's dice on the client", maxTicks = HELD_WAIT_MAX_TICKS) {
                recordClientDiceSightings(tableId, sightings)
                val serverDice = onServer { server -> managedDice(server, tableId).map(Entity::getUUID).takeIf { centerReserved(tableId) } }
                when {
                    serverDice == null -> AutotestWaitOutcome.Pending("The table center is not reserved")
                    serverDice.isEmpty() -> AutotestWaitOutcome.Failed("The dice left the server before the client received them all")
                    sightings.client.containsAll(serverDice) -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("${sightings.client.size} of ${serverDice.size} dice on the client")
                }
            }
            seen is AutotestWaitResult.Ready
        } finally {
            spawnFault.stopObserving(tableId, DICE_SPAWN_SOURCE)
        }
        if (!check("The new match rolls its dice with the table center reserved", rolling, "${sightings.client.size} dice on the client")) return null
        val opened = onServer { server ->
            val dice = managedDice(server, tableId)
            OpenedOpening(
                matchId = AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId]?.matchId,
                diceIds = dice.map(Entity::getUUID),
                savedDice = dice.first().savedData(),
                savedStage = managedStages(server, tableId).firstOrNull()?.savedData(),
            )
        }
        if (!check("The dice belong to a new match", opened.matchId != null && opened.matchId != previous.matchId)) return null
        if (!check("The result stage of the roll is at the table", opened.savedStage != null)) return null
        val matchId = checkNotNull(opened.matchId)
        val wall = onServer { server -> AutotestWorldServices.services(server).openingControls.wallState(tableId, matchId) }
        if (!check("The opening is still running when the match is aborted", wall != null, "wall $wall")) return null
        // 骰子在牌牆落下之後才開始擲，加入世界時就已隱藏，到開始擲才顯示。客戶端每一刻都看過，檢查它從未在開始擲之前顯示。
        check(
            name = "Every die is hidden and not yet rolling when it enters the world",
            passed = sightings.atSpawn.keys.containsAll(opened.diceIds) && sightings.atSpawn.values.all { it },
            detail = "at spawn ${sightings.atSpawn}, dice ${opened.diceIds}",
        )
        check("The client never shows a die before it rolls", sightings.clientShownEarly.isEmpty(), "shown early ${sightings.clientShownEarly}")

        if (!check("The table returns to its room", endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest aborts the opening"))) return null
        return AbortedOpening(matchId = matchId, diceIds = opened.diceIds, savedDice = opened.savedDice, savedStage = checkNotNull(opened.savedStage))
    }

    /**
     * 檢查被中止的開局留下的東西都已清掉。
     *
     * @param tableId 牌桌識別碼。
     * @param opening 中止的開局。
     */
    private suspend fun AutotestContext.checkRetiredOpening(tableId: Uuid, opening: AbortedOpening) {
        val cleared = waitUntil { onServer { server -> managedDice(server, tableId).isEmpty() && managedStages(server, tableId).isEmpty() } }
        check("No dice or result stage of the table stay at the table", cleared)
        val clientCleared = waitUntil { clientDiceEntities(tableId).isEmpty() }
        check("The client no longer has the dice or result stage of the table", clientCleared)
        val remaining = onServer { server -> opening.diceIds.count { id -> server.overworld().getEntity(id) != null } }
        check("The dice of the aborted opening are removed", remaining == 0, "$remaining of ${opening.diceIds.size} remain")
        check("The table center is no longer reserved", onServer { _ -> !centerReserved(tableId) })
        val repaid = waitUntil { onServer { _ -> AutotestWorldServices.debug().tablePropRestoreDebts.owedDebts().none { it.tableId == tableId } } }
        check("The table owes no table prop restore", repaid)
        val wall = onServer { server -> AutotestWorldServices.services(server).openingControls.wallState(tableId, opening.matchId) }
        check("The aborted opening is no longer at the table", wall == null, "wall $wall")
    }

    /**
     * 在清理後、牌桌還是房間時立刻載入被中止那一次投擲存下的骰子與點數面板（沿用存檔中的識別碼），兩者都移除，
     * 客戶端從未把它們當成已確認的：
     *
     * - 骰子屬於被中止的那一場，場地已沒有那一場，所以移除。
     * - 點數面板以投擲判斷，在截止時間之前就移除，表示是因投擲已無效而移除，不是到期。載入前把截止時間改到很遠之後，
     *   不受中止到載入之間經過多少刻影響。
     *
     * 對照是中止之前那次開局的骰子：它們在客戶端確認過，步驟的紀錄也記到。重新載入的實例另用一份紀錄。
     *
     * @param opening 中止的開局。
     * @param confirmations 客戶端確認紀錄。
     * @param pace 世界前進的方式；呼叫時世界在觀察暫停中。
     */
    private suspend fun AutotestContext.checkReloadedAbortedRoll(opening: AbortedOpening, confirmations: AutotestDisplayConfirmations, pace: WorldPace.Held) {
        check("The client confirmation record has the aborted opening's dice", confirmations.allConfirmed(opening.diceIds), "dice ${opening.diceIds}")
        // 重新載入沿用原本的識別碼，原本的實體曾確認過；客戶端移除原本的骰子與點數面板、過一次同步界線之後才開始另一份紀錄，
        // 只記重新載入的實例。
        val stageId = onServer { server -> DiceRollPresentationEntity(type = ModEntities.diceRollPresentation, world = server.overworld()).apply { loadSavedData(opening.savedStage) }.uuid }
        val originals = opening.diceIds + stageId
        val gone = awaitSyncBoundary() && waitUntil(pace) { originals.none { id -> clientEntity(id) != null } }
        if (!check("The client has removed the aborted opening's dice and result stage before they are reloaded", gone)) return
        AutotestDisplayConfirmations.observe { reloaded ->
            val replay = onServer { server ->
                val level = server.overworld()
                // 存下的截止時間改到載入時之後很遠（顯示時間的長度不變），點數面板在截止前離開只可能是因為投擲已無效；
                // 伺服器在中止之後到載入之前跑了多少刻都不影響。
                val stage = opening.savedStage.copy()
                val end = level.gameTime + RELOADED_STAGE_DEADLINE_TICKS
                stage.putLong(STAGE_NBT_KEY_END_GAME_TIME, end)
                stage.putLong(STAGE_NBT_KEY_REVEAL_GAME_TIME, end - DiceRollAnimationSpec.EXTRA_VIEWING_TICKS)
                AbortedReplay(deadline = end, deadlineAhead = end > level.gameTime, ids = reload(server, opening.savedDice, stage, fresh = false))
            }
            check("The aborted roll's saved deadline is still ahead when it is reloaded", replay.deadlineAhead)
            // 從載入後的第一次檢查起記下點數面板離開伺服器的時刻。
            var stageRemovedAt: Long? = null
            val removed = waitUntil(pace) {
                val serverRemoved = onServer { server ->
                    val level = server.overworld()
                    if (stageRemovedAt == null && level.getEntity(replay.stageId) == null) stageRemovedAt = level.gameTime
                    replay.ids.none { id -> level.getEntity(id) != null }
                }
                serverRemoved && replay.ids.none { id -> clientEntity(id) != null }
            }
            check("A reloaded dice and result stage of the aborted roll are removed", removed && awaitSyncBoundary())
            check(
                name = "The reloaded result stage of the aborted roll leaves the server before its saved deadline",
                passed = stageRemovedAt?.let { it < replay.deadline } == true,
                detail = "removed by $stageRemovedAt, deadline ${replay.deadline}",
            )
            check("The client never shows the reloaded dice and result stage of the aborted roll", !reloaded.anyConfirmed(replay.ids))
        }
    }

    /**
     * 模擬重新載入：屬於牌桌目前場次的骰子與點數面板經過存檔再載入（換新的識別碼），載入後是未確認的，
     * 由伺服器依存檔中的投擲與截止時間決定：
     *
     * - 仍有效的投擲、截止時間在之後：確認並顯示，讓那次投擲無效後移除。
     * - 同樣的投擲條件，但骰子屬於已換掉的場次：移除，客戶端從未把它當成已確認的。
     * - 已無效的投擲：移除，客戶端從未把它當成已確認的。
     * - 仍有效的投擲、截止時間已過：移除，客戶端從未把它當成已確認的。
     *
     * 三種都以目前的世界時間建立再存檔。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 牌桌目前的場次，建立的骰子屬於它。
     * @param confirmations 客戶端確認紀錄；仍有效的那一組是它的對照。
     * @param pace 世界前進的方式；呼叫時世界在觀察暫停中。
     */
    private suspend fun AutotestContext.checkReloadedRolls(tableId: Uuid, matchId: Uuid, confirmations: AutotestDisplayConfirmations, pace: WorldPace.Held) {
        val rolls = AutotestWorldServices.services().activeDiceRolls
        val activeKey = Uuid.random()
        val invalidKey = Uuid.random()
        val expiredKey = Uuid.random()
        // 骰子的截止時間由開始擲的時間算出，不能直接設成過去，所以先存下一份，等它過了截止時間再載入。
        val expiring = onServer { server ->
            rolls.registerFormal(activeKey, tableId, matchId)
            rolls.registerFormal(invalidKey, tableId, matchId)
            rolls.invalidate(invalidKey)
            rolls.registerFormal(expiredKey, tableId, matchId)
            val deadline = server.overworld().gameTime + DiceRollAnimationSpec.DEFAULT_DURATION_TICKS + DiceRollAnimationSpec.EXTRA_VIEWING_TICKS
            saved(diceTemplate(server, tableId, matchId, expiredKey)) to deadline
        }

        val active = onServer { server -> reload(server, saved(diceTemplate(server, tableId, matchId, activeKey)), saved(stageTemplate(server, tableId, activeKey, ending = FUTURE)), fresh = true) }
        val shown = waitUntil(pace) { active.all { id -> clientConfirmed(id) == true } }
        check("A reloaded dice and result stage of an active roll are confirmed and shown", shown)
        check("The client confirmation record has the reloaded dice and result stage of the active roll", confirmations.allConfirmed(active))
        // 與上面同樣是仍有效的投擲、截止時間在之後，只差骰子屬於已換掉的場次，所以只能因擁有者不在而移除。
        // 延後開始擲，截止時間遠在等待時間之後；在投擲仍有效、截止時間之前離開伺服器，才是因擁有者不在而移除。
        val ownerGoneKey = Uuid.random()
        val ownerGone = onServer { server ->
            rolls.registerFormal(ownerGoneKey, tableId, matchId)
            val deadline = server.overworld().gameTime + RETRACK_DELAY_TICKS + DiceRollAnimationSpec.DEFAULT_DURATION_TICKS +
                DiceRollAnimationSpec.EXTRA_VIEWING_TICKS
            reloadDie(server, saved(diceTemplate(server, tableId, Uuid.random(), ownerGoneKey, startDelayTicks = RETRACK_DELAY_TICKS))) to deadline
        }
        var ownerGoneRemovedAt: Long? = null
        val ownerGoneRemoved = waitUntil(pace) {
            ownerGoneRemovedAt = onServer { server -> server.overworld().gameTime.takeIf { server.overworld().getEntity(ownerGone.first) == null } }
            ownerGoneRemovedAt != null
        }
        check(
            name = "A reloaded die of a replaced match leaves the server while its roll is active and before its deadline",
            passed = ownerGoneRemoved && checkNotNull(ownerGoneRemovedAt) < ownerGone.second,
            detail = "removed by $ownerGoneRemovedAt, deadline ${ownerGone.second}",
        )
        checkNeverShown(listOf(ownerGone.first), "of a replaced match with an active roll", confirmations, pace)
        onServer { _ -> rolls.invalidate(ownerGoneKey) }
        onServer { _ -> rolls.invalidate(activeKey) }
        check("They are removed once their roll is no longer active", waitUntilRemoved(active, confirmations, pace).removed)

        val invalid = onServer { server -> reload(server, saved(diceTemplate(server, tableId, matchId, invalidKey)), saved(stageTemplate(server, tableId, invalidKey, ending = FUTURE)), fresh = true) }
        checkNeverShown(invalid, "of an invalidated roll", confirmations, pace)

        val passed = advanceHeldWorldTo(pace.subject, expiring.second + 1)
        if (check("The saved dice reaches its deadline", passed)) {
            val expired = onServer { server -> reload(server, expiring.first, saved(stageTemplate(server, tableId, expiredKey, ending = PAST)), fresh = true) }
            checkNeverShown(expired, "of an active roll past its deadline", confirmations, pace)
        }
        onServer { _ -> rolls.invalidate(expiredKey) }
    }

    /**
     * 檢查重新載入的實體被移除，而且客戶端從未把它們當成已確認的。
     *
     * @param ids 重新載入的實體。
     * @param which 說明是哪一種，用於檢查名稱。
     * @param confirmations 客戶端確認紀錄。
     * @param pace 世界前進的方式。
     */
    private suspend fun AutotestContext.checkNeverShown(ids: List<UUID>, which: String, confirmations: AutotestDisplayConfirmations, pace: WorldPace) {
        val result = waitUntilRemoved(ids, confirmations, pace)
        check("A reloaded dice and result stage $which are removed", result.removed)
        check("The client never shows the reloaded dice and result stage $which", !result.everConfirmed)
    }

    /**
     * 等到實體在伺服器移除、過一次同步界線、客戶端也移除，再以確認紀錄判斷客戶端是否曾把其中任一個當成已確認的。
     *
     * @param ids 實體識別碼。
     * @param confirmations 客戶端確認紀錄。
     * @param pace 世界前進的方式。
     * @return 是否已移除，以及客戶端是否曾確認。
     */
    private suspend fun AutotestContext.waitUntilRemoved(ids: List<UUID>, confirmations: AutotestDisplayConfirmations, pace: WorldPace): Removal {
        val serverRemoved = waitUntil(pace) { onServer { server -> ids.none { id -> server.overworld().getEntity(id) != null } } }
        // 同步界線之後，伺服器在移除之前送出的確認都已在客戶端套用，紀錄才完整。
        val removed = serverRemoved &&
            awaitSyncBoundary() &&
            waitUntil(pace) {
                onServer { server -> ids.none { id -> server.overworld().getEntity(id) != null } } && ids.none { id -> clientEntity(id) != null }
            }
        return Removal(removed = removed, everConfirmed = confirmations.anyConfirmed(ids))
    }

    /**
     * 客戶端上的骰子或點數面板是否已確認。
     *
     * @param id 實體識別碼。
     * @return 是否已確認。客戶端沒有這個實體時為 null。
     */
    private fun AutotestContext.clientConfirmed(id: UUID): Boolean? = when (val entity = clientEntity(id)) {
        is MahjongDiceEntity -> entity.displayConfirmed
        is DiceRollPresentationEntity -> entity.displayConfirmed
        else -> null
    }

    /**
     * 伺服器上的骰子或點數面板是否已確認。
     *
     * @param entity 骰子或點數面板。
     * @return 是否已確認。
     */
    private fun serverConfirmed(entity: Entity): Boolean = when (entity) {
        is MahjongDiceEntity -> entity.displayConfirmed
        is DiceRollPresentationEntity -> entity.displayConfirmed
        else -> error("Not a dice or result stage: ${entity.type}")
    }

    /**
     * 建立一顆屬於 [rollKey]、剛開始擲且已確認的骰子，還沒加入世界。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @param matchId 所屬場次。
     * @param rollKey 所屬投擲。
     * @param position 骰子的位置。
     * @param startDelayTicks 開始擲之前等待的遊戲刻數，截止時間跟著延後。
     * @return 骰子。
     */
    private fun diceTemplate(
        server: MinecraftServer,
        tableId: Uuid,
        matchId: Uuid,
        rollKey: Uuid,
        position: Vec3 = Vec3.atCenterOf(stepTable.position).add(0.0, 1.0, 0.0),
        startDelayTicks: Int = 0,
    ): MahjongDiceEntity = MahjongDiceEntity(type = ModEntities.mahjongDice, world = server.overworld()).apply {
        placeAt(position.x, position.y, position.z, 0f, 0f)
        assignToTable(tableId = tableId, matchId = matchId, rollKey = rollKey)
        confirmDisplay()
        startRoll(finalPoint = MahjongDicePoint.ONE, seed = 0L, startDelayTicks = startDelayTicks, startOffset = DiceAnimationVector(x = 0.0, y = 0.0, z = 0.0))
    }

    /**
     * 建立一個屬於 [rollKey] 且已確認的點數面板，還沒加入世界。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @param rollKey 所屬投擲。
     * @param ending 截止時間相對目前世界時間的遊戲刻數，負值表示已過。
     * @param position 點數面板的位置。
     * @return 點數面板。
     */
    private fun stageTemplate(
        server: MinecraftServer,
        tableId: Uuid,
        rollKey: Uuid,
        ending: Long,
        position: Vec3 = Vec3.atCenterOf(stepTable.position).add(0.0, DiceRollPresentationEntity.HEIGHT_ABOVE_TABLETOP, 0.0),
    ): DiceRollPresentationEntity {
        val level = server.overworld()
        val end = level.gameTime + ending
        return DiceRollPresentationEntity(type = ModEntities.diceRollPresentation, world = level).apply {
            placeAt(position.x, position.y, position.z, 0f, 0f)
            configure(
                tableId = tableId,
                rollKey = rollKey,
                points = listOf(1, 2),
                revealGameTime = end - DiceRollAnimationSpec.EXTRA_VIEWING_TICKS,
                endGameTime = end,
            )
            confirmDisplay()
        }
    }

    /**
     * 實體的存檔資料。
     *
     * @param entity 實體。
     * @return 存檔資料。
     */
    private fun saved(entity: Entity): CompoundTag = entity.savedData()

    /**
     * 以存檔資料載入一顆骰子並加入世界（換新的識別碼），像從存檔載入一樣是未確認的。
     *
     * @param server 伺服器。
     * @param dice 骰子的存檔資料。
     * @return 加入世界的骰子識別碼。
     */
    private fun reloadDie(server: MinecraftServer, dice: CompoundTag): UUID {
        val die = MahjongDiceEntity(type = ModEntities.mahjongDice, world = server.overworld()).apply { loadSavedData(dice) }
        die.setUUID(UUID.randomUUID())
        check(server.overworld().addFreshEntity(die)) { "The reloaded ${die.type} was not added" }
        return die.uuid
    }

    /**
     * 以存檔資料載入一顆骰子與一個點數面板並加入世界，像從存檔載入一樣是未確認的。
     *
     * @param server 伺服器。
     * @param dice 骰子的存檔資料。
     * @param stage 點數面板的存檔資料。
     * @param fresh 是否換新的識別碼。否則沿用存檔中的識別碼。
     * @return 加入世界的骰子與點數面板識別碼。
     */
    private fun reload(server: MinecraftServer, dice: CompoundTag, stage: CompoundTag, fresh: Boolean): List<UUID> {
        val level = server.overworld()
        return listOf(MahjongDiceEntity(type = ModEntities.mahjongDice, world = level).apply { loadSavedData(dice) }, DiceRollPresentationEntity(type = ModEntities.diceRollPresentation, world = level).apply { loadSavedData(stage) }).map { entity ->
            if (fresh) entity.setUUID(UUID.randomUUID())
            check(level.addFreshEntity(entity)) { "The reloaded ${entity.type} was not added" }
            entity.uuid
        }
    }

    /**
     * 同一個實體停止追蹤再重新追蹤（不經存檔）時，伺服器停止追蹤時把它設回未確認，重新追蹤後由伺服器重新決定：
     *
     * - 讓實體所在區塊的實體停止追蹤再恢復，同一個伺服器工作內完成，實體留在記憶體中，走載入器的實體卸載與載入事件，以及伺服器對玩家的解除與重新配對。
     * - 停止追蹤期間投擲已無效：重新配對後客戶端從未把它當成已確認的，隨後移除。
     * - 投擲仍有效：重新配對後再次確認並顯示。
     *
     * 實體放在牌桌區塊旁邊的區塊、靠近交界處，仍在玩家的追蹤距離內；那個區塊沒有玩家與牌桌，停止追蹤不影響它們。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 牌桌目前的場次，建立的骰子屬於它。
     * @param confirmations 客戶端確認紀錄，只用於等待移除。
     * @param pace 世界前進的方式；呼叫時世界在觀察暫停中。
     */
    private suspend fun AutotestContext.checkRetrackedEntities(tableId: Uuid, matchId: Uuid, confirmations: AutotestDisplayConfirmations, pace: WorldPace.Held) {
        val rolls = AutotestWorldServices.services().activeDiceRolls
        val staleKey = Uuid.random()
        val liveKey = Uuid.random()
        val tableChunk = chunkPosOf(stepTable.position)
        val chunk = ChunkPos(tableChunk.x, tableChunk.z + 1)
        val tableCenter = Vec3.atCenterOf(stepTable.position)
        val origin = Vec3(tableCenter.x, tableCenter.y + 1.0, chunk.minBlockZ + RETRACK_INSET)
        val ticking = onServer { server -> entitySectionManager(server.overworld()).canPositionTick(chunk) }
        if (!check("The re-track chunk is loaded and ticking", ticking)) return
        val spawned = onServer { server ->
            rolls.registerFormal(staleKey, tableId, matchId)
            rolls.registerFormal(liveKey, tableId, matchId)
            listOf(staleKey, liveKey).associateWith { key ->
                val offset = if (key == staleKey) 0.0 else 1.0
                listOf(
                    diceTemplate(server, tableId, matchId, key, position = origin.add(offset, 0.0, 0.0), startDelayTicks = RETRACK_DELAY_TICKS),
                    stageTemplate(server, tableId, key, ending = FUTURE, position = origin.add(offset, 1.0, 0.0)),
                ).onEach { entity -> check(server.overworld().addFreshEntity(entity)) { "The ${entity.type} was not added" } }
            }
        }
        val ids = spawned.mapValues { (_, entities) -> entities.map(Entity::getUUID) }
        val all = ids.values.flatten()
        if (!check("The client shows the spawned dice and result stages confirmed", waitUntil(pace) { all.all { id -> clientConfirmed(id) == true } })) return
        val firstPairing = all.associateWith { id -> checkNotNull(clientEntity(id)) }
        // 第一次配對的確認都套用之後才開始重新配對的紀錄。
        if (!check("The first pairing is fully applied before re-tracking", awaitSyncBoundary())) return
        AutotestDisplayConfirmations.observe { retrack ->
            // 區塊設為隱藏後，下一個 tick 會把其中的實體存回區塊並移除，所以停止追蹤與恢復要在同一個伺服器工作內完成。
            val retracked = onServer { server ->
                val manager = entitySectionManager(server.overworld())
                manager.updateChunkStatus(chunk, Visibility.HIDDEN)
                rolls.invalidate(staleKey)
                manager.updateChunkStatus(chunk, Visibility.TICKING)
                val entities = spawned.values.flatten()
                Retracked(kept = entities.none(Entity::isRemoved), reset = entities.none { entity -> serverConfirmed(entity) })
            }
            check("Re-tracked entities stay the same instances", retracked.kept)
            check("Stopping tracking resets their confirmation", retracked.reset)

            val stale = checkNotNull(ids[staleKey])
            val staleServerRemoved = waitUntil(pace) { onServer { _ -> checkNotNull(spawned[staleKey]).all(Entity::isRemoved) } }
            val staleRemoved = staleServerRemoved && awaitSyncBoundary() && waitUntil(pace) { stale.none { id -> clientEntity(id) != null } }
            check("Re-tracked entities of an invalidated roll are removed", staleRemoved)
            check("The client never shows re-tracked entities of an invalidated roll", !retrack.anyConfirmed(stale))

            val live = checkNotNull(ids[liveKey])
            val reconfirmed = waitUntil(pace) { live.all { id -> clientEntity(id)?.takeIf { it !== firstPairing[id] } != null && clientConfirmed(id) == true } }
            check("Re-tracked entities of an active roll are confirmed again", reconfirmed)
            check("The re-tracking confirmation record has the active roll's entities", retrack.allConfirmed(live))
            onServer { _ -> rolls.invalidate(liveKey) }
            check("They are removed once their roll is no longer active", waitUntilRemoved(live, confirmations, pace).removed)
        }
    }

    /**
     * 停住世界的檢查用的前進方式。
     *
     * @param subject 要觀察的對象。
     * @return 前進方式。
     */
    private fun heldPace(subject: String) = WorldPace.Held(subject, maxTicks = HELD_WAIT_MAX_TICKS)

    /**
     * 記下這張牌桌的骰子在客戶端上，開始擲之前是否看得到。還沒有開始時間的骰子就是還沒開始擲。
     *
     * @param tableId 牌桌識別碼。
     * @param sightings 累積的紀錄。
     */
    private fun AutotestContext.recordClientDiceSightings(tableId: Uuid, sightings: DiceSightings) {
        clientDiceEntities(tableId).filterIsInstance<MahjongDiceEntity>().forEach { dice ->
            sightings.client += dice.uuid
            if (dice.animationStartGameTime == NOT_STARTED && dice.displayable && !dice.isInvisible) sightings.clientShownEarly += dice.uuid
        }
    }

    /**
     * 客戶端世界中這張牌桌的骰子與點數面板。
     *
     * @param tableId 牌桌識別碼。
     * @return 骰子與點數面板。
     */
    private fun AutotestContext.clientDiceEntities(tableId: Uuid): List<Entity> = client.level?.entitiesForRendering()?.filter { entity ->
        (entity is MahjongDiceEntity && entity.managedTableId == tableId) || (entity is DiceRollPresentationEntity && entity.managedTableId == tableId)
    }.orEmpty()

    /**
     * 客戶端世界中的實體。
     *
     * @param id 實體識別碼。
     * @return 實體。客戶端沒有時為 null。
     */
    private fun AutotestContext.clientEntity(id: UUID): Entity? = client.level?.entitiesForRendering()?.firstOrNull { it.uuid == id }

    /**
     * 桌中央是否有場地目前那一場生效的預約。在伺服器執行緒呼叫。
     *
     * @param tableId 牌桌識別碼。
     * @return 有生效的預約時為 true。場地沒有對局時為 false。
     */
    private fun centerReserved(tableId: Uuid): Boolean {
        val matchId = AutotestWorldServices.services().authoritativeStore.state.value.games[tableId]?.matchId ?: return false
        return AutotestWorldServices.debug().tablePropPresenter.hasActiveCenterReservation(tableId, matchId)
    }

    /**
     * 桌旁屬於這張牌桌的骰子。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 骰子。
     */
    private fun managedDice(server: MinecraftServer, tableId: Uuid): List<MahjongDiceEntity> = server.overworld()
        .getEntitiesOfClass(MahjongDiceEntity::class.java, AABB(stepTable.position).inflate(SEARCH_RADIUS)) { dice -> dice.managedTableId == tableId }

    /**
     * 桌旁屬於這張牌桌的點數面板。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 點數面板。
     */
    private fun managedStages(server: MinecraftServer, tableId: Uuid): List<DiceRollPresentationEntity> = server.overworld()
        .getEntitiesOfClass(DiceRollPresentationEntity::class.java, AABB(stepTable.position).inflate(SEARCH_RADIUS)) { stage -> stage.managedTableId == tableId }

    /**
     * 骰子出現時讀到的開局。
     *
     * @property matchId 對局的場次。牌桌沒有對局時為 null。
     * @property diceIds 桌旁這張牌桌的骰子。
     * @property savedDice 其中一顆骰子的存檔資料。
     * @property savedStage 點數面板的存檔資料。沒有點數面板時為 null。
     */
    private data class OpenedOpening(val matchId: Uuid?, val diceIds: List<UUID>, val savedDice: CompoundTag, val savedStage: CompoundTag?)

    /**
     * 開局時骰子在開始擲之前是否看得到的累積紀錄。
     *
     * @property atSpawn 各骰子加入世界之前是否已隱藏、還沒開始擲，在伺服器執行緒寫入。
     * @property client 客戶端收到過的骰子。
     * @property clientShownEarly 在客戶端上開始擲之前就看得到的骰子。
     */
    private class DiceSightings(
        val atSpawn: MutableMap<UUID, Boolean> = ConcurrentHashMap(),
        val client: MutableSet<UUID> = mutableSetOf(),
        val clientShownEarly: MutableSet<UUID> = mutableSetOf(),
    )

    /**
     * 中止的開局。
     *
     * @property matchId 中止的場次。
     * @property diceIds 中止時桌旁這張牌桌的骰子。
     * @property savedDice 中止前存下的一顆骰子資料。
     * @property savedStage 中止前存下的點數面板資料。
     */
    private data class AbortedOpening(val matchId: Uuid, val diceIds: List<UUID>, val savedDice: CompoundTag, val savedStage: CompoundTag)

    /**
     * 等待重新載入的實體移除的結果。
     *
     * @property removed 是否已在伺服器與客戶端移除。
     * @property everConfirmed 客戶端是否曾把其中任一個當成已確認的。
     */
    private data class Removal(val removed: Boolean, val everConfirmed: Boolean)

    /**
     * 在清理後立刻載入中止那一次投擲存下的骰子與點數面板的結果。
     *
     * @property deadline 存下的截止時間（骰子與點數面板共用）。
     * @property deadlineAhead 載入時存下的截止時間是否還沒到。
     * @property ids 載入的骰子與點數面板識別碼。
     */
    private data class AbortedReplay(val deadline: Long, val deadlineAhead: Boolean, val ids: List<UUID>) {
        /** 載入的點數面板識別碼。 */
        val stageId: UUID get() = ids.last()
    }

    /**
     * 停止追蹤再重新追蹤後，伺服器上的實體狀態。
     *
     * @property kept 是否仍是原本的實體，沒有被移除。
     * @property reset 是否全部已設回未確認。
     */
    private data class Retracked(val kept: Boolean, val reset: Boolean)

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_opening_retirement"

    /** 骰子的生成來源識別。 */
    private const val DICE_SPAWN_SOURCE = "dice-roll-die"

    /** 骰子還沒開始擲時的動畫開始時間，與骰子同步資料的預設值相同。 */
    private const val NOT_STARTED = 0L

    /** 截止時間在之後的點數面板，距離目前世界時間的遊戲刻數。 */
    private const val FUTURE = 600L

    /** 截止時間已過的點數面板，距離目前世界時間的遊戲刻數。 */
    private const val PAST = -20L

    /** 重新追蹤檢查的實體離所在區塊靠牌桌那一側邊界的距離。 */
    private const val RETRACK_INSET = 1.5

    /** 屬於場次的牌與點棒放在重新追蹤的實體旁邊，沿 x 方向錯開的距離。 */
    private const val MATCH_OWNED_OFFSET = 3.0

    /** 重新追蹤檢查的骰子開始擲之前等待的遊戲刻數，讓截止時間遠在檢查結束之後。 */
    private const val RETRACK_DELAY_TICKS = 400

    /** 停住世界的檢查中，每項等待最多推進的刻數；比 [FUTURE] 與 [RETRACK_DELAY_TICKS] 都短。 */
    private const val HELD_WAIT_MAX_TICKS = 300L

    /** 找桌旁骰子與點數面板的水平與垂直範圍。 */
    private const val SEARCH_RADIUS = 16.0

    /** 重新載入被中止那一次投擲的點數面板時，截止時間距離載入時的刻數；遠多於整次自動測試會跑的刻數。 */
    private const val RELOADED_STAGE_DEADLINE_TICKS = 1_000_000L

    /** 點數面板存檔中的截止時間欄位，與 [DiceRollPresentationEntity] 的存檔格式相同。 */
    private const val STAGE_NBT_KEY_END_GAME_TIME = "EndGameTime"

    /** 點數面板存檔中的揭曉時間欄位，與 [DiceRollPresentationEntity] 的存檔格式相同。 */
    private const val STAGE_NBT_KEY_REVEAL_GAME_TIME = "RevealGameTime"
}
