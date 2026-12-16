package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.logic.table.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.tile.component.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TilePoseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.InitialDealProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationInstallRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongInitialDealPresentation
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 使用 Minecraft entity 呈現正式的手牌、摸牌位與副露。
 *
 * - 把牌牆管理中的既有 entity 領走並移動，不重新生成。
 * - 手牌、摸牌位與副露由同一個 presenter 處理：手牌讓開副露與積棒的偏移量，要同一次呼叫同時拿到立牌、摸牌、副露與積棒支數
 *   才算得出來，見 [MahjongPlayerAreaPresenter] 的 KDoc。
 *
 * @property spawnGateway 主執行緒實體生成閘道。
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property probes 開發工具觀察贏家手牌理牌的探針。
 * @property dealProbes 開發工具觀察開局發牌的探針。
 */
class EntityMahjongPlayerAreaPresenter(
    private val spawnGateway: EntitySpawnGateway,
    private val server: MinecraftServer,
    private val probes: WinPresentationProbes,
    private val dealProbes: InitialDealProbes,
) : MahjongPlayerAreaPresenter,
    TableWorldEntityClearer {
    private val logger = mahjongCraftLogger(EntityMahjongPlayerAreaPresenter::class)

    /**
     * 依序完成三件事：
     *
     * 1. 理牌重排，不論贏家是否啟用自動整理手牌。
     *    [MahjongWinCelebrationPresentation.organizedStandingTileIds] 裡每一張牌都在同一時刻瞬間到達整理後格位
     *    （[TileAnimationSteps.scheduleInstantReorder]）。自摸胡牌張保留在 [MahjongTileTableLayout.drawnTilePlacement]
     *    的右側間隔位置，其餘牌使用 [MahjongTileTableLayout.handPlacement]。
     *    定位後等待 [MahjongTileMotionTimings.WIN_POST_REORDER_DELAY_TICKS] 再開始倒牌。
     * 2. 只有自摸（[MahjongWinCelebrationPresentation.isTsumo]）才有：自摸牌（[MahjongWinCelebrationPresentation.winningTileId]）
     *    單獨倒下（[TileAnimationSteps.scheduleLaydown]），從立牌轉成平放牌面朝上，位置不變。
     * 3. 其餘立牌（自摸時排除自摸牌，榮和／搶槓時是全部）在共用的絕對時刻一起倒下。
     *    自摸要等自摸牌倒下播完，再等 [MahjongTileMotionTimings.WIN_PRE_HAND_LAYDOWN_DELAY_TICKS]。
     *    榮和／搶槓省略第 2 步，在理牌到位及短暫停頓後等待同一個常數。
     *
     * 其他情況：
     *
     * - 不攤牌（[MahjongWinCelebrationPresentation.revealsHand] 為 false）時三件事都不做。手牌與胡牌張留在原處，
     *   [MahjongWinCelebrationResult.handLaydownEndGameTime] 是演出開始的時間，降臨特效直接接在原處的胡牌張上。
     * - 找不到對應 UUID 的既有 entity 時，該筆跳過並記警告 log，不中斷其餘牌，比照 [presentInitialDeal] 的 best-effort 慣例。
     * - [MahjongWinCelebrationPresentation.winningTileId] 找不到既有 entity 時，沒有特效目標，
     *   [MahjongWinCelebrationResult.handLaydownEndGameTime] 回傳 `null`，呼叫端不應接續排定特效。
     * - 不計算降臨特效本身。呼叫端（`ServerThreadGamePresentationPublisher`）拿到
     *   [MahjongWinCelebrationResult.handLaydownEndGameTime] 後，另外委託 `WinCelebrationEffectScheduler` 處理，理由見該類別 KDoc。
     *
     * - 攤牌時在排入理牌之前，先把會排入動畫的牌（立牌，以及自摸或要倒下的和牌張）連同整段演出的結束時間交給
     *   [recorder]。這個結束時間就是倒牌完成的時間，找不到和牌張而沒有倒牌時仍保留。
     *
     * @param presentation 胡牌種類、贏牌與整理後手牌等慶祝呈現資料。
     * @param recorder 在改動牌的動畫佇列之前，記下要動到的牌與最晚的結束時間。
     * @return 呈現狀態，以及成功取得贏牌 entity 時手牌倒下動畫結束時間。
     */
    override fun presentWinCelebration(
        presentation: MahjongWinCelebrationPresentation,
        recorder: WinCelebrationInstallRecorder,
    ): MahjongWinCelebrationResult {
        val world = resolveWorld(presentation.tableLocation)
            ?: return MahjongWinCelebrationResult(MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND, null)
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return MahjongWinCelebrationResult(MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND, null)
        if (table.facing != presentation.tableFacing) {
            return MahjongWinCelebrationResult(MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND, null)
        }

        var missingTileCount = 0

        fun claimTile(tileId: Uuid): MahjongTileEntity? {
            val tile = ManagedTileEntityIds.find(world, presentation.matchId, tileId)
                ?.takeIf { it.managedTableId == presentation.tableId }
            if (tile == null) {
                missingTileCount++
                logger.debug(
                    "Win celebration on table {} is missing the entity of tile {}",
                    presentation.tableId,
                    tileId,
                )
            }
            return tile
        }

        if (!presentation.revealsHand) {
            val startGameTime = maxOf(world.gameTime, presentation.earliestStartGameTime)
            val winningTile = claimTile(presentation.winningTileId)
            val result = if (winningTile == null) MahjongPlayerAreaPresentationResult.SPAWN_FAILED else MahjongPlayerAreaPresentationResult.PRESENTED
            return MahjongWinCelebrationResult(result, winningTile?.let { startGameTime })
        }

        val standingHandTileIds = if (presentation.isTsumo) {
            presentation.organizedStandingTileIds.filterNot { tileId -> tileId == presentation.winningTileId }
        } else {
            presentation.organizedStandingTileIds
        }
        val handShift = presentation.handShift

        // 整條慶祝動畫鏈都由這個起點推導；接在呼叫端指定的時間軸之後，讓同一條時間軸上的連續胡牌
        // 演出依序播放而不重疊（預設 0 等同 world.time，維持既有行為）。
        val reorderStartGameTime = maxOf(world.gameTime, presentation.earliestStartGameTime)
        val timings = HandRevealSteps.winTimings(presentation.isTsumo)
        // 先記下這位贏家會動到的牌與整段結束時間，之後任何一步丟錯，呼叫端仍知道哪些牌已經排入動畫。
        val animatesWinningTile = presentation.isTsumo || timings.winningTileLaydown != null
        recorder.recordTiles(
            tileIds = if (animatesWinningTile) standingHandTileIds + presentation.winningTileId else standingHandTileIds,
            endGameTime = reorderStartGameTime + timings.end,
        )

        val claimedStandingTiles = linkedMapOf<Uuid, MahjongTileEntity>()
        standingHandTileIds.forEachIndexed { orderIndex, tileId ->
            val tile = claimTile(tileId) ?: return@forEachIndexed
            claimedStandingTiles[tileId] = tile
            val placement = MahjongTileTableLayout.handPlacement(
                controllerX = controllerPos.x,
                controllerY = controllerPos.y,
                controllerZ = controllerPos.z,
                tableFacing = presentation.tableFacing,
                seatLayout = presentation.seatLayout,
                seatIndex = presentation.seatIndex,
                handSize = standingHandTileIds.size,
                tileIndex = standingHandTileIds.size - 1 - orderIndex,
                handShift = handShift,
            )
            tile.assignToTable(presentation.tableId, presentation.matchId, tileId)
            TileAnimationSteps.scheduleInstantReorder(tile, placement, reorderStartGameTime)
        }

        val winningTile = if (presentation.isTsumo) {
            claimTile(presentation.winningTileId)?.also { tile ->
                claimedStandingTiles[presentation.winningTileId] = tile
                val placement = MahjongTileTableLayout.drawnTilePlacement(
                    controllerX = controllerPos.x,
                    controllerY = controllerPos.y,
                    controllerZ = controllerPos.z,
                    tableFacing = presentation.tableFacing,
                    seatLayout = presentation.seatLayout,
                    seatIndex = presentation.seatIndex,
                    standingTileCount = standingHandTileIds.size,
                    handShift = handShift,
                )
                tile.assignToTable(presentation.tableId, presentation.matchId, presentation.winningTileId)
                TileAnimationSteps.scheduleInstantReorder(
                    tile = tile,
                    finalPlacement = placement,
                    startGameTime = reorderStartGameTime,
                )
            }
        } else {
            claimTile(presentation.winningTileId)
        }

        if (probes.isActive) probes.afterReorderInstalled(presentation.tableId, claimedStandingTiles.keys.toList())

        val handLaydownEndGameTime = winningTile?.let {
            timings.winningTileLaydown?.let { winningTileLaydown ->
                TileAnimationSteps.scheduleLaydown(winningTile, reorderStartGameTime + winningTileLaydown, playGroupSound = true)
            }
            val handTiles = if (presentation.isTsumo) {
                (claimedStandingTiles - presentation.winningTileId).values.toList()
            } else {
                claimedStandingTiles.values.toList()
            }
            TileAnimationSteps.scheduleGroupLaydown(handTiles, reorderStartGameTime + timings.handLaydown)
            reorderStartGameTime + timings.end
        }

        table.blockEntity.setChanged()
        val result = if (missingTileCount > 0) {
            logger.warn(
                "Win celebration on table {} was shown without {} tile(s) whose entities are missing",
                presentation.tableId,
                missingTileCount,
            )
            MahjongPlayerAreaPresentationResult.SPAWN_FAILED
        } else {
            MahjongPlayerAreaPresentationResult.PRESENTED
        }
        return MahjongWinCelebrationResult(result, handLaydownEndGameTime)
    }

    /**
     * - 依 [MahjongInitialDealPresentation.dealBatchSizes] 分輪，每一輪依序輪流對每個座位各排定一次「起飛→落下」動畫。
     *   莊家先抓一批，換下一家抓一批，輪完一圈才回到莊家，與 [GameInitializer] 實際發牌的輪轉順序一致，
     *   從 [MahjongInitialDealPresentation.dealerSeatIndex] 開始。
     * - 「輪次×座位」攤平成一個全域循序索引交給 [MahjongTileMotionTimings.dealBatchStartDelayTicks]，
     *   每一次抓取都播完才輪到下一次，理由同 [MahjongPlayerAreaPresenter.presentInitialDeal] KDoc。
     * - 每張牌的起點是 entity 目前的實際座標，也就是牌牆生成時的位置，不重新查詢牌山結構座標。
     *   終點是 [MahjongTileTableLayout.handPlacement] 算出的最終手牌格位。不建立新 entity。
     * - [MahjongInitialDealPresentation.handTileIdsBySeatIndex] 各座位清單的順序是加入手牌的時間軸，不是畫面左右順序，
     *   反過來對應 `tileIndex`。
     * - 全部座位的最後一次抓取都落地後，統一排定一次翻牌動畫。已領走的牌先趁牌背朝上瞬間換到整理後的格位，
     *   再同時原地翻起。觸發時機由 [MahjongTileMotionTimings.dealFlipStartDelayTicks] 依總抓取次數算出。
     * - 沒有實體牌牆時（[MahjongInitialDealPresentation.hasPhysicalWall] 為 false），先移除這張桌子上不屬於這次發牌的管理中牌，
     *   例如上一局留下的牌牆、手牌、牌河與副露；這次發牌的牌已存在就沿用，缺的在手牌位置生成。
     *
     * @param presentation 莊家、各座位發牌批次與最終手牌順序。
     * @return 桌子無效時為 `TABLE_NOT_FOUND`。缺少既有牌時為 `SPAWN_FAILED`。否則為 `PRESENTED`。
     */
    override fun presentInitialDeal(presentation: MahjongInitialDealPresentation): MahjongPlayerAreaPresentationResult {
        val world = resolveWorld(presentation.tableLocation) ?: return MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND
        if (table.facing != presentation.tableFacing) {
            return MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND
        }

        if (!presentation.hasPhysicalWall) {
            val dealTileIds = presentation.handTileIdsBySeatIndex.values.flatten().toSet()
            findManagedTiles(world, presentation.tableId, presentation.matchId, controllerPos)
                .filter { tile -> tile.logicalTileId !in dealTileIds }
                .forEach(MahjongTileEntity::discard)
        }

        var missingTileCount = 0

        fun claimTile(tileId: Uuid): MahjongTileEntity? {
            val tile = ManagedTileEntityIds.find(world, presentation.matchId, tileId)
                ?.takeIf { it.managedTableId == presentation.tableId }
            if (tile == null) {
                missingTileCount++
                logger.debug(
                    "Initial deal on table {} is missing the wall entity of tile {}",
                    presentation.tableId,
                    tileId,
                )
            }
            return tile
        }

        val seatCount = presentation.seatLayout.playerCount
        val dealOrderSeatIndices = List(seatCount) { offset -> (presentation.dealerSeatIndex + offset) % seatCount }
        val handShiftBySeat = presentation.handTileIdsBySeatIndex.mapValues { (seatIndex, _) ->
            presentation.handShiftBySeatIndex[seatIndex] ?: 0.0
        }
        // 發牌保留取牌時間順序；翻起後的共享布局只依牌張身分排列，本人的理牌另外在本機呈現。
        val postFlipOrderIndexBySeat = presentation.postFlipHandTileIdsBySeatIndex.mapValues { (_, tileIds) ->
            PublicHandOrder.arrange(tileIds).withIndex().associate { (index, tileId) -> tileId to index }
        }

        val totalTurnCount = presentation.dealBatchSizes.size * seatCount
        // 所有牌共用同一個算好的絕對翻牌時刻，不靠每張牌各自用減法反推剩餘等待時間湊出同一個目標，
        // 理由見 AnimationStep.WaitUntil KDoc。
        val flipAbsoluteGameTime = world.gameTime + presentation.extraLeadDelayTicks +
            MahjongTileMotionTimings.dealFlipStartDelayTicks(totalTurnCount)
        var batchStart = 0
        val flipSoundSeatIndices = mutableSetOf<Int>()
        presentation.dealBatchSizes.forEachIndexed { batchIndex, batchSize ->
            dealOrderSeatIndices.forEachIndexed { turnOffset, seatIndex ->
                val tileIds = presentation.handTileIdsBySeatIndex.getValue(seatIndex)
                val globalTurnIndex = batchIndex * seatCount + turnOffset
                // 絕對時刻，不是相對等待——這批（同一次抓的所有牌）疊加進去的既有佇列可能還殘留著牌牆
                // 掉落動畫沒播完的 step（見 AnimationStep.WaitUntil KDoc），如果用相對 Wait 表達，殘留
                // 得比較久的牌會被拖慢、晚起飛，導致同一次抓的牌看起來分批起飛而不是一起。
                val liftAbsoluteGameTime = world.gameTime + presentation.extraLeadDelayTicks +
                    MahjongTileMotionTimings.dealBatchStartDelayTicks(globalTurnIndex)
                var dealSoundScheduled = false
                tileIds.drop(batchStart).take(batchSize).forEachIndexed { indexInBatch, tileId ->
                    val orderIndex = batchStart + indexInBatch
                    val placement = MahjongTileTableLayout.handPlacement(
                        controllerX = controllerPos.x,
                        controllerY = controllerPos.y,
                        controllerZ = controllerPos.z,
                        tableFacing = presentation.tableFacing,
                        seatLayout = presentation.seatLayout,
                        seatIndex = seatIndex,
                        handSize = tileIds.size,
                        tileIndex = tileIds.size - 1 - orderIndex,
                        handShift = handShiftBySeat.getValue(seatIndex),
                    )
                    val tile = if (presentation.hasPhysicalWall) {
                        claimTile(tileId)
                    } else {
                        ManagedTileEntityIds.find(world, presentation.matchId, tileId)
                            ?.takeIf { it.managedTableId == presentation.tableId }
                            ?: run {
                                dealProbes.beforeTileSpawn(world, presentation.tableId, presentation.matchId, tileId, placement)
                                spawnTableTile(spawnGateway, world, presentation.tableId, presentation.matchId, tileId, placement)
                            }.also { if (it == null) missingTileCount++ }
                    } ?: return@forEachIndexed
                    val postFlipOrderIndex = postFlipOrderIndexBySeat.getValue(seatIndex).getValue(tileId)
                    val postFlipPlacement = MahjongTileTableLayout.handPlacement(
                        controllerX = controllerPos.x,
                        controllerY = controllerPos.y,
                        controllerZ = controllerPos.z,
                        tableFacing = presentation.tableFacing,
                        seatLayout = presentation.seatLayout,
                        seatIndex = seatIndex,
                        handSize = tileIds.size,
                        tileIndex = tileIds.size - 1 - postFlipOrderIndex,
                        handShift = handShiftBySeat.getValue(seatIndex),
                    )
                    tile.assignToTable(presentation.tableId, presentation.matchId, tileId)
                    TileAnimationSteps.scheduleDealBatch(
                        tile = tile,
                        finalPlacement = placement,
                        postFlipPlacement = postFlipPlacement,
                        liftAbsoluteGameTime = liftAbsoluteGameTime,
                        flipAbsoluteGameTime = flipAbsoluteGameTime,
                        playDealSound = !dealSoundScheduled,
                        playFlipSound = seatIndex !in flipSoundSeatIndices,
                        endPose = poseFor(tileId, presentation.tilePoseStates),
                        fromWall = presentation.hasPhysicalWall,
                    )
                    dealSoundScheduled = true
                    flipSoundSeatIndices += seatIndex
                }
            }
            batchStart += batchSize
        }

        table.blockEntity.setChanged()
        if (missingTileCount > 0) {
            logger.warn(
                "Initial deal on table {} was shown without {} tile(s) whose wall entities are missing",
                presentation.tableId,
                missingTileCount,
            )
            return MahjongPlayerAreaPresentationResult.SPAWN_FAILED
        }
        return MahjongPlayerAreaPresentationResult.PRESENTED
    }

    /**
     * 清除指定 controller 周圍、屬於 [matchId] 這一場的所有正式管理中麻將牌——跟
     * [EntityMahjongTileWallPresenter.clear] 效果相同（都是清這一場的全部管理中麻將牌，不分子
     * 系統），保留成獨立方法只是維持介面對稱，呼叫端仍可能只想觸發這條路徑的清除。角落物件不在這裡清除
     * （見 [TablePropPresenter]）。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 桌子位置。
     * @return 移除的管理中牌 entity 數量。
     */
    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { world ->
        findManagedTiles(world, tableId, matchId, tableLocation.toBlockPos()).onEach(MahjongTileEntity::discard).size
    } ?: 0

    /**
     * 清除指定 controller 周圍且 table UUID 相符的所有正式管理中麻將牌，不分場次。
     *
     * @param tableId 桌子 UUID。
     * @param tableLocation 桌子位置。
     * @return 移除的管理中牌 entity 數量。
     */
    override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findManagedTiles(world, tableId, matchId = null, controllerPos = controllerPos)

    /**
     * 以明確的世界與桌位清除這張桌子由這個 presenter 管理的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val tiles = findManagedTiles(world, tableId, matchId = null, controllerPos = controllerPos)
        tiles.forEach(MahjongTileEntity::discard)
        return tiles.size
    }

    /**
     * 由版本無關 dimension ID 取得這個世界的伺服器上的世界。
     *
     * @param location 桌子位置。
     * @return 對應的已載入伺服器世界。無法解析時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }

    /**
     * 只查詢桌子結構附近並以同步 UUID 精確篩選，避免掃描整個 dimension。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param controllerPos controller 方塊位置。
     * @return 由該桌（與該場次）管理的牌 entity。
     */
    private fun findManagedTiles(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid?,
        controllerPos: BlockPos,
    ): List<MahjongTileEntity> = world.getEntitiesOfClass(
        MahjongTileEntity::class.java,
        AABB(controllerPos).inflate(TILE_SEARCH_HORIZONTAL, TILE_SEARCH_VERTICAL, TILE_SEARCH_HORIZONTAL),
    ) { tile -> tile.managedTableId == tableId }
        .let { tiles -> ManagedEntityOwnership.scopeToMatch(world, tiles, tableId, matchId, MahjongTileEntity::managedMatchId) }

    /**
     * 將版本無關 table location 轉回 Minecraft 方塊座標。
     *
     * @return 對應的 Minecraft 方塊座標。
     */
    private fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)

    /** 正式手牌／副露建立與查詢使用的固定參數。 */
    private companion object {

        /** controller 周圍查詢正式手牌／副露的水平半徑。 */
        const val TILE_SEARCH_HORIZONTAL: Double = 2.0

        /** controller 周圍查詢正式手牌／副露的垂直半徑。 */
        const val TILE_SEARCH_VERTICAL: Double = 2.0
    }

    /** 依逐張共同姿態轉成原生姿態。未指定的牌保持直立。 */
    private fun poseFor(tileId: Uuid, states: List<TilePoseState>): MahjongTilePose = when (
        states.firstOrNull { it.tileId == tileId }?.pose ?: TilePose.UPRIGHT
    ) {
        TilePose.UPRIGHT -> MahjongTilePose.STANDING
        TilePose.FACE_UP -> MahjongTilePose.FACE_UP
        TilePose.FACE_DOWN -> MahjongTilePose.FACE_DOWN
    }
}
