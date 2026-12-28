package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestSoundRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.WorldPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.advanceHeldWorldTo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.entitySectionManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.whileWorldHeld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.observeAfterActionVoice
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startAutomaticOneHandMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.AutotestDisplayConfirmations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.SavedTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.awaitSyncBoundary
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.checkReloadedTablePresentationsNeverShown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.checkTableCleared
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.clientTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.recordTableContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.saveTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.waitUntilTablePresentationsRemoved
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.entity.Visibility
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid

/**
 * 一次性桌上表演（結算面板、和牌展示與特效、聲音時間線）只在桌子目前的表演識別碼仍有效時顯示與推進。
 *
 * - 聲音時間線在最後一個聲音的到期時間當 tick 仍會播放，播放後同一個 tick 移除；過了到期時間不播放，見 [checkLastTickSound]。
 * - 同一個實體停止追蹤再重新追蹤時是未確認的，由伺服器重新決定，見 [checkRetrackedPresentations]。
 * - 所在區塊被追蹤但沒有 tick 的表演，識別碼結束時也移除，見 [checkUntickedPresentationRetired]。
 * - 桌子經延遲確認已消失時，桌子的識別碼無效，到了播放時間的舊聲音也不播放，見 [checkMissingTable]。
 * - 加入佇列後停下的工作在桌子清除暫時呈現後放行，不生成一次性表演；之後的工作照常生成，見 [checkHeldWorkAfterClear]。
 * - 中止對局回到房間後，結束那一場的識別碼無效，見 [checkHeldWorkAfterClear]。
 * - 對局自然打完回到房間時，正式的回房清除收掉那一場，見 [checkNaturalReturnClear]。
 * - 不播放的檢查都在之後擺的對照聲音到達客戶端之後才判斷：伺服器依序送出聲音，對照到了表示之前的聲音若有播放也已到達。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓共用牌桌回到房間。
 */
internal object AutotestTablePresentationStep : AutotestStep {
    override val id: String = "table-presentations"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        try {
            // 這幾項以遊戲時間排定播放時刻，並在播放之前從用戶端觀察，所以停住世界一刻一刻推進：用掉的刻數每次都一樣。
            if (context.check("A game is ready before the held presentation checks", context.ensureGameRunning())) {
                val pace = WorldPace.Held("the held presentation checks", maxTicks = HELD_WAIT_MAX_TICKS)
                context.whileWorldHeld(pace.subject) {
                    context.checkLastTickSound(tableId, pace)
                    context.checkRetrackedPresentations(pace)
                    context.checkUntickedPresentationRetired(pace)
                    context.checkMissingTable(tableId, pace)
                }
            }
            context.checkHeldWorkAfterClear(tableId)
            context.checkNaturalReturnClear(tableId)
        } finally {
            withContext(NonCancellable) {
                val inRoom = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the table presentation step")
                context.check("The table is a room at the end of the step", inRoom)
            }
        }
    }

    /**
     * 在玩家旁邊依序擺兩個聲音時間線，各自在同一個伺服器工作內立刻執行第一次 tick，那時的世界時間就是擺放當下：
     *
     * - 到期時間是上一個 tick 的：已過截止時間，第一次 tick 就移除，聲音沒有播放。
     * - 到期時間是擺放當下的：正好是到期時間，聲音播放後同一個 tick 移除。它也是前一個的對照。
     *
     * @param tableId 牌桌識別碼。
     * @param pace 世界前進的方式。
     */
    private suspend fun AutotestContext.checkLastTickSound(tableId: Uuid, pace: WorldPace) {
        val baseline = AutotestRuntime.peekSounds().size
        val removed = onServer { server ->
            val key = checkNotNull(AutotestWorldServices.services(server).activeTablePresentations.current(tableId))
            val expired = spawnSound(server, tableId, key, EXPIRED_SOUND_ID, expiresAfterTicks = -1)
            val lastTick = spawnSound(server, tableId, key, CONTROL_SOUND_ID, expiresAfterTicks = 0)
            expired.isRemoved to lastTick.isRemoved
        }
        check("A sound timeline past its last expiry is removed on its first tick", removed.first)
        check("A sound timeline on its last expiry tick is removed after playing", removed.second)
        val played = waitUntil(pace) { soundsSince(baseline).any { it == CONTROL_SOUND_ID } }
        check("A sound timeline plays its sound on the last expiry tick", played)
        check("A sound timeline past its last expiry plays nothing", played && soundsSince(baseline).none { it == EXPIRED_SOUND_ID })
    }

    /**
     * 在玩家旁邊擺一個聲音時間線，只有一個聲音，並在同一個伺服器工作內立刻執行它的第一次 tick。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param tableId 所屬桌子。
     * @param key 寫入的表演識別碼。
     * @param soundId 聲音。
     * @param expiresAfterTicks 聲音的到期時間距離目前世界時間的遊戲刻數。到期時間之前 [SOUND_GRACE_TICKS] 是播放時間。
     * @return 實體。
     */
    private fun spawnSound(server: MinecraftServer, tableId: Uuid, key: Uuid, soundId: String, expiresAfterTicks: Long): MahjongSoundTimelineEntity {
        val level = server.overworld()
        val position = server.playerList.players.first().position()
        val entity = MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
            moveTo(position.x, position.y + 1.0, position.z, 0f, 0f)
            configure(
                tableId = tableId,
                soundId = soundId,
                volume = 1f,
                pitch = 1f,
                playAtGameTime = level.gameTime + expiresAfterTicks - SOUND_GRACE_TICKS,
            )
            bindPresentation(key)
        }
        check(level.addFreshEntity(entity)) { "The sound timeline was not added" }
        entity.tick()
        return entity
    }

    /**
     * 停止追蹤再重新追蹤：在牌桌區塊旁邊的區塊擺兩個很久以後才播放的聲音時間線，各屬於一張合成的桌子。
     *
     * - 讓區塊的實體停止追蹤再恢復，同一個伺服器工作內完成，實體留在記憶體中。停止追蹤時把它們設回未確認。
     * - 停止追蹤期間讓其中一張桌子的識別碼無效：重新配對後客戶端從未把它當成已確認的，隨後移除。
     * - 另一個：重新配對後再次確認。
     *
     * @param pace 世界前進的方式。
     */
    private suspend fun AutotestContext.checkRetrackedPresentations(pace: WorldPace) {
        val active = AutotestWorldServices.services().activeTablePresentations
        val staleTable = Uuid.random()
        val liveTable = Uuid.random()
        val tableChunk = ChunkPos(AutotestTable.POSITION)
        val chunk = ChunkPos(tableChunk.x, tableChunk.z + 1)
        val tableCenter = Vec3.atCenterOf(AutotestTable.POSITION)
        val origin = Vec3(tableCenter.x, tableCenter.y + 1.0, chunk.minBlockZ + RETRACK_INSET)
        val ticking = onServer { server -> entitySectionManager(server.overworld()).canPositionTick(chunk) }
        if (!check("The re-track chunk is loaded and ticking", ticking)) return
        val spawned = onServer { server ->
            val level = server.overworld()
            listOf(staleTable, liveTable).associateWith { table ->
                val offset = if (table == staleTable) 0.0 else 1.0
                MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
                    moveTo(origin.x + offset, origin.y, origin.z, 0f, 0f)
                    configure(tableId = table, soundId = STALE_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + RETRACK_PLAY_TICKS)
                    bindPresentation(active.previewKey(table))
                    check(level.addFreshEntity(this)) { "The sound timeline was not added" }
                }
            }
        }
        val ids = spawned.mapValues { (_, entity) -> entity.uuid }
        val shown = waitUntil(pace) { ids.values.all { id -> clientTablePresentation(id)?.displayConfirmed == true } }
        if (!check("The client has the spawned sound timelines confirmed", shown)) return
        val firstPairing = ids.values.associateWith { id -> checkNotNull(clientTablePresentation(id)) }

        // 第一次配對的確認都套用之後才開始重新配對的紀錄；仍有效的那一個是它的對照。
        if (!check("The first pairing is fully applied before re-tracking", awaitSyncBoundary())) return
        AutotestDisplayConfirmations.observe { retrack ->
            // 區塊設為隱藏後，下一個 tick 會把其中的實體存回區塊並移除，所以停止追蹤與恢復要在同一個伺服器工作內完成。
            val retracked = onServer { server ->
                val manager = entitySectionManager(server.overworld())
                manager.updateChunkStatus(chunk, Visibility.HIDDEN)
                active.endPreview(staleTable)
                manager.updateChunkStatus(chunk, Visibility.TICKING)
                spawned.values.none(Entity::isRemoved) to spawned.values.none { it.displayConfirmed }
            }
            check("Re-tracked sound timelines stay the same instances", retracked.first)
            check("Stopping tracking resets their confirmation", retracked.second)

            val stale = checkNotNull(ids[staleTable])
            check("A re-tracked sound timeline of an invalidated key is removed", waitUntilTablePresentationsRemoved(listOf(stale), pace))
            check("The client never shows a re-tracked sound timeline of an invalidated key", !retrack.anyConfirmed(listOf(stale)))

            val live = checkNotNull(ids[liveTable])
            val reconfirmed = waitUntil(pace) { clientTablePresentation(live)?.takeIf { it !== firstPairing[live] }?.displayConfirmed == true }
            check("A re-tracked sound timeline of an active key is confirmed again", reconfirmed)
            check("The re-tracking confirmation record has the active key's sound timeline", retrack.allConfirmed(listOf(live)))
            onServer { _ -> active.endPreview(liveTable) }
            check("It is removed once its key is invalidated", waitUntilTablePresentationsRemoved(listOf(live), pace))
        }
    }

    /**
     * 所在區塊被追蹤但沒有 tick 的表演：在牌桌區塊旁邊的區塊擺一個很久以後才播放、屬於一張合成桌子的聲音時間線，
     * 確認後把區塊設為只追蹤、不 tick。
     *
     * - 識別碼仍有效時留著，期間沒有 tick。
     * - 結束識別碼後，實體自己沒有 tick 也在下一個 tick 結束之前移除，客戶端也收到移除。
     * - 結束時（包括檢查失敗）把區塊設回可 tick。
     *
     * @param pace 世界前進的方式。
     */
    private suspend fun AutotestContext.checkUntickedPresentationRetired(pace: WorldPace.Held) {
        val active = AutotestWorldServices.services().activeTablePresentations
        val table = Uuid.random()
        val tableChunk = ChunkPos(AutotestTable.POSITION)
        val chunk = ChunkPos(tableChunk.x, tableChunk.z + 1)
        val tableCenter = Vec3.atCenterOf(AutotestTable.POSITION)
        val origin = Vec3(tableCenter.x, tableCenter.y + 1.0, chunk.minBlockZ + RETRACK_INSET)
        val ticking = onServer { server -> entitySectionManager(server.overworld()).canPositionTick(chunk) }
        if (!check("The unticked chunk is loaded and ticking before the check", ticking)) return
        val entity = onServer { server ->
            val level = server.overworld()
            MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
                moveTo(origin.x, origin.y, origin.z, 0f, 0f)
                configure(tableId = table, soundId = STALE_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + RETRACK_PLAY_TICKS)
                bindPresentation(active.previewKey(table))
                check(level.addFreshEntity(this)) { "The sound timeline was not added" }
            }
        }
        try {
            val shown = waitUntil(pace) { clientTablePresentation(entity.uuid)?.displayConfirmed == true }
            if (!check("The client has the sound timeline confirmed", shown)) return
            val untickedAt = onServer { server ->
                val manager = entitySectionManager(server.overworld())
                manager.updateChunkStatus(chunk, Visibility.TRACKED)
                entity.tickCount.takeIf { !manager.canPositionTick(chunk) }
            }
            if (!check("The chunk is tracked without ticking", untickedAt != null)) return
            val waitUntilTime = onServer { server -> server.overworld().gameTime + UNTICKED_WAIT_TICKS }
            if (!advanceHeldWorldTo(pace.subject, waitUntilTime)) return
            val kept = onServer { _ -> !entity.isRemoved && entity.tickCount == untickedAt }
            if (!check("An unticked presentation of an active key stays and does not tick", kept)) return
            if (!check("The client still has the unticked sound timeline", clientTablePresentation(entity.uuid) != null)) return
            // 在下一個 tick 結束之後、再下一個 tick 開始時（世界時間比結束時多一）記下實體是否已移除。
            val removedByNextTickEnd = CompletableDeferred<Boolean>()
            onServer { server ->
                active.endPreview(table)
                val endedAt = server.overworld().gameTime
                AutotestWorldServices.runtime(server).events.onServerTickStart { ticking ->
                    if (!removedByNextTickEnd.isCompleted && ticking.overworld().gameTime >= endedAt + 1) removedByNextTickEnd.complete(entity.isRemoved)
                }
            }
            if (!check("The tick after the next one starts", waitUntil(pace) { removedByNextTickEnd.isCompleted })) return
            check("An unticked presentation is removed by the end of the next tick once its key ends", removedByNextTickEnd.await())
            check("It was removed without ticking", onServer { _ -> entity.tickCount == untickedAt })
            check("The client receives the removal", waitUntil(pace) { clientTablePresentation(entity.uuid) == null })
        } finally {
            withContext(NonCancellable) {
                onServer { server ->
                    entitySectionManager(server.overworld()).updateChunkStatus(chunk, Visibility.TICKING)
                    active.endPreview(table)
                    if (!entity.isRemoved) entity.discard()
                }
            }
        }
    }

    /**
     * 桌子經延遲確認已消失：在遠處沒有載入的區塊登記一張不存在的桌子，強制載入那個區塊。
     *
     * - 位置驗證在區塊載入後兩次確認桌子不在，清除桌子的暫時呈現，桌子的識別碼無效，位置索引移除這張桌子。
     * - 之後以那個識別碼存下的聲音時間線重新載入：移除，客戶端從未把它當成已確認的。
     * - 以那個識別碼擺一個已到播放時間的聲音時間線：第一次 tick 就移除，不播放。對照是之後擺在共用牌桌、以它目前識別碼播放的聲音。
     *
     * @param tableId 共用牌桌識別碼，對照聲音屬於它。
     * @param pace 世界前進的方式。
     */
    private suspend fun AutotestContext.checkMissingTable(tableId: Uuid, pace: WorldPace) {
        val services = AutotestWorldServices.services()
        val missingTableId = Uuid.random()
        val tableChunk = ChunkPos(AutotestTable.POSITION)
        val chunk = ChunkPos(tableChunk.x + MISSING_TABLE_CHUNK_OFFSET, tableChunk.z)
        val pos = BlockPos(chunk.middleBlockX, AutotestTable.POSITION.y, chunk.middleBlockZ)
        val loadedBefore = onServer { server -> server.overworld().chunkSource.hasChunk(chunk.x, chunk.z) }
        if (!check("The missing-table chunk is not loaded yet", !loadedBefore)) return
        val (key, saved) = onServer { server ->
            val level = server.overworld()
            services.tableLocationRegistry.put(missingTableId, level.toTableLocation(pos))
            val key = services.activeTablePresentations.previewKey(missingTableId)
            val position = server.playerList.players.first().position()
            val template = MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
                moveTo(position.x, position.y + 1.0, position.z, 0f, 0f)
                configure(tableId = missingTableId, soundId = STALE_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + RETRACK_PLAY_TICKS)
                bindPresentation(key)
            }
            level.setChunkForced(chunk.x, chunk.z, true)
            key to saveTablePresentation(template)
        }
        try {
            val invalidated = waitUntil(pace) { onServer { _ -> !services.activeTablePresentations.isActive(missingTableId, key) } }
            check("A table confirmed missing has its presentation key invalidated", invalidated)
            val unindexed = waitUntil(pace) { onServer { _ -> services.tableLocationRegistry.get(missingTableId) == null } }
            check("A table confirmed missing leaves the location index", unindexed)
            checkReloadedTablePresentationsNeverShown(listOf(saved), "of a table confirmed missing", pace = pace)
            val baseline = AutotestRuntime.peekSounds().size
            val staleRemoved = onServer { server ->
                val stale = spawnSound(server, missingTableId, key, STALE_SOUND_ID, expiresAfterTicks = SOUND_GRACE_TICKS)
                spawnSound(server, tableId, checkNotNull(AutotestWorldServices.services(server).activeTablePresentations.current(tableId)), CONTROL_SOUND_ID, expiresAfterTicks = 0)
                stale.isRemoved
            }
            check("A due sound timeline of a table confirmed missing is removed on its first tick", staleRemoved)
            val controlled = waitUntil(pace) { soundsSince(baseline).any { it == CONTROL_SOUND_ID } }
            check("The control sound after the missing table's sound plays", controlled)
            check("A due sound timeline of a table confirmed missing plays nothing", controlled && soundsSince(baseline).none { it == STALE_SOUND_ID })
        } finally {
            withContext(NonCancellable) {
                onServer { server ->
                    server.overworld().setChunkForced(chunk.x, chunk.z, false)
                    services.activeTablePresentations.endPreview(missingTableId)
                }
            }
        }
    }

    /**
     * 停下的工作在清除後放行：載入立直後自摸一發的場景，關上牌桌後宣告立直，立直的牌桌步驟在檢查之前停下。
     *
     * - 停下期間讓桌子的識別碼無效（與清除桌子暫時呈現時相同），再打開牌桌：立直步驟照常移動牌，但不生成立直語音的聲音時間線，
     *   也不播立直的語音。這個場景在自摸之前只有立直會生成動作語音，以生成故障掛鉤記下這段期間的動作語音生成。
     * - 之後自摸：自摸的語音照常播放，和牌結算以新的識別碼確認並顯示。
     * - 存下和牌結算後中止對局回到房間，再載入它：移除，客戶端從未把它當成已確認的。
     *
     * @param tableId 牌桌識別碼。
     */
    private suspend fun AutotestContext.checkHeldWorkAfterClear(tableId: Uuid) {
        if (!check("A game is ready before the held-work scenario", ensureGameRunning())) return
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!check("The held-work scenario loads", answered && feedback.succeeded, detail)) return
        if (!check("The held-work scenario presentation finishes", waitUntilTableIdle())) return
        val matchId = AutotestWorldServices.services().authoritativeStore.state.value.games[tableId]?.matchId
        if (!check("The held-work scenario has a game at the table", matchId != null) || matchId == null) return
        val riichi = waitForAction(RiichiGameAction.Riichi.id)
        if (!check("Riichi is offered", riichi != null, offeredActions()) || riichi == null) return

        val active = AutotestWorldServices.services().activeTablePresentations
        val gate = AutotestWorldServices.debug().presentationGate
        val spawnFault = AutotestWorldServices.debug().spawnFault
        val actionSoundSpawns = AtomicInteger()
        val baseline = AutotestRuntime.peekSounds().size
        gate.close(tableId)
        spawnFault.fail(tableId, ACTION_SOUND_SOURCE) { actionSoundSpawns.incrementAndGet() }
        try {
            if (!check("Riichi is accepted", submit(riichi))) return
            val held = awaitWhileMatchAt("The riichi table steps wait before their check", tableId, matchId) {
                gate.held(tableId).any { it.operation == TABLE_STEPS_OPERATION }
            }
            if (!held) return
            onServer { _ -> active.invalidate(tableId, checkNotNull(AutotestWorldServices.services().authoritativeStore.state.value.games[tableId]).matchId) }
            gate.open(tableId)
            if (!check("The held riichi presentation finishes", waitUntilTableIdle())) return
        } finally {
            gate.open(tableId)
            spawnFault.restore(tableId, ACTION_SOUND_SOURCE)
        }
        check("The held riichi steps spawn no action voice after the clear", actionSoundSpawns.get() == 0, "${actionSoundSpawns.get()} spawn attempts")
        check("The held riichi call is not voiced after the clear", soundsSince(baseline).none { it == RiichiGameActionVoiceSoundIds.RIICHI })

        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered on the ippatsu draw", tsumo != null, offeredActions()) || tsumo == null) return
        // 結算面板有期限，在伺服器確認它顯示、而且自摸語音已播完的那一刻觀察。
        val observed = observeAfterActionVoice(
            tableId = tableId,
            subject = "the win settlement",
            condition = { server -> winSettlements(server, tableId).any { it.displayConfirmed } },
            trigger = { check("Tsumo is accepted", submit(tsumo)) },
            observe = {
                check("The tsumo call is voiced", soundsSince(baseline).any { it == RiichiGameActionVoiceSoundIds.TSUMO }, "${soundsSince(baseline)}") &&
                    check("The win settlement is confirmed and shown", clientWinSettlements(tableId).any { it.displayConfirmed })
            },
        )
        if (!observed) return

        val saved = onServer { server -> winSettlements(server, tableId).map(::saveTablePresentation) }
        if (!check("The win settlement is on the server", saved.isNotEmpty())) return
        if (!check("The table returns to its room", endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest aborts during the win settlement"))) return
        // 回房的正式清除對這一場執行過之後，結算面板不會再被移除。
        val clears = AutotestWorldServices.debug().removedMatchClears
        awaitCheck("The win settlement is removed with the match", "the win settlement removal") {
            onServer { server ->
                val left = winSettlements(server, tableId).size
                when {
                    left == 0 -> AutotestWaitOutcome.Ready(Unit)
                    clears.wasCleared(tableId, matchId) -> AutotestWaitOutcome.Failed("$left win settlements are left after the match was cleared")
                    else -> AutotestWaitOutcome.Pending("$left win settlements, the match is not cleared yet")
                }
            }
        }
        checkReloadedTablePresentationsNeverShown(saved, "of an aborted match")
    }

    /**
     * 對局自然打完回到房間時，正式的回房清除收掉那一場：
     *
     * - 把房間改成一局戰，開一場自動打到終局，在回到房間之前停住：記下那一場的牌、點棒與桌面物件、桌中央的局況顯示（客戶端也在追蹤），以及那一場的
     *   表演識別碼，並以它存下一個很久以後才播放的聲音時間線。
     * - 放行後房間恢復，那一場確實執行了正式清除，牌桌收乾淨（見 [checkTableCleared]）。
     * - 存下的聲音時間線重新載入後移除，客戶端從未把它當成已確認的。
     * - 收尾時（包括檢查失敗而提早結束時）放行、讓牌桌回到房間，並還原房間原本的設定。
     *
     * @param tableId 牌桌識別碼。
     */
    private suspend fun AutotestContext.checkNaturalReturnClear(tableId: Uuid) {
        val name = "natural return"
        if (!check("[$name] The table is a room first", endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for a natural return"))) return
        val services = AutotestWorldServices.services()
        val original = services.roomRepository.getRoom(tableId)?.gameConfig
        if (!check("[$name] The room has settings", original != null)) return
        val returnGate = AutotestWorldServices.debug().returnGate
        returnGate.arm(tableId)
        try {
            val started = startAutomaticOneHandMatch(tableId, checkNotNull(original)) ?: return
            val held = awaitWhileMatchAt("[$name] The match ends and waits before returning to the room", tableId, started.matchId) {
                returnGate.heldMatch(tableId) == started.matchId
            }
            if (!held) return
            val key = onServer { _ -> services.activeTablePresentations.current(tableId) }
            if (!check("[$name] The ended match has a presentation key", key != null)) return
            val saved = onServer { server -> soundTimelineBoundTo(server, tableId, checkNotNull(key)) }
            val recorded = recordTableContent(name, tableId, started.matchId) ?: return
            check("[$name] The match has table objects before the room return", recorded.props.isNotEmpty())
            returnGate.release(tableId)
            if (!awaitMatchReturn(tableId, started.matchId)) return
            // 回房提交之後才排入正式清除，先等到它對這一場執行過。牌桌已不是這一場回來的房間時清除不會再來。
            val clears = AutotestWorldServices.debug().removedMatchClears
            val cleared = awaitServerOutcome(
                operation = "[$name] the ended match's clear",
                sample = { server -> clears.wasCleared(tableId, started.matchId) to VenueSnapshot.read(AutotestWorldServices.services(server), tableId) },
                evaluate = { (wasCleared, venue) ->
                    when {
                        wasCleared -> AutotestWaitOutcome.Ready(Unit)
                        venue.game != null || venue.room?.lastMatchId != started.matchId -> AutotestWaitOutcome.Failed("The table moved on before the clear: $venue")
                        else -> AutotestWaitOutcome.Pending("Not cleared yet")
                    }
                },
            )
            if (!check("[$name] The ended match's resources are cleared", cleared is AutotestWaitResult.Ready, (cleared as? AutotestWaitResult.Failed)?.reason)) return
            if (!checkTableCleared(name, tableId, key, recorded)) return
            checkReloadedTablePresentationsNeverShown(listOf(saved), "of a match that returned to its room")
        } finally {
            withContext(NonCancellable) {
                returnGate.release(tableId)
                val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the natural return check")
                if (check("[$name] The table is a room at the end", inRoom) && services.roomRepository.getRoom(tableId)?.gameConfig != original) {
                    applyRoomSettings(tableId, checkNotNull(original), "[$name] The room uses its original settings")
                }
            }
        }
    }

    /**
     * 存下一個在玩家旁邊、很久以後才播放、帶著 [key] 的聲音時間線。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @param key 表演識別碼。
     * @return 存檔資料。
     */
    private fun soundTimelineBoundTo(server: MinecraftServer, tableId: Uuid, key: Uuid): SavedTablePresentation {
        val level = server.overworld()
        val position = server.playerList.players.first().position()
        val template = MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
            moveTo(position.x, position.y + 1.0, position.z, 0f, 0f)
            configure(tableId = tableId, soundId = STALE_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + RETRACK_PLAY_TICKS)
            bindPresentation(key)
        }
        return saveTablePresentation(template)
    }

    /**
     * 從 [baseline] 之後記錄的聲音播放要求。
     *
     * @param baseline 之前記錄的數量。
     * @return 聲音識別碼，依發生順序。
     */
    private fun soundsSince(baseline: Int): List<String> = AutotestRuntime.peekSounds().drop(baseline).map(AutotestSoundRequest::soundId)

    /**
     * 伺服器上桌旁屬於這張牌桌的和牌結算。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 和牌結算。
     */
    private fun winSettlements(server: MinecraftServer, tableId: Uuid): List<WinSettlementPresentationEntity> = server.overworld()
        .getEntitiesOfClass(WinSettlementPresentationEntity::class.java, AABB(AutotestTable.POSITION).inflate(SEARCH_RADIUS)) { it.managedTableId == tableId }

    /**
     * 客戶端上這張牌桌的和牌結算。
     *
     * @param tableId 牌桌識別碼。
     * @return 和牌結算。
     */
    private fun AutotestContext.clientWinSettlements(tableId: Uuid): List<WinSettlementPresentationEntity> = client.level?.entitiesForRendering()?.filterIsInstance<WinSettlementPresentationEntity>()?.filter { it.managedTableId == tableId }.orEmpty()

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_table_presentations"

    /** 立直後自摸一發的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo"

    /** 動作語音的聲音時間線的生成來源。 */
    private const val ACTION_SOUND_SOURCE = "game-action-sound"

    /** 牌桌步驟在等待點上的操作名稱。 */
    private const val TABLE_STEPS_OPERATION = "publishTableSteps"

    /** 已過到期時間、不該播放的聲音。這個步驟的牌桌是日麻對局，不會播放台麻的語音，以下檢查用的聲音都一樣。 */
    private const val EXPIRED_SOUND_ID = "mahjongcraft:voice.taiwan.ready"

    /** 識別碼已無效、不該播放的聲音。 */
    private const val STALE_SOUND_ID = "mahjongcraft:voice.taiwan.chi"

    /** 對照用、應該播放的聲音。 */
    private const val CONTROL_SOUND_ID = "mahjongcraft:voice.taiwan.hu"

    /** 聲音時間線的聲音在排程時間之後仍可播放的遊戲刻數，與聲音時間線相同。 */
    private const val SOUND_GRACE_TICKS = 20L

    /** 重新追蹤與桌子消失檢查的聲音時間線，播放時間距離目前世界時間的遊戲刻數，遠在檢查結束之後。 */
    private const val RETRACK_PLAY_TICKS = 2_000L

    /** 區塊設為只追蹤後，確認有效的表演留著且沒有 tick 前等待的遊戲刻數。 */
    private const val UNTICKED_WAIT_TICKS = 5L

    /** 停住世界的檢查中，每項等待最多推進的刻數；遠小於 [RETRACK_PLAY_TICKS]。 */
    private const val HELD_WAIT_MAX_TICKS = 600L

    /** 重新追蹤檢查的實體離所在區塊靠牌桌那一側邊界的距離。 */
    private const val RETRACK_INSET = 1.5

    /** 不存在的桌子所在區塊與牌桌區塊的距離，以區塊計，在玩家的載入範圍之外。 */
    private const val MISSING_TABLE_CHUNK_OFFSET = 64

    /** 找桌旁和牌結算的水平與垂直範圍。 */
    private const val SEARCH_RADIUS = 16.0
}
