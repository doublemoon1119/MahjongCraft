package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.animation

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toMahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MeldActionPopupTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TileActionPopupKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewDefaults
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.serverWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayoutFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.PlannedTileMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug` 底下的自由 entity 動畫預覽子指令：`dice`、`deal`、`draw`、`discard` 與
 * `meld`。
 *
 * 每個子指令在呼叫者所在位置建立獨立的臨時 [MahjongTileEntity]／[MahjongDiceEntity]（不屬於任何桌子或對局），
 * 以 [TileAnimationSteps] 播放對應的動畫，並由 [DebugPreviewEntityLifecycle] 排程清除。預覽不要求加入房間或對局。
 *
 * 牌面由每個子指令下方可選的 `tile` 引數指定，解析與預設值見 [DebugTilePreviewSupport]。
 *
 * @property tilePreviewSupport 解析牌面、生成臨時牌 entity 並提供 `tile` 引數節點。
 * @property layoutFactory 依呼叫者座標建立虛擬桌布局。
 * @property entityLifecycle 排定臨時 entity 的到期清除。
 * @property activeDiceRolls 登記預覽的投擲，點數面板只在投擲有效時顯示。
 * @property activeTablePresentations 登記預覽使用的虛擬桌，點數面板才不會因為找不到桌子而移除。
 */
class DebugAnimationCommand(
    private val tilePreviewSupport: DebugTilePreviewSupport,
    private val layoutFactory: DebugVirtualTableLayoutFactory,
    private val entityLifecycle: DebugPreviewEntityLifecycle,
    private val activeDiceRolls: ActiveDiceRolls,
    private val activeTablePresentations: ActiveTablePresentations,
) {
    /**
     * `dice [2|3]`：臨時生成完整桌面骰子與聚合結果面板，結束後自行清除。
     *
     * - 點數面板屬於一次投擲：生成前登記這次預覽的投擲並設為已確認，到期清除時改為無效。每次投擲只讓自己的登記無效。
     * - 虛擬桌在預覽期間登記為預覽中的展示桌，到期清除時結束。
     * - 設定或生成在排定清除之前失敗時，先移除這兩項登記再拋出例外。
     * - 骰子在加入世界之前開始投擲，有開始前等待的骰子加入世界時已是隱藏。
     *
     * @param source 執行指令的玩家來源。
     * @param diceCount 要預覽的骰子數量。
     * @param startOffsetTicks 相對於本次預覽開始時間的延後 tick 數。
     * @param throwSide 這一輪擲骰使用的桌邊。
     * @param rollSequence 這一輪擲骰的呈現序號。
     * @return Brigadier 指令結果碼。
     */
    private fun previewDice(
        source: CommandSourceStack,
        diceCount: Int,
        startOffsetTicks: Int = 0,
        throwSide: MahjongTableSide = MahjongTableSide.SOUTH,
        rollSequence: Long = 0,
    ): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val tableId = Uuid.random()
        val placements = MahjongDiceTableLayout.placements(
            controllerX = layout.controllerX,
            controllerY = layout.controllerY,
            controllerZ = layout.controllerZ,
            tableId = tableId,
            tableFacing = layout.tableFacing,
            throwSide = throwSide,
            rollSequence = rollSequence,
            diceCount = diceCount,
        )
        val points = List(diceCount) { index -> MahjongDicePoint.entries[(index + DEBUG_DICE_POINT_OFFSET) % MahjongDicePoint.entries.size] }
        val revealGameTime = world.gameTime + startOffsetTicks + MahjongDiceTableLayout.maxStartDelayTicks(diceCount) + DiceRollAnimationSpec.DEFAULT_DURATION_TICKS
        val endGameTime = revealGameTime + DiceRollAnimationSpec.EXTRA_VIEWING_TICKS
        activeTablePresentations.previewKey(tableId)
        try {
            activeDiceRolls.registerPreview { rollKey ->
                val dice = placements.zip(points).map { (placement, point) ->
                    MahjongDiceEntity(type = ModEntities.mahjongDice, world = world).apply {
                        placeAt(
                            x = placement.finalPosition.x,
                            y = placement.finalPosition.y,
                            z = placement.finalPosition.z,
                            yRot = 0.0f,
                            xRot = 0.0f,
                        )
                        startRoll(
                            finalPoint = point,
                            seed = DebugRandomness.random().nextLong(),
                            startDelayTicks = placement.startDelayTicks + startOffsetTicks,
                            startOffset = placement.startOffset,
                            sharedViewingEndGameTime = endGameTime,
                        )
                    }.also(world::addFreshEntity)
                }
                val stage = DiceRollPresentationEntity(type = ModEntities.diceRollPresentation, world = world).apply {
                    placeAt(
                        x = layout.controllerX + DEBUG_BLOCK_CENTER,
                        y = layout.controllerY + DEBUG_TABLETOP_HEIGHT + DiceRollPresentationEntity.HEIGHT_ABOVE_TABLETOP,
                        z = layout.controllerZ + DEBUG_BLOCK_CENTER,
                        yRot = 0.0f,
                        xRot = 0.0f,
                    )
                    configure(
                        tableId = tableId,
                        rollKey = rollKey,
                        points = points.map(MahjongDicePoint::value),
                        revealGameTime = revealGameTime,
                        endGameTime = endGameTime,
                    )
                    confirmDisplay()
                }
                world.addFreshEntity(stage)
                entityLifecycle.schedule(world, endGameTime, dice + stage) {
                    activeDiceRolls.invalidate(rollKey)
                    activeTablePresentations.endPreview(tableId)
                }
            }
        } catch (failure: Exception) {
            activeTablePresentations.endPreview(tableId)
            throw failure
        }
        return COMMAND_SUCCESS
    }

    /** `dice multi`：依共用時間線連續預覽兩輪不同骰數與擲骰方向。 */
    private fun previewMultiRoundDice(source: CommandSourceStack): Int {
        val first = previewDice(source, diceCount = 2, throwSide = MahjongTableSide.SOUTH, rollSequence = 0)
        if (first != COMMAND_SUCCESS) return first
        val offset = MahjongDiceRollTimeline.totalTicks(listOf(2))
        return previewDice(
            source = source,
            diceCount = 3,
            startOffsetTicks = offset,
            throwSide = MahjongTableSide.NORTH,
            rollSequence = 1,
        )
    }

    /**
     * `deal`：以單一座位、單一批次預覽日麻的初始發牌：在牌牆位置建立蓋牌，播放發牌動畫（起飛、落下、翻牌）到手牌列。
     *
     * @param source 執行指令的玩家來源。
     * @param tileArg 可選的牌面資產引數。省略時使用支援元件的預設值。
     * @return Brigadier 指令結果碼。
     */
    private fun previewDeal(source: CommandSourceStack, tileArg: String?): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val assetKey = tilePreviewSupport.resolveAssetKey(tileArg)
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val handSize = DebugPreviewDefaults.RULE_CONFIG.initialHandSize

        val finalPlacements = (0 until handSize).map { slot ->
            layout.handPlacement(handSize = handSize, tileIndex = slot)
        }
        val sourcePlacements = (0 until handSize).map { slot ->
            layout.wallPlacement(tileIndex = slot)
        }
        val tiles = sourcePlacements.map { placement -> tilePreviewSupport.spawnFreeTile(world, placement, MahjongTilePose.FACE_DOWN, assetKey) }

        val liftAbsoluteGameTime = world.gameTime
        val flipAbsoluteGameTime = liftAbsoluteGameTime +
            MahjongTileMotionTimings.DEAL_LIFT_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_SNAP_GAP_TICKS +
            MahjongTileMotionTimings.DEAL_DROP_DURATION_TICKS +
            MahjongTileMotionTimings.DEAL_FLIP_GAP_TICKS
        tiles.forEachIndexed { index, tile ->
            TileAnimationSteps.scheduleDealBatch(
                tile = tile,
                finalPlacement = finalPlacements[index],
                postFlipPlacement = finalPlacements[index],
                liftAbsoluteGameTime = liftAbsoluteGameTime,
                flipAbsoluteGameTime = flipAbsoluteGameTime,
                playDealSound = index == 0,
                playFlipSound = index == 0,
            )
        }
        val endGameTime = flipAbsoluteGameTime + MahjongTileMotionTimings.DEAL_FLIP_DURATION_TICKS + PREVIEW_VIEWING_BUFFER_TICKS
        entityLifecycle.schedule(world, endGameTime, tiles)
        return COMMAND_SUCCESS
    }

    /**
     * `draw`：臨時生成一張牌在模擬牌牆位置（蓋牌），重播摸牌動畫（起飛→隱形傳送→翻面→落下）飛到
     * 摸牌位。
     *
     * @param source 執行指令的玩家來源。
     * @param tileArg 可選的牌面資產引數。省略時使用支援元件的預設值。
     * @return Brigadier 指令結果碼。
     */
    private fun previewDraw(source: CommandSourceStack, tileArg: String?): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val assetKey = tilePreviewSupport.resolveAssetKey(tileArg)
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )

        val sourcePlacement = layout.wallPlacement(tileIndex = 0)
        val finalPlacement = layout.drawnTilePlacement(standingTileCount = DebugPreviewDefaults.RULE_CONFIG.initialHandSize)
        val tile = tilePreviewSupport.spawnFreeTile(world, sourcePlacement, MahjongTilePose.FACE_DOWN, assetKey)
        TileAnimationSteps.schedulePlannedMotion(tile, previewMotion(tile, TileMotionKind.DRAW, TileRegion.WALL, TileRegion.DRAWN, sourcePlacement, finalPlacement, TilePose.FACE_DOWN, TilePose.UPRIGHT), world.gameTime)
        val endGameTime = world.gameTime +
            MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS +
            MahjongTileMotionTimings.DRAW_SNAP_GAP_TICKS +
            MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS +
            PREVIEW_VIEWING_BUFFER_TICKS
        entityLifecycle.schedule(world, endGameTime, listOf(tile))
        return COMMAND_SUCCESS
    }

    /**
     * `discard`：臨時生成一張手牌位置的立牌，重播捨牌動畫（連續可見拋物線飛行）飛到模擬牌河位置。
     *
     * @param source 執行指令的玩家來源。
     * @param tileArg 可選的牌面資產引數。省略時使用支援元件的預設值。
     * @return Brigadier 指令結果碼。
     */
    private fun previewDiscard(source: CommandSourceStack, tileArg: String?): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val assetKey = tilePreviewSupport.resolveAssetKey(tileArg)
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )

        val sourcePlacement = layout.handPlacement(handSize = DebugPreviewDefaults.RULE_CONFIG.initialHandSize, tileIndex = 0)
        val finalPlacement = layout.discardPlacement(discardIndex = 0)
        val tile = tilePreviewSupport.spawnFreeTile(world, sourcePlacement, MahjongTilePose.STANDING, assetKey)
        TileAnimationSteps.schedulePlannedMotion(tile, previewMotion(tile, TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.DISCARD, sourcePlacement, finalPlacement, TilePose.UPRIGHT, TilePose.FACE_UP), world.gameTime)
        val landingTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS
        tile.showActionPopup(TileActionPopupKind.DISCARD, landingTime, landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS)
        val endGameTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS + PREVIEW_VIEWING_BUFFER_TICKS
        entityLifecycle.schedule(world, endGameTime, listOf(tile))
        return COMMAND_SUCCESS
    }

    /**
     * `meld <chi|pon|kan>`：臨時生成幾張手牌位置的立牌（吃/碰 3 張，槓 4 張），重播鳴牌動畫（連續可見
     * 拋物線飛行）飛到模擬副露區位置，姿態轉為面朝上。
     *
     * @param source 執行指令的玩家來源。
     * @param type 要預覽的副露種類。
     * @param tileArg 可選的牌面資產引數。省略時使用支援元件的預設值。
     * @return Brigadier 指令結果碼。
     */
    private fun previewMeld(source: CommandSourceStack, type: MeldType, tileArg: String?): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val assetKey = tilePreviewSupport.resolveAssetKey(tileArg)
        val tileCount = if (type == MeldType.OpenKan) MELD_KAN_TILE_COUNT else DebugPreviewDefaults.MELD_TILE_COUNT
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val sourceDirection = if (type == MeldType.Chi) RelativeDirection.Left else RelativeDirection.Across
        val sidewaysSlot = MahjongTileTableLayout.sidewaysSlotIndex(sourceDirection, tileCount)

        val sourcePlacements = (0 until tileCount).map { slot ->
            layout.handPlacement(handSize = DebugPreviewDefaults.RULE_CONFIG.initialHandSize, tileIndex = slot)
        }
        val finalPlacements = layout.meldPlacements(type = type, tileCount = tileCount)
        val tiles = sourcePlacements.map { placement -> tilePreviewSupport.spawnFreeTile(world, placement, MahjongTilePose.STANDING, assetKey) }
        tiles.forEachIndexed { index, tile ->
            TileAnimationSteps.schedulePlannedMotion(
                tile = tile,
                motion = previewMotion(tile, TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.MELD, sourcePlacements[index], finalPlacements[index], TilePose.UPRIGHT, TilePose.FACE_UP),
                startGameTime = world.gameTime,
                playLandingSound = index == 0,
            )
        }
        val popupTiles = tiles.mapIndexed { slot, tile ->
            MeldActionPopupTile(tileId = tile.uuid.toKotlinUuid(), claimed = type == MeldType.Chi && slot == sidewaysSlot)
        }
        val landingTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS
        tiles.first().showMeldActionPopup(
            tiles = popupTiles,
            startGameTime = landingTime,
            endGameTime = landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS,
        )
        val endGameTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS + PREVIEW_VIEWING_BUFFER_TICKS
        entityLifecycle.schedule(world, endGameTime, tiles)
        return COMMAND_SUCCESS
    }

    /**
     * 預覽用的單張牌動作，使用與正式對局相同的動作種類與時長。
     *
     * @param tile 要播放的牌。
     * @param kind 動作種類。
     * @param fromRegion 起點所在的區域種類。
     * @param toRegion 終點所在的區域種類。
     * @param from 起點位置。
     * @param to 終點位置。
     * @param fromPose 起點姿態。
     * @param toPose 終點姿態。
     * @return 規劃好的動作。
     */
    private fun previewMotion(
        tile: MahjongTileEntity,
        kind: TileMotionKind,
        fromRegion: TileRegion,
        toRegion: TileRegion,
        from: MahjongTileWallPlacement,
        to: MahjongTileWallPlacement,
        fromPose: TilePose,
        toPose: TilePose,
    ): PlannedTileMotion = PlannedTileMotion(
        tileId = tile.uuid.toKotlinUuid(),
        kind = kind,
        fromRow = TileRowKey(fromRegion, PREVIEW_OWNER_ID.takeUnless { fromRegion == TileRegion.WALL }, null),
        toRow = TileRowKey(toRegion, PREVIEW_OWNER_ID, null),
        from = from,
        to = to,
        fromPose = fromPose,
        toPose = toPose,
    )

    /**
     * `meld added_kan`：預覽加槓的四張牌與疊放位置，並在其中一張牌上顯示一次鳴牌提示（[MahjongTileEntity.showMeldActionPopup]）。
     *
     * @param source 執行指令的玩家來源。
     * @param tileArg 可選的牌面資產引數。省略時使用支援元件的預設值。
     * @return Brigadier 指令結果碼。
     */
    private fun previewAddedKanMeld(source: CommandSourceStack, tileArg: String?): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val assetKey = tilePreviewSupport.resolveAssetKey(tileArg)
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val sourceDirection = RelativeDirection.Across

        val sourcePlacements = (0 until MELD_KAN_TILE_COUNT).map { slot ->
            layout.handPlacement(handSize = DebugPreviewDefaults.RULE_CONFIG.initialHandSize, tileIndex = slot)
        }
        val finalPlacements = layout.addedKanMeldPlacements(tileCount = DebugPreviewDefaults.MELD_TILE_COUNT)

        val tiles = sourcePlacements.map { placement -> tilePreviewSupport.spawnFreeTile(world, placement, MahjongTilePose.STANDING, assetKey) }
        tiles.forEachIndexed { index, tile ->
            TileAnimationSteps.schedulePlannedMotion(
                tile = tile,
                motion = previewMotion(tile, TileMotionKind.FLIGHT, TileRegion.HAND, TileRegion.MELD, sourcePlacements[index], finalPlacements[index], TilePose.UPRIGHT, TilePose.FACE_UP),
                startGameTime = world.gameTime,
                playLandingSound = index == 0,
            )
        }
        // 加槓的四張牌面相同，比照決策卡片不標鳴取牌。
        val popupTiles = tiles.map { tile -> MeldActionPopupTile(tileId = tile.uuid.toKotlinUuid(), claimed = false) }
        val landingTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS
        tiles.first().showMeldActionPopup(
            tiles = popupTiles,
            startGameTime = landingTime,
            endGameTime = landingTime + TileAnimationSteps.ACTION_POPUP_DURATION_TICKS,
        )
        val endGameTime = world.gameTime + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS + PREVIEW_VIEWING_BUFFER_TICKS
        entityLifecycle.schedule(world, endGameTime, tiles)
        return COMMAND_SUCCESS
    }

    /** 程序常駐的指令子樹、節點名稱與預覽常數。 */
    companion object {
        /**
         * 建立 `dice` 子指令。省略參數時使用 [DEFAULT_DEBUG_DICE_COUNT]。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return `dice` 指令節點。
         */
        internal fun buildDiceCommand(commands: WorldCommands<DebugAnimationCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal(DICE_SUBCOMMAND)
            .executes { ctx -> commands.execute(ctx.source) { it.previewDice(ctx.source, DEFAULT_DEBUG_DICE_COUNT) } }
            .then(literal(TWO_DICE_ARGUMENT).executes { ctx -> commands.execute(ctx.source) { it.previewDice(ctx.source, 2) } })
            .then(literal(THREE_DICE_ARGUMENT).executes { ctx -> commands.execute(ctx.source) { it.previewDice(ctx.source, 3) } })
            .then(literal(MULTI_ROUND_ARGUMENT).executes { ctx -> commands.execute(ctx.source) { it.previewMultiRoundDice(ctx.source) } })

        /**
         * 建立 `deal [tile]` 子指令。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @param tilePreview 提供牌面補全的共用支援。
         * @return `deal` 指令節點。
         */
        internal fun buildDealCommand(commands: WorldCommands<DebugAnimationCommand>, tilePreview: DebugTilePreviewSupport): LiteralArgumentBuilder<CommandSourceStack> = tilePreview.withOptionalTileArgument(literal(DEAL_SUBCOMMAND)) { source, tile -> commands.execute(source) { it.previewDeal(source, tile) } }

        /**
         * 建立 `draw [tile]` 子指令。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @param tilePreview 提供牌面補全的共用支援。
         * @return `draw` 指令節點。
         */
        internal fun buildDrawCommand(commands: WorldCommands<DebugAnimationCommand>, tilePreview: DebugTilePreviewSupport): LiteralArgumentBuilder<CommandSourceStack> = tilePreview.withOptionalTileArgument(literal(DRAW_SUBCOMMAND)) { source, tile -> commands.execute(source) { it.previewDraw(source, tile) } }

        /**
         * 建立 `discard [tile]` 子指令。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @param tilePreview 提供牌面補全的共用支援。
         * @return `discard` 指令節點。
         */
        internal fun buildDiscardCommand(commands: WorldCommands<DebugAnimationCommand>, tilePreview: DebugTilePreviewSupport): LiteralArgumentBuilder<CommandSourceStack> = tilePreview.withOptionalTileArgument(literal(DISCARD_SUBCOMMAND)) { source, tile -> commands.execute(source) { it.previewDiscard(source, tile) } }

        /**
         * 建立 `meld <chi|pon|kan|added_kan> [tile]` 子指令。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @param tilePreview 提供牌面補全的共用支援。
         * @return `meld` 指令節點。
         */
        internal fun buildMeldCommand(commands: WorldCommands<DebugAnimationCommand>, tilePreview: DebugTilePreviewSupport): LiteralArgumentBuilder<CommandSourceStack> = literal(MELD_SUBCOMMAND)
            .then(
                tilePreview.withOptionalTileArgument(literal(CHI_ARGUMENT)) { source, tile ->
                    commands.execute(source) { it.previewMeld(source, MeldType.Chi, tile) }
                },
            )
            .then(
                tilePreview.withOptionalTileArgument(literal(PON_ARGUMENT)) { source, tile ->
                    commands.execute(source) { it.previewMeld(source, MeldType.Pon, tile) }
                },
            )
            .then(
                tilePreview.withOptionalTileArgument(literal(KAN_ARGUMENT)) { source, tile ->
                    commands.execute(source) { it.previewMeld(source, MeldType.OpenKan, tile) }
                },
            )
            .then(
                tilePreview.withOptionalTileArgument(literal(ADDED_KAN_ARGUMENT)) { source, tile ->
                    commands.execute(source) { it.previewAddedKanMeld(source, tile) }
                },
            )

        /** 預覽動作中代表座位玩家的固定識別碼。 */
        val PREVIEW_OWNER_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** `dice` 子指令 literal。 */
        const val DICE_SUBCOMMAND: String = "dice"

        /** `dice` 的兩顆骰子 literal。 */
        const val TWO_DICE_ARGUMENT: String = "2"

        /** `dice` 的三顆骰子 literal。 */
        const val THREE_DICE_ARGUMENT: String = "3"

        /** `dice` 的多輪預覽 literal。 */
        const val MULTI_ROUND_ARGUMENT: String = "multi"

        /** `deal` 子指令 literal。 */
        const val DEAL_SUBCOMMAND: String = "deal"

        /** `draw` 子指令 literal。 */
        const val DRAW_SUBCOMMAND: String = "draw"

        /** `discard` 子指令 literal。 */
        const val DISCARD_SUBCOMMAND: String = "discard"

        /** `meld` 子指令 literal。 */
        const val MELD_SUBCOMMAND: String = "meld"

        /** `meld chi` literal。 */
        const val CHI_ARGUMENT: String = "chi"

        /** `meld pon` literal。 */
        const val PON_ARGUMENT: String = "pon"

        /** `meld kan` literal。 */
        const val KAN_ARGUMENT: String = "kan"

        /** `meld added_kan` literal。 */
        const val ADDED_KAN_ARGUMENT: String = "added_kan"

        /** 未指定參數時使用的擲骰數量。 */
        const val DEFAULT_DEBUG_DICE_COUNT: Int = 2

        /** 固定結果點數從三點開始排列所需的 enum offset。 */
        const val DEBUG_DICE_POINT_OFFSET: Int = 2

        /** 虛擬桌 controller 的水平中心偏移。 */
        const val DEBUG_BLOCK_CENTER: Double = 0.5

        /** 虛擬桌桌面相對 controller 的高度。 */
        const val DEBUG_TABLETOP_HEIGHT: Double = 1.0

        /** 動畫播完到實際清除臨時 entity 之間的觀看緩衝，理由同正式對局的觀看緩衝設計。 */
        const val PREVIEW_VIEWING_BUFFER_TICKS: Int = 20

        /** `meld kan` 需要的牌數。 */
        const val MELD_KAN_TILE_COUNT: Int = 4

        /** Brigadier 成功回傳值。 */
        const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}
