@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.HandOrderSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileDimensions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.concurrent.CompletableFuture
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入場景換成新的開局時，本人手牌在新對局狀態與手牌排列紀錄以不同順序到達時的擺放與視線選取。
 *
 * - 排列紀錄先到：扣住送給本人的桌子視圖，等新開局的排列已生效、用戶端仍是舊開局的對局狀態時，手牌依新開局的排列擺放，
 *   視線對準的牌就是選到的牌。放行後擺放不變，沿同一個視線方向仍選到同一張牌。
 * - 對局狀態先到：扣住送給本人的手牌排列紀錄，新的對局狀態套用後，新開局還沒有時間軸，手牌依快照擺放，視線對準的牌就是選到的牌。
 *   放行後改用新開局的排列。
 * - 只有新開局的開頭先到：扣住送給本人的桌子視圖與排列項目，收到新開局的開頭時仍用舊開局的時間軸，新的牌都留在伺服器擺放的位置，
 *   視線對準的牌就是選到的牌。放行後改用新開局的排列。
 * - 視線對準牌看得見的位置：本幀擺放位置底面中心往上半個牌厚，不經過受測的選取範圍計算。
 *   優先挑視線不會穿過伺服器包圍盒的牌，這時只有用本幀擺放選取才選得到它；沒有這種牌時，改為檢查每張牌的本幀擺放位置與伺服器位置相同。
 * - 每種順序都在視線對準時截圖，放行後都檢查手牌靜止時的排列與擺放，見 [checkHandOrderAtRest]。
 */
internal object AutotestHandOrderArrivalStep : AutotestStep {
    override val id: String = "hand-order-arrival"

    override suspend fun run(context: AutotestContext) {
        context.entriesFirst()
        context.gameFirst()
        context.resetFirst()
    }

    /** 新開局的排列紀錄先於新的對局狀態到達。 */
    private suspend fun AutotestContext.entriesFirst() {
        val label = "entries before the game"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val oldGeneration = checkNotNull(store.openingGeneration(tableId))
        val held = withHeldPackets(MahjongChannels.observerView.channelId) { gate ->
            if (!loadScenario(label)) return@withHeldPackets null
            val reached = waitUntil(ARRIVAL_TIMEOUT) { handOrderSample(tableId)?.isNewerThan(oldGeneration) == true }
            if (!check("The new opening's hand order applies before its game ($label)", reached, handOrderSample(tableId).toString())) return@withHeldPackets null
            if (!check("The table is idle ($label)", waitUntilTableIdle())) return@withHeldPackets null
            val settled = waitUntil(ARRIVAL_TIMEOUT) { handOrderSample(tableId)?.latestEffectiveAt.let { it == null || it <= worldTime() } }
            if (!check("The hand order has no pending entry ($label)", settled)) return@withHeldPackets null
            val sample = checkNotNull(handOrderSample(tableId))
            val gameHeld = store.openingGeneration(tableId) == oldGeneration && gate.heldCounts.isNotEmpty()
            if (!check("The client still has the old opening's game ($label)", gameHeld, "generation ${store.openingGeneration(tableId)}, held ${gate.heldCounts}")) return@withHeldPackets null
            if (!check("The hand order comes from the new opening ($label)", sample.isNewerThan(oldGeneration), sample.toString())) return@withHeldPackets null
            val rendered = checkTilePositions(label, tableId) { it.sample.isNewerThan(oldGeneration) && isSettledAt(it.sample, it.worldTime) } ?: return@withHeldPackets null
            HandView.capture(this, label, rendered.sample, screenshotName = "entries-first-held")
        } ?: return
        val applied = waitUntil(ARRIVAL_TIMEOUT) { checkNotNull(store.openingGeneration(tableId)) > oldGeneration }
        if (!check("The new game applies after its release ($label)", applied)) return
        val rendered = checkHandOrderAtRest(label = "after the held game arrives", requireTimeline = true) ?: return
        val released = HandView.positionsOf(this, rendered.sample)
        check("The hand keeps its layout when the game arrives ($label)", held.sameLayoutAs(released), "held ${held.positions}, released $released")
        val targeted = targetedAlong(held.aim)
        check("The same line of sight selects the same tile when the game arrives ($label)", targeted == held.aim.tile, "held ${held.aim.tile}, released $targeted")
    }

    /** 新的對局狀態先於新開局的排列紀錄到達。 */
    private suspend fun AutotestContext.gameFirst() {
        val label = "game before the hand order"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
        val oldGeneration = checkNotNull(store.openingGeneration(tableId))
        withHeldPackets(MahjongChannels.handOrderReset.channelId, MahjongChannels.handOrderEntry.channelId) { gate ->
            if (!loadScenario(label)) return@withHeldPackets null
            val applied = waitUntil(ARRIVAL_TIMEOUT) { checkNotNull(store.openingGeneration(tableId)) > oldGeneration }
            if (!check("The new game applies before its hand order ($label)", applied)) return@withHeldPackets null
            if (!check("The table is idle ($label)", waitUntilTableIdle())) return@withHeldPackets null
            waitTicks(1)
            val newGeneration = checkNotNull(store.openingGeneration(tableId))
            val generations = controller.handOrderTimelineGenerations(tableId, checkNotNull(store.matchId(tableId)))
            val heldOrder = (gate.heldCounts[MahjongChannels.handOrderReset.channelId] ?: 0) > 0 && newGeneration !in generations
            if (!check("The new opening has no hand order timeline yet ($label)", heldOrder, "generation $newGeneration, timelines $generations, held ${gate.heldCounts}")) return@withHeldPackets null
            val sample = handOrderSample(tableId)
            if (!check("The hand follows the snapshot until its hand order arrives ($label)", sample != null && !sample.fromTimeline, sample.toString())) return@withHeldPackets null
            val rendered = checkTilePositions(label, tableId) { !it.sample.fromTimeline } ?: return@withHeldPackets null
            HandView.capture(this, label, rendered.sample, screenshotName = "game-first-held")
        } ?: return
        if (!waitForCurrentTimeline(label, tableId)) return
        checkHandOrderAtRest(label = "after the held hand order arrives", requireTimeline = true)
    }

    /** 新開局的排列紀錄開頭先到，對局狀態與排列項目都還沒到。 */
    private suspend fun AutotestContext.resetFirst() {
        val label = "reset before the game and entries"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
        val oldGeneration = checkNotNull(store.openingGeneration(tableId))
        val matchId = checkNotNull(store.matchId(tableId))
        val localId = checkNotNull(client.player).uuid.toKotlinUuid()
        val fromOldTimeline = { sample: HandOrderSample? -> sample != null && sample.timelineMatchId == matchId && sample.timelineOpeningGeneration == oldGeneration }
        val before = waitUntil(ARRIVAL_TIMEOUT) { fromOldTimeline(handOrderSample(tableId)) }
        if (!check("The hand follows the current opening's timeline before loading ($label)", before, handOrderSample(tableId).toString())) return
        val newGeneration = withHeldPackets(MahjongChannels.observerView.channelId, MahjongChannels.handOrderEntry.channelId) { gate ->
            if (!loadScenario(label)) return@withHeldPackets null
            val reset = waitUntil(ARRIVAL_TIMEOUT) { controller.handOrderTimelineGenerations(tableId, matchId).any { it > oldGeneration } }
            val heldGeneration = controller.handOrderTimelineGenerations(tableId, matchId).max()
            if (!check("The new opening's reset arrives ($label)", reset, controller.handOrderTimelineGenerations(tableId, matchId).toString())) return@withHeldPackets null
            if (!check("The table is idle ($label)", waitUntilTableIdle())) return@withHeldPackets null
            val handIds = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players
                ?.firstOrNull { it.id == localId }?.hand?.allTiles?.map { it.id }.orEmpty()
            val spawned = waitUntil(ARRIVAL_TIMEOUT) { handIds.isNotEmpty() && handIds.all { tileEntity(it) != null } }
            if (!check("The new hand tiles reach the client ($label)", spawned, handIds.toString())) return@withHeldPackets null
            waitTicks(1)
            if (!check("The client renders a frame with the new hand tiles ($label)", waitForRenderedFrame())) return@withHeldPackets null
            val held = store.openingGeneration(tableId) == oldGeneration && (gate.heldCounts[MahjongChannels.handOrderEntry.channelId] ?: 0) > 0
            if (!check("The game and the entries are still held ($label)", held, "generation ${store.openingGeneration(tableId)}, held ${gate.heldCounts}")) return@withHeldPackets null
            val sample = controller.seatedHandFrame(tableId)?.sample
            if (!check("The rendered hand order stays with the old opening's timeline ($label)", fromOldTimeline(sample), sample.toString())) return@withHeldPackets null
            val tiles = handIds.map { checkNotNull(tileEntity(it)) }
            if (!check("The new hand tiles stay where the server places them ($label)", tiles.none { controller.display(it) != null })) return@withHeldPackets null
            val aim = aimAt(tiles[tiles.size / 2])
            val targeted = targetedAlong(aim, screenshotName = "reset-first-held")
            heldGeneration.takeIf { check("The crosshair selects the tile it aims at ($label)", targeted == aim.tile, "aimed ${aim.tile}, selected $targeted") }
        } ?: return
        val loaded = waitUntil(ARRIVAL_TIMEOUT) { store.openingGeneration(tableId) == newGeneration }
        if (!check("The game of the held opening applies after its release ($label)", loaded, "expected $newGeneration, client ${store.openingGeneration(tableId)}")) return
        if (!waitForCurrentTimeline(label, tableId)) return
        checkHandOrderAtRest(label = "after the held game and entries arrive", requireTimeline = true)
    }

    /**
     * 扣住送給本人的指定頻道封包，執行 [block] 後放行。
     *
     * - 換上與放行都在伺服器執行緒進行；放行用換上時的伺服器，[block] 失敗或被取消時也會放行。
     * - 放行最多等 [RELEASE_TIMEOUT]；逾時只停止等待並記錄失敗，已排入伺服器的放行照常執行。
     *
     * @param channels 要扣住的頻道。
     * @param block 扣住期間執行的檢查。
     * @return [block] 的結果。
     */
    private suspend fun <T> AutotestContext.withHeldPackets(vararg channels: ResourceLocation, block: suspend (AutotestPacketGate) -> T): T {
        val server = checkNotNull(client.singleplayerServer) { "No integrated server" }
        val gate = AutotestPacketGate(checkNotNull(client.player).uuid, channels.toSet())
        try {
            onServer { gate.install() }
            return block(gate)
        } finally {
            // 檢查失敗或步驟被取消時也要放行，否則之後的步驟收不到封包。
            withContext(NonCancellable) {
                val release = CompletableFuture.runAsync(gate::release, server)
                val released = waitUntil(RELEASE_TIMEOUT) { release.isDone }
                check("The held packets are released", released && !release.isCompletedExceptionally)
            }
        }
    }

    /**
     * 等本人手牌改用目前開局的時間軸。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param tableId 本人所坐的桌子。
     * @return 在時限內改用時為 true。失敗時已記錄。
     */
    private suspend fun AutotestContext.waitForCurrentTimeline(label: String, tableId: Uuid): Boolean {
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val current = waitUntil(ARRIVAL_TIMEOUT) {
            val sample = handOrderSample(tableId)
            sample != null && sample.timelineMatchId == store.matchId(tableId) && sample.timelineOpeningGeneration == store.openingGeneration(tableId)
        }
        return check("The hand switches to the current opening's timeline after the release ($label)", current, handOrderSample(tableId).toString())
    }

    /**
     * 用戶端世界中的一張牌。
     *
     * @param id 牌的識別碼。
     * @return 牌的實體。不在用戶端世界時為 null。
     */
    private fun AutotestContext.tileEntity(id: Uuid): MahjongTileEntity? = client.level?.entitiesForRendering()?.firstOrNull { it is MahjongTileEntity && it.uuid.toKotlinUuid() == id } as? MahjongTileEntity

    /**
     * 載入包牌前碰的場景，換成同一場的新開局。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @return 載入成功時為 true。
     */
    private suspend fun AutotestContext.loadScenario(label: String): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil(LOAD_TIMEOUT) { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result within $LOAD_TIMEOUT" }
        return check("The scenario loads ($label)", answered && feedback.succeeded, detail)
    }

    /**
     * 排列是否取自比 [generation] 新的開局的時間軸。
     *
     * @param generation 舊開局的開局世代。
     * @return 取自較新開局時為 true。
     */
    private fun HandOrderSample.isNewerThan(generation: Long): Boolean = (timelineOpeningGeneration ?: Long.MIN_VALUE) > generation

    /**
     * 從本人眼睛對準一張牌的視線。
     *
     * @property tile 對準的牌。
     * @property yaw 視線的水平角度。
     * @property pitch 視線的俯仰角度。
     */
    private data class Aim(val tile: Uuid, val yaw: Float, val pitch: Float)

    /**
     * 一張牌看得見的位置：本幀擺放位置（沒有時為伺服器位置）底面中心往上半個牌厚，不論立著或倒下都在牌內。
     *
     * @param tile 牌。
     * @return 位置。
     */
    private fun visiblePoint(tile: MahjongTileEntity): Vec3 {
        val base = GlobalContext.get().get<ClientHandTileLayoutController>().display(tile)?.position?.let { Vec3(it.x, it.y, it.z) } ?: tile.position()
        return base.add(0.0, MahjongTileDimensions.TILE_DEPTH / 2, 0.0)
    }

    /**
     * 一張立牌看得見的範圍的近似：本幀擺放位置底面中心，寬一張牌寬的正方形底面、一張牌高。只用來挑選視線。
     *
     * @param tile 牌。
     * @return 範圍。
     */
    private fun visibleBounds(tile: MahjongTileEntity): AABB {
        val base = visiblePoint(tile).subtract(0.0, MahjongTileDimensions.TILE_DEPTH / 2, 0.0)
        val half = MahjongTileDimensions.TILE_WIDTH / 2
        return AABB(base.x - half, base.y, base.z - half, base.x + half, base.y + MahjongTileDimensions.TILE_HEIGHT, base.z + half)
    }

    /**
     * 本人眼睛對準一張牌某個位置的視線。
     *
     * @param tile 視線所屬的牌。
     * @param target 對準的位置。預設為牌看得見的位置，見 [visiblePoint]。
     * @return 對準的視線，角度的定義與原版相同。
     */
    private fun AutotestContext.aimAt(tile: MahjongTileEntity, target: Vec3 = visiblePoint(tile)): Aim {
        val eye = checkNotNull(client.player).eyePosition
        val dx = target.x - eye.x
        val dy = target.y - eye.y
        val dz = target.z - eye.z
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - QUARTER_TURN_DEGREES
        val pitch = -Math.toDegrees(atan2(dy, sqrt(dx * dx + dz * dz))).toFloat()
        return Aim(tile = tile.uuid.toKotlinUuid(), yaw = yaw, pitch = pitch)
    }

    /**
     * 沿 [aim] 的方向看，等選取更新後記下選到的實體並截圖，再還原視線。
     *
     * 轉向後等遊戲刻推進，再等新的一幀畫出，讀到的是依新視線與那一幀的擺放位置選取的結果。
     *
     * @param aim 視線。
     * @param screenshotName 視線就位時要截圖的名稱。為 null 時不截圖。
     * @return 選到的實體。沒有選到實體或等不到新的一幀時為 null，後者已記錄失敗。
     */
    private suspend fun AutotestContext.targetedAlong(aim: Aim, screenshotName: String? = null): Uuid? {
        val player = checkNotNull(client.player)
        val yaw = player.yRot
        val pitch = player.xRot
        try {
            player.yRot = aim.yaw
            player.xRot = aim.pitch
            waitTicks(TARGET_SETTLE_TICKS)
            if (!check("The client renders a frame along the new line of sight", waitForRenderedFrame())) return null
            val targeted = (client.hitResult as? EntityHitResult)?.entity?.uuid?.toKotlinUuid()
            screenshotName?.let { screenshot(it) }
            return targeted
        } finally {
            player.yRot = yaw
            player.xRot = pitch
        }
    }

    /**
     * 本人手牌在某一刻的擺放與視線選取。
     *
     * @property positions 每張立牌與摸牌的擺放位置。
     * @property aim 對準一張立牌且選到它的視線。
     */
    private data class HandView(val positions: Map<Uuid, Vec3>, val aim: Aim) {
        /**
         * 另一個時刻的手牌是否是同一組牌，每張牌的擺放位置都相同。
         *
         * @param other 另一個時刻每張牌的擺放位置。
         * @return 相同時為 true。
         */
        fun sameLayoutAs(other: Map<Uuid, Vec3?>): Boolean = positions.keys == other.keys && positions.all { (id, position) -> other[id]?.let { position.distanceTo(it) < POSITION_TOLERANCE } == true }

        companion object {
            /**
             * 本人每張立牌與摸牌本幀的擺放位置。
             *
             * @param context 步驟環境。
             * @param sample 本人手牌的排列。
             * @return 每張牌的擺放位置。沒有擺放位置的牌為 null。
             */
            fun positionsOf(context: AutotestContext, sample: HandOrderSample): Map<Uuid, Vec3?> {
                val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
                val tiles = context.client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>().orEmpty().associateBy { it.uuid.toKotlinUuid() }
                val ids = sample.order.standing.filterNotNull() + listOfNotNull(sample.order.drawnId)
                return ids.associateWith { id -> tiles[id]?.let(controller::display)?.position?.let { Vec3(it.x, it.y, it.z) } }
            }

            /**
             * 記下本人手牌的擺放，對準一張立牌並截圖，記下選到的牌。視線之後還原。
             *
             * - 優先對準視線不穿過其伺服器包圍盒的立牌，見 [visiblePoint]。
             * - 沒有這種立牌時，檢查每張立牌與摸牌的本幀擺放位置與伺服器位置相同，再對準中間那張。
             * - 有這種立牌時，另挑一張到伺服器位置的視線不經過它看得見範圍的立牌，對準它的伺服器位置，確認選不到它。
             *   這個場景中那個位置都有其他牌看得見，選到的是那張牌；位置空著時的退回方式由選取的單元測試涵蓋。
             *
             * @param context 步驟環境。
             * @param label 檢查名稱中標示情況的文字。
             * @param sample 本人手牌的排列。
             * @param screenshotName 視線就位時的截圖名稱。
             * @return 擺放與視線。缺擺放位置或選到的不是對準的牌時為 null，已記錄失敗。
             */
            suspend fun capture(context: AutotestContext, label: String, sample: HandOrderSample, screenshotName: String): HandView? {
                val positions = positionsOf(context, sample)
                if (!context.check("Every hand tile has a display position to capture ($label)", positions.values.none { it == null }, positions.toString())) return null
                val standing = sample.order.standing.filterNotNull().map { checkNotNull(context.tileEntity(it)) }
                val eye = checkNotNull(context.client.player).eyePosition
                val distinct = standing.filter { it.boundingBox.clip(eye, visiblePoint(it)).isEmpty }
                val tile = distinct.getOrNull(distinct.size / 2) ?: run {
                    val tiles = positions.keys.map { checkNotNull(context.tileEntity(it)) }
                    val unchanged = tiles.all { tile -> positions[tile.uuid.toKotlinUuid()]?.let { it.distanceTo(tile.position()) < POSITION_TOLERANCE } == true }
                    if (!context.check("The hand is displayed where the server places it when no tile can tell the two apart ($label)", unchanged, positions.toString())) return null
                    standing[standing.size / 2]
                }
                val aim = context.aimAt(tile)
                val targeted = context.targetedAlong(aim, screenshotName)
                val detail = "aimed ${aim.tile}, selected $targeted, ${distinct.size} of ${standing.size} tiles moved away from the server's position"
                if (!context.check("The crosshair selects the tile it aims at ($label)", targeted == aim.tile, detail)) return null
                if (distinct.isNotEmpty() && !context.checkOldSpotEmpty(label, distinct, eye)) return null
                return HandView(positions.mapValues { checkNotNull(it.value) }, aim)
            }
        }
    }

    /**
     * 對準一張已移走的立牌在伺服器上的位置，確認選不到它。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param moved 本幀擺放位置離開伺服器位置的立牌。
     * @param eye 挑選時的眼睛位置。
     * @return 通過時為 true。失敗時已記錄。
     */
    private suspend fun AutotestContext.checkOldSpotEmpty(label: String, moved: List<MahjongTileEntity>, eye: Vec3): Boolean {
        val tile = moved.firstOrNull { visibleBounds(it).clip(eye, it.boundingBox.center).isEmpty }
            ?: return check("A moved tile's server position can be aimed at apart from where it is seen ($label)", passed = false)
        val aim = aimAt(tile, tile.boundingBox.center)
        val targeted = targetedAlong(aim)
        return check("The crosshair does not select a tile at the server position it moved away from ($label)", targeted != aim.tile, "aimed ${aim.tile}, selected $targeted")
    }

    /** 換成新開局的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/before_pao_pon"

    /** 比對擺放位置時允許的誤差（格）。 */
    private const val POSITION_TOLERANCE = 1.0e-3

    /** 轉視線後等選取更新的 tick 數。 */
    private const val TARGET_SETTLE_TICKS = 2

    /** 原版水平角度與數學角度之間差的四分之一圈（度）。 */
    private const val QUARTER_TURN_DEGREES = 90f

    /** 等場景載入結果的最長時間。比載入指令自己等牌桌空下來的上限更長，失敗時收到的是指令回報的原因。 */
    private val LOAD_TIMEOUT = 3.minutes

    /** 等封包到達與套用的最長時間。 */
    private val ARRIVAL_TIMEOUT = 60.seconds

    /** 等伺服器放行扣住封包的最長時間。 */
    private val RELEASE_TIMEOUT = 10.seconds
}
