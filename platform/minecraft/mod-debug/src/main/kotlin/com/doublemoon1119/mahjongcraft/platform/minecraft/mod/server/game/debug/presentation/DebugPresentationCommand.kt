package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MeldPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundAccounting
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInExhaustiveDrawSettlementStatusIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RoundEndScoreTotal
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toMahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationCinematicTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.debugOptionsArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewDefaults
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.ExhaustiveDrawSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.MatchSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationShowcaseScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.showcaseWingCards
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.IdentifierArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.serverWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayoutFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.STANDARD_TILE_ASSET_KEYS
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.winningHandFaceDownIndices
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongSeatAreaContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTableAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPaymentReasonIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.flower.calculateTaiwanEightFlowers
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.flower.calculateTaiwanSevenFlowers
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.ArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import java.util.concurrent.CompletableFuture
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug` 底下的對局演出預覽子指令：`win`、`showcase`、
 * `exhaustive_draw_settlement`、`win_settlement`、`match_settlement`、`continuing_win` 與
 * `win_showcase_override`。
 *
 * - 預覽都走正式的 presenter 與 scheduler，只是改用臨時生成、不屬於任何桌子或對局的 entity 與取樣資料。
 *   呼叫者因此不需要坐在桌邊或身處進行中的對局。
 * - `continuing_win` 與 `win_showcase_override` 例外。它們改寫本桌下一次胡牌的判定與演出覆寫狀態，因此要求呼叫者已入座。
 *
 * 臨時 entity 的清除時機依預覽而不同：
 *
 * - `win` 把清除掛在 [WinCelebrationEffectScheduler] 的 `onComplete`，讓臨時牌與特效 entity 同時消失並共用它的取消路徑。
 * - `showcase` 在 stage 同步保存完牌面與起始位置後立即 discard。
 * - 結算預覽走 [DebugPreviewEntityLifecycle] 的到期佇列。
 *
 * @property debugWinRoundContinuationState 保存本桌胡牌後本局繼續的判定覆寫模式，不是莊家連莊設定。
 * @property debugWinShowcaseOverride 保存本桌下一次胡牌演出的 cue 覆寫。
 * @property effectScheduler 排定 `win` 胡牌慶祝演出的降臨特效。
 * @property activeTablePresentations 預覽舞台以合成的桌子識別碼取得表演識別碼。
 * @property showcaseScheduler 排定 `showcase` 的鞘翅煙火演出。
 * @property showcaseRegistry 解析與列舉可用的 showcase cue。
 * @property exhaustiveDrawSettlementScheduler 排定流局結算演出。
 * @property winSettlementScheduler 排定胡牌結算演出。
 * @property matchSettlementScheduler 排定終局排名演出。
 * @property playerTableScope 解析呼叫者目前入座的桌子。
 * @property tilePreviewSupport 解析牌面、生成臨時牌 entity 並提供 `tile` 引數節點。
 * @property layoutFactory 依呼叫者座標建立虛擬桌布局。
 * @property entityLifecycle 排定結算預覽臨時 entity 的到期清除。
 */
class DebugPresentationCommand(
    private val debugWinRoundContinuationState: DebugWinRoundContinuationState,
    private val debugWinShowcaseOverride: DebugWinShowcaseOverride,
    private val effectScheduler: WinCelebrationEffectScheduler,
    private val activeTablePresentations: ActiveTablePresentations,
    private val showcaseScheduler: WinCelebrationShowcaseScheduler,
    private val showcaseRegistry: WinCelebrationShowcaseRegistry,
    private val exhaustiveDrawSettlementScheduler: ExhaustiveDrawSettlementPresentationScheduler,
    private val winSettlementScheduler: WinSettlementPresentationScheduler,
    private val matchSettlementScheduler: MatchSettlementPresentationScheduler,
    private val playerTableScope: DebugPlayerTableScope,
    private val tilePreviewSupport: DebugTilePreviewSupport,
    private val layoutFactory: DebugVirtualTableLayoutFactory,
    private val entityLifecycle: DebugPreviewEntityLifecycle,
) {
    /** 預覽排列牌面時輪流使用的牌面，見 [DebugTilePreviewSupport.previewAssetKeys]。 */
    private val previewAssets: List<String> get() = tilePreviewSupport.previewAssetKeys

    /**
     * 設定發起者已入座桌子的胡牌後流程覆寫模式。不生成預覽實體，也不影響其他桌。
     *
     * @param source 指令發起來源。
     * @param mode 本桌要採用的中途胡牌模式。
     * @return 指令執行狀態碼。
     */
    private fun setContinuingWinMode(source: CommandSourceStack, mode: DebugWinRoundContinuationMode): Int = playerTableScope.runOnMain(source) { tableId ->
        debugWinRoundContinuationState.setMode(tableId, mode)
        "Continuing-win debug mode for table $tableId set to ${mode.name}"
    }

    /**
     * 回報本桌中途胡牌模式與其他仍有設定的桌子。
     *
     * @param source 指令發起來源。
     * @return 指令執行狀態碼。
     */
    private fun reportContinuingWinMode(source: CommandSourceStack): Int = playerTableScope.runOnMain(source) { tableId ->
        buildString {
            append("Continuing-win debug mode for table $tableId is ${debugWinRoundContinuationState.modeFor(tableId).name}")
            val others = debugWinRoundContinuationState.activeTableIds() - tableId
            if (others.isNotEmpty()) append("; also active on: ${others.joinToString()}")
            val armed = debugWinShowcaseOverride.armedTableIds()
            if (armed.isNotEmpty()) append("; showcase override armed on: ${armed.joinToString()}")
        }
    }

    /**
     * 替執行者目前所在那一桌指定下一次胡牌的役滿 showcase 展示理由，只生效一次，見 [DebugWinShowcaseOverride]——只覆寫
     * 呈現用的 cue，動不到權威役種、番數、分數或結算結果。
     *
     * @param source 指令發起來源。
     * @param cueKey 展示理由識別碼。null 時使用預設演出。
     * @return 指令執行狀態碼。
     */
    private fun armWinShowcaseOverride(source: CommandSourceStack, cueKey: String?): Int = playerTableScope.runOnMain(source) { tableId ->
        val resolvedCue = cueKey ?: DEFAULT_SHOWCASE_CUE
        if (debugWinShowcaseOverride.arm(tableId, resolvedCue)) {
            "Next win on table $tableId will play showcase cue $resolvedCue (presentation only, one-shot)"
        } else {
            "Showcase override is available in development environments only"
        }
    }

    /**
     * 清除本桌尚未消耗的演出覆寫。
     *
     * @param source 指令發起來源。
     * @return 指令執行狀態碼。
     */
    private fun clearWinShowcaseOverride(source: CommandSourceStack): Int = playerTableScope.runOnMain(source) { tableId ->
        debugWinShowcaseOverride.clear(tableId)
        "Showcase override for table $tableId cleared"
    }

    /**
     * 在玩家面前生成完整鞘翅煙火演出。
     *
     * @param source 指令發起來源。
     * @param isTsumo 是否採用自摸的胡牌張位置。
     * @param cues 依贏家順序排列的展示理由識別碼。
     * @param initialElapsedTicks 演出起點已經過的 tick 數，用於跳轉階段。
     * @return 成功排定時為成功狀態碼，識別碼、玩家或排程不可用時為失敗狀態碼。
     */
    private fun previewShowcase(source: CommandSourceStack, isTsumo: Boolean, cues: List<String>, initialElapsedTicks: Int = 0): Int {
        if (cues.any { showcaseRegistry.find(it) == null }) return COMMAND_FAILURE
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ)
        val tableId = Uuid.random()
        // 展示理由清單代表贏家，不是完整對局名單；此預覽使用標準四人桌。
        val wingTiles = cues.mapIndexed { seat, cue ->
            val tiles = List(DebugPreviewDefaults.RULE_CONFIG.initialHandSize) { index ->
                val asset = previewAssets[(index + seat * 5) % previewAssets.size]
                val tile = tilePreviewSupport.spawnFreeTile(world, layout.handPlacement(seat, DebugPreviewDefaults.RULE_CONFIG.initialHandSize, index), MahjongTilePose.STANDING, asset)
                tile to asset
            }
            Triple(seat, cue, tiles)
        }
        val winningAsset = STANDARD_TILE_ASSET_KEYS.first()
        val winningPlacement = if (isTsumo) layout.drawnTilePlacement(DebugPreviewDefaults.RULE_CONFIG.initialHandSize) else layout.discardPlacement(0)
        val winningTile = tilePreviewSupport.spawnFreeTile(world, winningPlacement, MahjongTilePose.FACE_UP, winningAsset)
        val end = showcaseScheduler.schedule(
            world = world,
            tableId = tableId,
            tiles = TileEntityLookup.byEntityId(world),
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(tableId),
            controllerPos = controllerPos,
            stagePlacement = layout.showcaseStagePlacement(),
            startGameTime = world.gameTime - initialElapsedTicks,
            winningTileId = winningTile.uuid.toKotlinUuid(),
            winningTileAssetKey = winningAsset,
            wings = wingTiles.map { (seat, cue, tiles) ->
                WinCelebrationShowcaseScheduler.Wing(
                    seatIndex = seat,
                    cueIds = listOf(cue),
                    cards = tiles.map { (tile, asset) -> WinCelebrationShowcaseScheduler.Card(tileId = tile.uuid.toKotlinUuid(), assetKey = asset) },
                    standYaw = MahjongTileTableLayout.seatYaw(layout.tableFacing, layout.seatLayout, seat),
                )
            },
        )
        releasePreviewAt(world, tableId, end)
        if (end == null) return COMMAND_FAILURE
        // Stage 已同步保存所有牌面與起始位置；debug 臨時牌不必繼續 tick 到演出結束。
        (wingTiles.flatMap { it.third.map(Pair<MahjongTileEntity, String>::first) } + winningTile).forEach(Entity::discard)
        return COMMAND_SUCCESS
    }

    /**
     * `showcase melds [winner_count] [cues]`：每位贏家都是單騎和牌，副露依序為吃（上家）、加槓（對家）、暗槓與大明槓（下家）。
     *
     * 一位贏家時為自摸，多位時為同一張捨牌的多家榮和。驗證副露起飛：橫置的鳴取牌與加槓疊上的牌在站起來時轉正，
     * 暗槓兩端露出牌背，編隊中各組之間留空隙，以及接近最多張數時多翼並排的寬度。
     *
     * @param source 指令發起來源。
     * @param cues 依贏家順序排列的展示理由識別碼。
     * @return 指令執行狀態碼。
     */
    private fun previewMeldShowcase(source: CommandSourceStack, cues: List<String>): Int {
        if (cues.any { showcaseRegistry.find(it) == null }) return COMMAND_FAILURE
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        // 單一贏家也使用四人桌預覽，不把贏家數當作對局人數。
        val isTsumo = cues.size == 1
        val standingAssets = listOf(MELD_SHOWCASE_WAIT_ASSET)
        val spawned = mutableListOf<MahjongTileEntity>()
        val wings = cues.mapIndexed { seat, cue ->
            val assets = mutableMapOf<Uuid, String>()

            /**
             * 建立牌張識別碼並登記其預覽素材。
             *
             * @param tileAssets 依順序排列的牌面素材識別字。
             * @return 對應的隨機牌張識別碼。
             */
            fun ids(vararg tileAssets: String): List<Uuid> = tileAssets.map { asset -> Uuid.random().also { assets[it] = asset } }
            val standing = ids(*standingAssets.toTypedArray())
            val chi = ids("s1", "s2", "s3")
            val pon = ids("p5", "p5", "p5")
            val addedKan = pon + ids("p5")
            val closedKan = ids("east", "east", "east", "east")
            val openKan = ids("m9", "m9", "m9", "m9")
            val melds = listOf(
                MahjongMeldTileGroup(MeldType.Chi, chi, chi.first(), RelativeDirection.Left, allTilesFaceDown = false, faceDownTileIds = emptySet()),
                MahjongMeldTileGroup(MeldType.AddedKan, addedKan, pon.first(), RelativeDirection.Across, allTilesFaceDown = false, faceDownTileIds = emptySet()),
                MahjongMeldTileGroup(
                    type = MeldType.ClosedKan,
                    tileIds = closedKan,
                    calledTileId = null,
                    sourceDirection = RelativeDirection.Self,
                    allTilesFaceDown = false,
                    faceDownTileIds = setOf(closedKan.first(), closedKan.last()),
                ),
                MahjongMeldTileGroup(MeldType.OpenKan, openKan, openKan.first(), RelativeDirection.Right, allTilesFaceDown = false, faceDownTileIds = emptySet()),
            )
            val closedKanFaceDown = winningHandFaceDownIndices(closedKan, setOf(closedKan.first(), closedKan.last()))
                .map(closedKan::get)
                .toSet()
            val placements = layout.meldPlacements(melds, seat) +
                standing.mapIndexed { index, id -> id to layout.handPlacement(seat, standing.size, index) }
            val entityIds = placements.mapValues { (id, placement) ->
                val pose = when {
                    id in standing -> MahjongTilePose.STANDING
                    id in closedKanFaceDown -> MahjongTilePose.FACE_DOWN
                    else -> MahjongTilePose.FACE_UP
                }
                tilePreviewSupport.spawnFreeTile(world, placement, pose, assets.getValue(id)).also(spawned::add).uuid.toKotlinUuid()
            }
            WinCelebrationShowcaseScheduler.Wing(
                seatIndex = seat,
                cueIds = listOf(cue),
                cards = showcaseWingCards(
                    standingTileIds = standing,
                    melds = melds,
                    assetKeyOf = assets::get,
                    backAppearanceOf = tilePreviewSupport::backAppearanceId,
                )
                    .map { it.copy(tileId = entityIds.getValue(it.tileId)) },
                standYaw = MahjongTileTableLayout.seatYaw(layout.tableFacing, layout.seatLayout, seat),
            )
        }
        val winningPlacement = if (isTsumo) layout.drawnTilePlacement(standingAssets.size) else layout.discardPlacement(0)
        val winningTile = tilePreviewSupport.spawnFreeTile(world, winningPlacement, MahjongTilePose.FACE_UP, MELD_SHOWCASE_WAIT_ASSET)
        val previewTableId = Uuid.random()
        val end = showcaseScheduler.schedule(
            world = world,
            tableId = previewTableId,
            tiles = TileEntityLookup.byEntityId(world),
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
            stagePlacement = layout.showcaseStagePlacement(),
            startGameTime = world.gameTime,
            winningTileId = winningTile.uuid.toKotlinUuid(),
            winningTileAssetKey = MELD_SHOWCASE_WAIT_ASSET,
            wings = wings,
        )
        releasePreviewAt(world, previewTableId, end)
        if (end == null) return COMMAND_FAILURE
        // Stage 已同步保存所有牌面與起始位置；debug 臨時牌不必繼續 tick 到演出結束。
        (spawned + winningTile).forEach(Entity::discard)
        return COMMAND_SUCCESS
    }

    /**
     * 直接從指定演出階段開始預覽。
     *
     * @param source 指令發起來源。
     * @param phase 要跳轉的固定階段名稱。
     * @param cue 展示理由識別碼。
     * @return 指令執行狀態碼。未知階段會失敗。
     */
    private fun previewShowcasePhase(source: CommandSourceStack, phase: String, cue: String): Int {
        val initialElapsedTicks = when (phase.lowercase()) {
            "launch" -> WinCelebrationCinematicTimeline.LAUNCH_START
            "orbit" -> WinCelebrationCinematicTimeline.ORBIT_BUILDUP_START
            "place" -> WinCelebrationCinematicTimeline.TNT_PLACEMENT_START
            "ignite" -> WinCelebrationCinematicTimeline.IGNITION_START
            "explode" -> WinCelebrationCinematicTimeline.EXPLOSION_START
            "reveal" -> WinCelebrationCinematicTimeline.TITLE_REVEAL_START
            else -> return COMMAND_FAILURE
        }
        return previewShowcase(source, isTsumo = true, cues = listOf(cue), initialElapsedTicks = initialElapsedTicks.toInt())
    }

    /**
     * 依選項預覽日麻的一般流局結算。
     *
     * @param source 指令來源。
     * @param options 預覽選項。
     * @return 成功預覽時為成功碼。
     */
    private fun previewRiichiExhaustiveDraw(source: CommandSourceStack, options: RiichiExhaustiveDrawPreviewOptions): Int = previewSettlement(
        source = source,
        reasonId = RiichiExhaustiveDrawReason.Normal.id,
        tenpaiCount = options.tenpai,
        scoreDelta = options.score,
        playerCount = options.players,
        meldCount = options.melds,
    )

    /**
     * 預覽川麻的流局結算：依序為聽牌、花豬、沒聽牌與已和牌的玩家，各自列出查花豬、查大叫與退稅的收付。
     *
     * @param source 指令來源。
     * @return 成功預覽時為成功碼。
     */
    private fun previewSichuanExhaustiveDraw(source: CommandSourceStack): Int = previewSettlement(
        source = source,
        reasonId = SichuanExhaustiveDrawReason.Normal.id,
        tenpaiCount = 1,
        seatResults = SICHUAN_PREVIEW_SEAT_RESULTS,
    )

    /**
     * 使用正式持久化舞台預覽流局排行榜。分數與牌面是示意資料，不執行規則結算。
     *
     * @param source 指令發起來源。
     * @param reasonId 流局原因識別碼。
     * @param tenpaiCount 要顯示為聽牌的玩家數。
     * @param proof 是否為第一位玩家公開九種九牌證明手牌。
     * @param scoreDelta 末位玩家取得、其餘玩家分攤的示意分數變動。
     * @param playerCount 預覽玩家數。
     * @param meldCount 第一位玩家的示意副露組數。
     * @param seatResults 依座位指定的狀態、分數變動與收付原因，取代 [scoreDelta] 與預設的狀態；為 null 時不指定。
     * @return 指令執行狀態碼。
     */
    private fun previewSettlement(
        source: CommandSourceStack,
        reasonId: String,
        tenpaiCount: Int,
        proof: Boolean = false,
        scoreDelta: Int = 0,
        playerCount: Int = 4,
        meldCount: Int = 0,
        seatResults: List<PreviewSeatResult>? = null,
    ): Int {
        if (':' !in reasonId) return COMMAND_FAILURE
        if (playerCount !in 2..4 || tenpaiCount !in 0..playerCount) return COMMAND_FAILURE
        if (seatResults != null && seatResults.size != playerCount) return COMMAND_FAILURE
        if (meldCount !in 0..RiichiExhaustiveDrawPreviewOptions.MAX_MELDS) return COMMAND_FAILURE
        val player = source.player ?: return COMMAND_FAILURE
        val layout = layoutFactory.create(
            playerBlockX = player.blockPosition().x,
            playerBlockY = player.blockPosition().y,
            playerBlockZ = player.blockPosition().z,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.forPlayerCount(playerCount),
        )
        val previousScores = when {
            seatResults != null -> seatResults.map(PreviewSeatResult::previousScore)
            scoreDelta == 0 -> List(playerCount) { 25_000 }
            else -> List(playerCount) { index -> RiichiExhaustiveDrawPreviewOptions.HIGHEST_PREVIOUS_SCORE - index * 2_000 }
        }
        val currentScores = previousScores.toMutableList()
        if (seatResults != null) {
            seatResults.forEachIndexed { seat, result -> currentScores[seat] += result.paymentReasons.sumOf { it.amount } }
        } else if (scoreDelta != 0) {
            val lastPlaceSeat = previousScores.lastIndex
            currentScores[lastPlaceSeat] += scoreDelta
            val payingSeats = previousScores.indices.filterNot { it == lastPlaceSeat }
            val basePayment = scoreDelta / payingSeats.size
            val remainder = scoreDelta % payingSeats.size
            payingSeats.forEachIndexed { index, seat -> currentScores[seat] -= basePayment + if (index < remainder) 1 else 0 }
        }
        val currentRanks = currentScores.indices
            .sortedWith(compareByDescending<Int> { currentScores[it] }.thenBy { it })
            .withIndex()
            .associate { (rank, seat) -> seat to rank + 1 }
        val playerIds = List(playerCount) { seat ->
            if (seat == 0) player.uuid.toKotlinUuid() else Uuid.random()
        }
        val previewMeldTiles = List(meldCount) { meldIndex ->
            List(DebugPreviewDefaults.MELD_TILE_COUNT) { tileIndex ->
                tilePreviewSupport.spawnFreeTile(
                    world = player.serverWorld,
                    placement = layout.handPlacement(handSize = DebugPreviewDefaults.RULE_CONFIG.initialHandSize, tileIndex = tileIndex),
                    pose = MahjongTilePose.FACE_UP,
                    assetKey = previewAssets[(meldIndex * DebugPreviewDefaults.MELD_TILE_COUNT + tileIndex) % previewAssets.size],
                )
            }
        }
        val previewMelds = previewMeldTiles.map { tiles ->
            MahjongMeldTileGroup(
                type = MeldType.Pon,
                tileIds = tiles.map { it.uuid.toKotlinUuid() },
                calledTileId = tiles[1].uuid.toKotlinUuid(),
                sourceDirection = RelativeDirection.Across,
                allTilesFaceDown = false,
                faceDownTileIds = emptySet(),
            )
        }
        layout.meldPlacements(previewMelds).forEach { (tileId, tilePlacement) ->
            previewMeldTiles.flatten().first { it.uuid.toKotlinUuid() == tileId }
                .placeAt(tilePlacement.x, tilePlacement.y, tilePlacement.z, tilePlacement.yaw, 0.0f)
        }
        val handShifts = mutableMapOf<Int, Double>()
        val seatContents = List(playerCount) { seat ->
            val handSize = if (seat == DebugVirtualTableLayout.DEBUG_SEAT_INDEX && meldCount > 0) {
                maxOf(MIN_DEBUG_CONCEALED_HAND_SIZE, DebugPreviewDefaults.RULE_CONFIG.initialHandSize - meldCount * DebugPreviewDefaults.MELD_TILE_COUNT)
            } else {
                DebugPreviewDefaults.RULE_CONFIG.initialHandSize
            }
            MahjongSeatAreaContent(
                melds = if (seat == DebugVirtualTableLayout.DEBUG_SEAT_INDEX) previewMelds else emptyList(),
                setAsideTileCount = 0,
                standingTileCount = handSize,
            )
        }
        val obstacles = MahjongTableAreaLayout.obstaclesBySeat(
            seatLayout = MahjongTableSeatLayout.forPlayerCount(playerCount),
            tileLayout = layout.tileLayout,
            wallClearance = null,
            seats = seatContents,
        )
        val previewTilesBySeat = List(playerCount) { seat ->
            val handSize = seatContents[seat].standingTileCount
            val handShift = MahjongPlayerAreaLayout.handShift(
                tileLayout = layout.tileLayout,
                wallClearance = null,
                otherSeatTiles = obstacles[seat],
                melds = seatContents[seat].melds,
                setAsideTileCount = 0,
                standingTileCount = handSize,
                playerCount = playerCount,
            )
            handShifts[seat] = handShift
            val assets = if (proof && seat == 0) {
                KYUUSHU_PREVIEW_ASSETS
            } else {
                List(handSize) { index ->
                    previewAssets[(seat * 7 + index) % previewAssets.size]
                }
            }
            assets.mapIndexed { index, asset ->
                tilePreviewSupport.spawnFreeTile(
                    world = player.serverWorld,
                    placement = layout.handPlacement(seat, assets.size, index, handShift),
                    pose = MahjongTilePose.STANDING,
                    assetKey = asset,
                ) to asset
            }
        }
        val revealedAssetsById = mutableMapOf<Uuid, String>()
        val players = List(playerCount) { seat ->
            val handDisclosure = when {
                proof && seat == 0 -> ExhaustiveDrawHandDisclosure.PROOF
                seat < tenpaiCount -> ExhaustiveDrawHandDisclosure.TENPAI
                else -> ExhaustiveDrawHandDisclosure.CONCEALED
            }
            val handTiles = previewTilesBySeat[seat]
            if (handDisclosure != ExhaustiveDrawHandDisclosure.CONCEALED) {
                handTiles.forEach { (tile, asset) -> revealedAssetsById[tile.uuid.toKotlinUuid()] = asset }
            }
            ExhaustiveDrawSettlementPlayerPresentation(
                ranking = ScoreRankingPlayer(
                    playerId = playerIds[seat],
                    seatIndex = seat,
                    isAi = seat != 0,
                    previousScore = previousScores[seat],
                    currentScore = currentScores[seat],
                    previousRank = seat + 1,
                    currentRank = currentRanks.getValue(seat),
                ),
                seatWind = Wind.entries[seat],
                handTileIds = handTiles.map { it.first.uuid.toKotlinUuid() },
                drawnTileId = null,
                handDisclosure = handDisclosure,
                revealedHandTileIds = if (handDisclosure == ExhaustiveDrawHandDisclosure.CONCEALED) emptyList() else handTiles.map { it.first.uuid.toKotlinUuid() },
                waitingTiles = emptyList(),
                statusId = when {
                    seatResults != null -> seatResults[seat].statusId
                    proof && seat == 0 -> BuiltInExhaustiveDrawSettlementStatusIds.DRAW_DECLARATION
                    seat < tenpaiCount -> BuiltInExhaustiveDrawSettlementStatusIds.TENPAI
                    reasonId.endsWith(":normal") -> BuiltInExhaustiveDrawSettlementStatusIds.NOTEN
                    else -> null
                },
                paymentReasons = seatResults?.get(seat)?.paymentReasons.orEmpty(),
            )
        }
        val previewTableId = Uuid.random()
        val end = exhaustiveDrawSettlementScheduler.schedule(
            world = player.serverWorld,
            tableId = previewTableId,
            tiles = TileEntityLookup.byEntityId(player.serverWorld),
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
            tableFacing = layout.tableFacing,
            tileLayout = layout.tileLayout,
            placement = layout.showcaseStagePlacement(),
            request = ExhaustiveDrawSettlementPresentationRequest(reasonId = reasonId, players = players, afterWins = false, earlierWinSettlements = emptyList()),
            waitingTileAssetsBySeat = players.filter { it.handDisclosure == ExhaustiveDrawHandDisclosure.TENPAI }
                .associate { it.ranking.seatIndex to DEFAULT_WAITING_TILE_ASSETS },
            revealedTileAssetsById = revealedAssetsById,
            handShiftsBySeat = handShifts,
            earliestStartGameTime = player.serverWorld.gameTime,
        )
        releasePreviewAt(player.serverWorld, previewTableId, end)
        if (end == null) return COMMAND_FAILURE
        entityLifecycle.schedule(
            world = player.serverWorld,
            endGameTime = end,
            entities = previewTilesBySeat.flatten().map(Pair<MahjongTileEntity, String>::first) + previewMeldTiles.flatten(),
        )
        source.sendSuccess({ Component.literal("Exhaustive draw settlement preview active until game time $end") }, false)
        return COMMAND_SUCCESS
    }

    /**
     * 使用正式排程器預覽末位至第一名的終局揭曉。
     *
     * @param source 指令發起來源。
     * @param playerCount 已由指令驗證的玩家數。
     * @return 指令執行狀態碼。
     */
    private fun previewMatchSettlement(source: CommandSourceStack, playerCount: Int): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockX,
            playerBlockY = player.blockY,
            playerBlockZ = player.blockZ,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.forPlayerCount(playerCount),
        )
        val scores = listOf(120_000, 45_000, 25_000, -12_000).take(playerCount)
        val playerIds = List(playerCount) { index -> if (index == 0) player.uuid.toKotlinUuid() else Uuid.random() }
        val request = MatchSettlementPresentationRequest(
            ruleModuleId = RiichiRuleModuleIds.RIICHI,
            players = List(playerCount) { seatIndex ->
                MatchSettlementPlayerPresentation(
                    playerId = playerIds[seatIndex],
                    seatIndex = seatIndex,
                    isAi = seatIndex != 0,
                    initialSeatIndex = seatIndex,
                    finalScore = scores[seatIndex],
                    finalRank = seatIndex + 1,
                )
            },
        )
        val previewTableId = Uuid.random()
        val end = matchSettlementScheduler.schedule(
            world = world,
            tableId = previewTableId,
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
            placement = layout.showcaseStagePlacement(),
            earliestStartGameTime = world.gameTime,
            request = request,
        )
        releasePreviewAt(world, previewTableId, end)
        if (end == null) return COMMAND_FAILURE
        source.sendSuccess({ Component.literal("Match settlement preview active until game time $end") }, false)
        return COMMAND_SUCCESS
    }

    /**
     * 使用正式排程器預覽胡牌結算與排行。役種、手牌與分數皆為版面測試資料，不保證構成合法和牌。
     *
     * @param source 指令發起來源。
     * @param preview 要呈現的結算情境。
     * @param winnerCount 已由指令驗證的贏家數。
     * @return 指令執行狀態碼。
     */
    private fun previewWinSettlement(
        source: CommandSourceStack,
        preview: WinSettlementPreview,
        winnerCount: Int,
    ): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockX,
            playerBlockY = player.blockY,
            playerBlockZ = player.blockZ,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val playerIds = List(4) { index -> if (index == 0) player.uuid.toKotlinUuid() else Uuid.random() }
        val tileAssetsById = mutableMapOf<Uuid, String>()
        val winners = List(winnerCount) { winnerIndex ->
            val handIds = List(DebugPreviewDefaults.RULE_CONFIG.initialHandSize - 7) { tileIndex ->
                Uuid.random().also { tileAssetsById[it] = previewAssets[(winnerIndex * 7 + tileIndex) % previewAssets.size] }
            }
            val ponIds = List(3) { Uuid.random().also { id -> tileAssetsById[id] = "s3" } }
            val kanIds = List(4) { Uuid.random().also { id -> tileAssetsById[id] = "p8" } }
            val winningTileId = Uuid.random().also { tileAssetsById[it] = if (winnerIndex == 0) "m1" else "p${winnerIndex + 1}" }
            val yakuman = preview == WinSettlementPreview.YAKUMAN || preview == WinSettlementPreview.PAO
            // 自摸與流局滿貫沒有放銃者；只有榮和（含役滿榮和）才歸咎到特定玩家。
            val dealsIn = preview == WinSettlementPreview.RON || yakuman
            val regularYakuEntries = if (preview == WinSettlementPreview.RON && winnerIndex == 0) {
                listOf(
                    RiichiYakuType.Riichi to 1,
                    RiichiYakuType.Ippatsu to 1,
                    RiichiYakuType.MenzenTsumo to 1,
                    RiichiYakuType.Pinfu to 1,
                    RiichiYakuType.Tanyao to 1,
                    RiichiYakuType.Iipeikou to 1,
                    RiichiYakuType.SanshokuDoujun to 2,
                    RiichiYakuType.Ittsuu to 2,
                    RiichiYakuType.Chanta to 2,
                    RiichiYakuType.Toitoi to 2,
                    RiichiYakuType.Honitsu to 3,
                    RiichiYakuType.Chinitsu to 6,
                )
            } else {
                listOf(
                    RiichiYakuType.Riichi to 1,
                    RiichiYakuType.Ippatsu to 1,
                    RiichiYakuType.Pinfu to 1,
                )
            }
            WinSettlementWinnerPresentation(
                playerId = playerIds[winnerIndex],
                seatIndex = winnerIndex,
                responsiblePlayerId = if (dealsIn) playerIds.getOrNull(winnerCount) else null,
                totalScore = previewWinTotal(preview),
                standingTileIds = handIds,
                melds = listOf(
                    MeldPresentation(MeldType.Pon, ponIds, ponIds.first(), RelativeDirection.Left, false, emptySet()),
                    MeldPresentation(MeldType.ClosedKan, kanIds, null, RelativeDirection.Self, false, setOf(kanIds.first(), kanIds.last())),
                ),
                winningTileId = winningTileId,
                detailFields = buildList {
                    add(
                        element = WinSettlementDetailField(
                            id = RiichiWinSettlementIds.YAKU_FIELD,
                            value = WinSettlementDetailValue.Entries(
                                entries = if (yakuman) {
                                    listOf(
                                        RiichiWinSettlementIds.yakumanEntry(RiichiYakuType.KokushiMusou13Wait, 2),
                                        RiichiWinSettlementIds.yakumanEntry(RiichiYakuType.Daisangen, 1),
                                    )
                                } else if (preview != WinSettlementPreview.NAGASHI) {
                                    regularYakuEntries.map { (type, han) -> RiichiWinSettlementIds.yakuEntry(type, han) }
                                } else {
                                    listOf(WinSettlementDetailEntry(RiichiWinSettlementIds.NAGASHI_MANGAN))
                                },
                            ),
                        ),
                    )
                    if (!yakuman && preview != WinSettlementPreview.NAGASHI) {
                        val totalHan = regularYakuEntries.sumOf { (_, han) -> han }
                        add(
                            element = WinSettlementDetailField(
                                id = RiichiWinSettlementIds.HAN_FU_FIELD,
                                value = WinSettlementDetailValue.Quantities(
                                    quantities = listOf(
                                        WinSettlementQuantity(RiichiWinSettlementIds.HAN, totalHan),
                                        WinSettlementQuantity(RiichiWinSettlementIds.FU, PREVIEW_FU),
                                    ),
                                ),
                            ),
                        )
                    } else if (yakuman) {
                        add(
                            element = WinSettlementDetailField(
                                id = RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD,
                                value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(RiichiWinSettlementIds.YAKUMAN, PREVIEW_YAKUMAN_MULTIPLIER))),
                            ),
                        )
                    }
                    add(WinSettlementDetailField(RiichiWinSettlementIds.DORA_FIELD, WinSettlementDetailValue.TileFaces(listOf(Tile.Numeric(Tile.Suit.Character, 1), Tile.Numeric(Tile.Suit.Dot, 5)).map(::TileFaceView))))
                    add(WinSettlementDetailField(RiichiWinSettlementIds.URA_DORA_FIELD, WinSettlementDetailValue.TileFaces(listOf(TileFaceView(Tile.Numeric(Tile.Suit.Bamboo, 3))))))
                },
            )
        }
        val payments = previewWinPayments(preview, winnerCount)
        val scoresAfter = PREVIEW_SCORES_BEFORE.mapIndexed { seatIndex, before ->
            before + if (preview == WinSettlementPreview.NAGASHI) PREVIEW_NAGASHI_DELTAS[seatIndex] else payments[seatIndex].sumOf(SettlementPaymentReason::amount)
        }
        val ranking = ScoreRankingPresentation(
            players = PREVIEW_SCORES_BEFORE.zip(scoresAfter).mapIndexed { seatIndex, (before, after) ->
                ScoreRankingPlayer(
                    playerId = playerIds[seatIndex],
                    seatIndex = seatIndex,
                    isAi = seatIndex != 0,
                    previousScore = before,
                    currentScore = after,
                    previousRank = previewRank(PREVIEW_SCORES_BEFORE, seatIndex),
                    currentRank = previewRank(scoresAfter, seatIndex),
                )
            },
        )
        val request = WinSettlementPresentationRequest(
            outcomeId = if (preview == WinSettlementPreview.NAGASHI) {
                RiichiRoundOutcomeIds.NAGASHI_MANGAN
            } else if (preview == WinSettlementPreview.TSUMO) {
                BuiltInRoundOutcomeIds.TSUMO
            } else {
                BuiltInRoundOutcomeIds.RON
            },
            // preview 只示範日麻的兩種一般胡牌與流局滿貫，平台依規則選用日麻模板。
            ruleModuleId = RiichiRuleModuleIds.RIICHI,
            isTsumo = preview == WinSettlementPreview.TSUMO,
            winners = winners,
            ranking = ranking,
            paymentReasonsByPlayerId = payments.withIndex().filter { it.value.isNotEmpty() }.associate { (seatIndex, lines) -> playerIds[seatIndex] to lines },
        )
        val previewTableId = Uuid.random()
        val end = winSettlementScheduler.schedule(
            world = world,
            tableId = previewTableId,
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
            placement = layout.showcaseStagePlacement(),
            earliestStartGameTime = world.gameTime,
            request = request,
            tileAssetsById = tileAssetsById,
        )
        releasePreviewAt(world, previewTableId, end)
        return if (end != null) COMMAND_SUCCESS else COMMAND_FAILURE
    }

    /**
     * 使用正式排程器預覽四川麻將的胡牌結算。手牌、番種與分數皆為版面測試資料，不保證構成合法和牌。
     *
     * - 自摸：座位 0 自摸，另外三家各付一份。每人只有和牌一筆，所以不列明細。
     * - 胡牌：座位 0 胡座位 1 槓後打出的牌（槓上炮），座位 1 的槓錢以呼叫轉移轉給座位 0。
     * - 中途胡牌：同一手胡牌在血戰到底裡的中途面板，只列分數變化、不列明細，完整內容留到本局結束。
     * - 本局結束：先前的槓上炮只列贏家詳情，接著最後的自摸，排行合計整局。
     *
     * @param source 指令發起來源。
     * @param preview 要呈現的結算情境。
     * @return 指令執行狀態碼。
     */
    private fun previewSichuanWinSettlement(source: CommandSourceStack, preview: SichuanWinSettlementPreview): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockX,
            playerBlockY = player.blockY,
            playerBlockZ = player.blockZ,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val playerIds = List(4) { index -> if (index == 0) player.uuid.toKotlinUuid() else Uuid.random() }
        val tileAssetsById = mutableMapOf<Uuid, String>()
        val requests = when (preview) {
            SichuanWinSettlementPreview.ROUND_END -> {
                val ron = sichuanPreviewRequest(playerIds, tileAssetsById, isTsumo = false, scoresBefore = SICHUAN_PREVIEW_SCORES_BEFORE, includesWinnerDetails = true)
                val tsumo = sichuanPreviewRequest(
                    playerIds = playerIds,
                    tileAssetsById = tileAssetsById,
                    isTsumo = true,
                    scoresBefore = ron.ranking.players.map { it.currentScore },
                    includesWinnerDetails = true,
                )
                val reasonIds = SettlementPaymentReasonIds()
                val roundTotal = with(RoundAccountingRecording) {
                    RoundAccounting(startScores = ron.ranking.players.associate { it.playerId to it.previousScore })
                        .appendSettlement(ron, reasonIds)
                        .appendSettlement(tsumo, reasonIds)
                        .total(
                            playerOrder = playerIds,
                            settledScores = tsumo.ranking.players.associate { it.playerId to it.currentScore },
                            winPaymentReasonIds = reasonIds.winPayments,
                        )
                }
                val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(ron), tsumo, roundTotal)
                earlier + total
            }
            else -> listOf(
                element = sichuanPreviewRequest(
                    playerIds = playerIds,
                    tileAssetsById = tileAssetsById,
                    isTsumo = preview == SichuanWinSettlementPreview.TSUMO,
                    scoresBefore = SICHUAN_PREVIEW_SCORES_BEFORE,
                    includesWinnerDetails = preview != SichuanWinSettlementPreview.CONTINUING,
                ),
            )
        }
        val previewTableId = Uuid.random()
        // 多面面板依序排定，一面結束才接下一面，與本局結束時相同。
        var end: Long? = world.gameTime
        requests.forEach { request ->
            val start = end ?: return@forEach
            end = winSettlementScheduler.schedule(
                world = world,
                tableId = previewTableId,
                // 預覽桌沒有對局，演出屬於一個不存在的場次。
                matchId = Uuid.random(),
                presentationKey = activeTablePresentations.previewKey(previewTableId),
                controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
                placement = layout.showcaseStagePlacement(),
                earliestStartGameTime = start,
                request = request,
                tileAssetsById = tileAssetsById,
            )
        }
        releasePreviewAt(world, previewTableId, end)
        return if (end != null) COMMAND_SUCCESS else COMMAND_FAILURE
    }

    /**
     * 建立一筆四川麻將預覽用的胡牌結算，座位 0 胡牌。
     *
     * @param playerIds 各座位的玩家。
     * @param tileAssetsById 收集預覽牌的素材。
     * @param isTsumo 是否自摸。否則是座位 1 放的槓上炮。
     * @param scoresBefore 結算前各座位的分數。
     * @param includesWinnerDetails 是否列出贏家詳情。
     * @return 胡牌結算。
     */
    private fun sichuanPreviewRequest(
        playerIds: List<Uuid>,
        tileAssetsById: MutableMap<Uuid, String>,
        isTsumo: Boolean,
        scoresBefore: List<Int>,
        includesWinnerDetails: Boolean,
    ): WinSettlementPresentationRequest {
        val handIds = SICHUAN_PREVIEW_HAND.map { asset -> Uuid.random().also { tileAssetsById[it] = asset } }
        val winningTileId = Uuid.random().also { tileAssetsById[it] = SICHUAN_PREVIEW_WINNING_TILE }
        val fans = if (isTsumo) {
            listOf(SichuanFanType.ALL_PUNGS, SichuanFanType.ROOT, SichuanFanType.SELF_DRAW)
        } else {
            listOf(SichuanFanType.FULL_FLUSH, SichuanFanType.WIN_ON_KAN_DISCARD)
        }
        val totalFan = fans.sumOf { it.fan }
        val share = 1 shl totalFan
        val win = BuiltInPaymentReasonIds.WIN
        val payments: Map<Int, List<SettlementPaymentReason>> = if (isTsumo) {
            mapOf(0 to listOf(SettlementPaymentReason(win, share * 3))) +
                (1..3).associateWith { listOf(SettlementPaymentReason(BuiltInPaymentReasonIds.SELF_DRAWN_ON, -share)) }
        } else {
            mapOf(
                0 to listOf(SettlementPaymentReason(win, share), SettlementPaymentReason(SichuanSettlementIds.KAN_TRANSFER, SICHUAN_PREVIEW_KAN_MONEY)),
                1 to listOf(
                    SettlementPaymentReason(BuiltInPaymentReasonIds.DEAL_IN, -share),
                    SettlementPaymentReason(SichuanSettlementIds.KAN_TRANSFER, -SICHUAN_PREVIEW_KAN_MONEY),
                ),
            )
        }
        val scoresAfter = scoresBefore.mapIndexed { seatIndex, before -> before + payments[seatIndex].orEmpty().sumOf(SettlementPaymentReason::amount) }
        return WinSettlementPresentationRequest(
            outcomeId = if (isTsumo) BuiltInRoundOutcomeIds.TSUMO else BuiltInRoundOutcomeIds.RON,
            ruleModuleId = SichuanRuleModuleIds.SICHUAN,
            isTsumo = isTsumo,
            winners = listOf(
                element = WinSettlementWinnerPresentation(
                    playerId = playerIds[0],
                    seatIndex = 0,
                    responsiblePlayerId = if (isTsumo) null else playerIds[1],
                    totalScore = if (isTsumo) share * 3 else share,
                    standingTileIds = handIds,
                    melds = emptyList(),
                    winningTileId = winningTileId,
                    detailFields = listOf(
                        WinSettlementDetailField(
                            id = SichuanWinSettlementIds.FAN_FIELD,
                            value = WinSettlementDetailValue.Entries(
                                entries = fans.map { type ->
                                    WinSettlementDetailEntry(
                                        id = SichuanWinSettlementIds.fan(type),
                                        quantity = WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, type.fan),
                                    )
                                },
                            ),
                        ),
                        WinSettlementDetailField(
                            id = SichuanWinSettlementIds.FAN_TOTAL_FIELD,
                            value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, totalFan))),
                        ),
                    ),
                ),
            ),
            ranking = ScoreRankingPresentation(
                players = scoresBefore.zip(scoresAfter).mapIndexed { seatIndex, (before, after) ->
                    ScoreRankingPlayer(
                        playerId = playerIds[seatIndex],
                        seatIndex = seatIndex,
                        isAi = seatIndex != 0,
                        previousScore = before,
                        currentScore = after,
                        previousRank = previewRank(scoresBefore, seatIndex),
                        currentRank = previewRank(scoresAfter, seatIndex),
                    )
                },
            ),
            includesWinnerDetails = includesWinnerDetails,
            // 只有和牌一筆的玩家不列出，與正式結算一致；自摸示範因此沒有任何明細。
            paymentReasonsByPlayerId = payments
                .filterValues { reasons -> reasons.singleOrNull()?.reasonId != win }
                .mapKeys { (seatIndex, _) -> playerIds[seatIndex] },
        )
    }

    /**
     * 使用正式排程器預覽台灣麻將的胡牌結算。手牌、花牌與分數皆為版面測試資料，不保證構成合法和牌。特殊花牌和牌不攤牌，
     * 沒有手牌列。
     *
     * @param source 指令發起來源。
     * @param preview 要呈現的結算情境。
     * @return 指令執行狀態碼。
     */
    private fun previewTaiwanWinSettlement(source: CommandSourceStack, preview: TaiwanWinSettlementPreview): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val world = player.serverWorld
        val layout = layoutFactory.create(
            playerBlockX = player.blockX,
            playerBlockY = player.blockY,
            playerBlockZ = player.blockZ,
            tableFacing = player.direction.toMahjongTableFacing(),
            seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        )
        val playerIds = List(4) { index -> if (index == 0) player.uuid.toKotlinUuid() else Uuid.random() }
        val tileAssetsById = mutableMapOf<Uuid, String>()
        val flowerFaces = FlowerTiles.ALL.map { TileFaceView(Tile.Extension(it)) }
        val special = preview == TaiwanWinSettlementPreview.EIGHT_FLOWERS || preview == TaiwanWinSettlementPreview.SEVEN_FLOWERS
        val handIds = if (special) {
            emptyList()
        } else {
            List(TAIWAN_PREVIEW_HAND_SIZE) { index -> Uuid.random().also { tileAssetsById[it] = previewAssets[index % previewAssets.size] } }
        }
        val winningTileId = if (special) null else Uuid.random().also { tileAssetsById[it] = "m1" }
        // 一般胡牌示範常見台種，胡別人的牌含一個八台以上的強調項目；台數只供版面測試，不保證與手牌一致。
        val taiResults = when (preview) {
            TaiwanWinSettlementPreview.TSUMO -> listOf(
                TaiwanTaiResult(TaiwanTaiType.ConcealedHand, 1),
                TaiwanTaiResult(TaiwanTaiType.SelfDraw, 1),
                TaiwanTaiResult(TaiwanTaiType.FullyConcealedHand, 1),
                TaiwanTaiResult(TaiwanTaiType.SeatFlower, 1),
                TaiwanTaiResult(TaiwanTaiType.AllSequences, 2),
            )
            TaiwanWinSettlementPreview.RON -> listOf(
                TaiwanTaiResult(TaiwanTaiType.ConcealedHand, 1),
                TaiwanTaiResult(TaiwanTaiType.SingleWait, 1),
                TaiwanTaiResult(TaiwanTaiType.AllTriplets, 4),
                TaiwanTaiResult(TaiwanTaiType.FullFlush, 8),
            )
            TaiwanWinSettlementPreview.EIGHT_FLOWERS -> listOf(calculateTaiwanEightFlowers())
            TaiwanWinSettlementPreview.SEVEN_FLOWERS -> listOf(calculateTaiwanSevenFlowers())
        }
        val flowerFields = if (special) {
            listOf(
                WinSettlementDetailField(TaiwanWinSettlementIds.FLOWERS_FIELD, WinSettlementDetailValue.TileFaces(flowerFaces.dropLast(1))),
                WinSettlementDetailField(TaiwanWinSettlementIds.WINNING_FLOWER_FIELD, WinSettlementDetailValue.TileFaces(listOf(flowerFaces.last()))),
            )
        } else {
            listOf(WinSettlementDetailField(TaiwanWinSettlementIds.FLOWERS_FIELD, WinSettlementDetailValue.TileFaces(flowerFaces.take(2))))
        }
        // 贏家是閒家：自摸時莊家那一條只算莊家那一份（自摸示範連兩莊），胡莊家的牌時每一份都算，七搶一被搶的是閒家所以不列。
        val handTai = taiResults.sumOf { it.tai }
        val dealerStreak = if (preview == TaiwanWinSettlementPreview.TSUMO) 2 else 0
        val dealerTai = 1 + 2 * dealerStreak
        val dealerPaysAlone = preview == TaiwanWinSettlementPreview.TSUMO || preview == TaiwanWinSettlementPreview.EIGHT_FLOWERS
        val dealerEntry = WinSettlementDetailEntry(
            id = if (dealerStreak == 0) TaiwanWinSettlementIds.DEALER_ENTRY else TaiwanWinSettlementIds.DEALER_STREAK_ENTRY,
            quantity = WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, dealerTai),
            nameQuantity = WinSettlementQuantity(TaiwanWinSettlementIds.DEALER_STREAK_UNIT, dealerStreak).takeIf { dealerStreak > 0 },
            appliesToSomePayersOnly = dealerPaysAlone,
        ).takeIf { preview != TaiwanWinSettlementPreview.SEVEN_FLOWERS }
        val taiTotal = if (dealerEntry != null && !dealerPaysAlone) handTai + dealerTai else handTai
        val detailFields = flowerFields + listOfNotNull(
            WinSettlementDetailField(
                id = TaiwanWinSettlementIds.TAI_FIELD,
                value = WinSettlementDetailValue.Entries(
                    entries = taiResults.map { result -> TaiwanWinSettlementIds.taiEntry(result.type, result.tai) } + listOfNotNull(dealerEntry),
                ),
            ),
            WinSettlementDetailField(
                id = TaiwanWinSettlementIds.TAI_TOTAL_FIELD,
                value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, taiTotal))),
            ),
            WinSettlementDetailField(
                id = TaiwanWinSettlementIds.DEALER_TAI_TOTAL_FIELD,
                value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(TaiwanWinSettlementIds.TAI_UNIT, handTai + dealerTai))),
            ).takeIf { dealerPaysAlone },
        )
        val isTsumo = preview == TaiwanWinSettlementPreview.TSUMO || preview == TaiwanWinSettlementPreview.EIGHT_FLOWERS
        val request = WinSettlementPresentationRequest(
            outcomeId = when (preview) {
                TaiwanWinSettlementPreview.TSUMO -> BuiltInRoundOutcomeIds.TSUMO
                TaiwanWinSettlementPreview.RON -> BuiltInRoundOutcomeIds.RON
                TaiwanWinSettlementPreview.EIGHT_FLOWERS -> TaiwanRoundOutcomeIds.EIGHT_FLOWERS
                TaiwanWinSettlementPreview.SEVEN_FLOWERS -> TaiwanRoundOutcomeIds.SEVEN_FLOWERS
            },
            ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
            isTsumo = isTsumo,
            winners = listOf(
                element = WinSettlementWinnerPresentation(
                    playerId = playerIds[0],
                    seatIndex = 0,
                    responsiblePlayerId = if (isTsumo) null else playerIds[1],
                    totalScore = TAIWAN_PREVIEW_SCORE,
                    standingTileIds = handIds,
                    melds = emptyList(),
                    winningTileId = winningTileId,
                    detailFields = detailFields,
                ),
            ),
            ranking = ScoreRankingPresentation(
                players = listOf(31_000, 28_000, 24_000, 17_000).zip(listOf(31_340, 27_660, 24_000, 17_000)).mapIndexed { seatIndex, (before, after) ->
                    ScoreRankingPlayer(playerIds[seatIndex], seatIndex, seatIndex != 0, before, after, seatIndex + 1, seatIndex + 1)
                },
            ),
            paymentReasonsByPlayerId = emptyMap(),
        )
        val previewTableId = Uuid.random()
        val end = winSettlementScheduler.schedule(
            world = world,
            tableId = previewTableId,
            // 預覽桌沒有對局，演出屬於一個不存在的場次。
            matchId = Uuid.random(),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            controllerPos = BlockPos(layout.controllerX, layout.controllerY, layout.controllerZ),
            placement = layout.showcaseStagePlacement(),
            earliestStartGameTime = world.gameTime,
            request = request,
            tileAssetsById = tileAssetsById,
        )
        releasePreviewAt(world, previewTableId, end)
        return if (end != null) COMMAND_SUCCESS else COMMAND_FAILURE
    }

    /**
     * 以臨時牌預覽理牌、倒牌與胡牌特效。自摸另生成獨立和牌張，榮和則在牌河位置生成和牌張。特效結束後清除臨時實體。
     *
     * @param source 指令發起來源。
     * @param isTsumo 是否採用自摸時間線。
     * @param tileArg 牌面素材引數。null 時由預覽工具選用預設值。
     * @return 指令執行狀態碼。
     */
    private fun previewWin(source: CommandSourceStack, isTsumo: Boolean, tileArg: String?): Int {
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
        val handPlacements = (0 until handSize).map { slot -> layout.handPlacement(handSize = handSize, tileIndex = slot) }
        val sortedPlacements = if (isTsumo) {
            listOf(layout.drawnTilePlacement(standingTileCount = handSize)) + handPlacements
        } else {
            handPlacements
        }
        val handTiles = sortedPlacements.shuffled(DebugRandomness.random()).map { shuffledPlacement ->
            tilePreviewSupport.spawnFreeTile(world, shuffledPlacement, MahjongTilePose.STANDING, assetKey)
        }

        val reorderStartGameTime = world.gameTime
        handTiles.forEachIndexed { index, tile ->
            TileAnimationSteps.scheduleInstantReorder(
                tile = tile,
                finalPlacement = sortedPlacements[index],
                startGameTime = reorderStartGameTime,
            )
        }

        val winningTile: MahjongTileEntity
        val handLaydownEndGameTime: Long
        if (isTsumo) {
            winningTile = handTiles.first()
            val winTileLaydownStartGameTime = reorderStartGameTime + MahjongTileMotionTimings.WIN_WINNING_TILE_LAYDOWN_DELAY_TICKS
            val winTileLaydownEndGameTime = winTileLaydownStartGameTime + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
            TileAnimationSteps.scheduleLaydown(winningTile, winTileLaydownStartGameTime, playGroupSound = true)
            val restLaydownStartGameTime = winTileLaydownEndGameTime + MahjongTileMotionTimings.WIN_PRE_HAND_LAYDOWN_DELAY_TICKS
            val restTiles = handTiles - winningTile
            TileAnimationSteps.scheduleGroupLaydown(restTiles, restLaydownStartGameTime)
            handLaydownEndGameTime = restLaydownStartGameTime + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
        } else {
            val discardedPlacement = layout.discardPlacement(discardIndex = 0)
            winningTile = tilePreviewSupport.spawnFreeTile(world, discardedPlacement, MahjongTilePose.FACE_UP, assetKey)
            val reorderEndGameTime = reorderStartGameTime + MahjongTileMotionTimings.WIN_POST_REORDER_DELAY_TICKS
            val handLaydownStartGameTime = reorderEndGameTime + MahjongTileMotionTimings.WIN_PRE_HAND_LAYDOWN_DELAY_TICKS
            TileAnimationSteps.scheduleGroupLaydown(handTiles, handLaydownStartGameTime)
            handLaydownEndGameTime = handLaydownStartGameTime + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
        }

        val effectStartGameTime = handLaydownEndGameTime + MahjongTileMotionTimings.WIN_PRE_EFFECT_DELAY_TICKS
        val effectEndGameTime = effectStartGameTime + MahjongTileMotionTimings.WIN_EFFECT_DURATION_TICKS
        val allSpawnedTiles = if (isTsumo) handTiles else handTiles + winningTile
        val previewTableId = Uuid.random()
        effectScheduler.schedule(
            world = world,
            tableId = previewTableId,
            // 預覽桌沒有對局，效果屬於一個不存在的場次。
            matchId = Uuid.random(),
            tiles = TileEntityLookup.byEntityId(world),
            presentationKey = activeTablePresentations.previewKey(previewTableId),
            targetTileId = winningTile.uuid.toKotlinUuid(),
            startGameTime = effectStartGameTime,
            endGameTime = effectEndGameTime,
            onComplete = { allSpawnedTiles.forEach(Entity::discard) },
        )
        releasePreviewAt(world, previewTableId, effectEndGameTime)
        return COMMAND_SUCCESS
    }

    /**
     * 預覽排定的演出結束時結束展示桌的預覽識別碼；沒有排定時立即結束，之後不再有實體以它顯示。
     *
     * @param world 提供絕對 game time 的世界。
     * @param previewId 展示桌的合成識別碼。
     * @param endGameTime 預覽演出結束的 game time。沒有排定時為 null。
     */
    private fun releasePreviewAt(world: ServerLevel, previewId: Uuid, endGameTime: Long?) {
        if (endGameTime == null) {
            activeTablePresentations.endPreview(previewId)
        } else {
            entityLifecycle.schedule(world = world, endGameTime = endGameTime, entities = emptyList()) { activeTablePresentations.endPreview(previewId) }
        }
    }

    /**
     * 預覽贏家的和牌點數。
     *
     * @param preview 預覽情境。
     * @return 每位贏家的和牌點數。
     */
    private fun previewWinTotal(preview: WinSettlementPreview): Int = when (preview) {
        WinSettlementPreview.YAKUMAN, WinSettlementPreview.PAO -> 32_000
        WinSettlementPreview.NAGASHI -> 8_000
        WinSettlementPreview.TSUMO -> 7_900
        WinSettlementPreview.RON -> 7_700
    }

    /**
     * 預覽各座位依原因逐筆列出的收付。日麻預覽都在一本場、場上有一根供託的情況下胡牌。
     *
     * - 榮和：前 [winnerCount] 個座位是贏家，下一個座位放銃。頭跳的座位 0 拿走供託。
     * - 自摸：座位 0 自摸，座位 3 是莊家。
     * - 包牌：座位 1 放銃付一半，座位 2 是包牌責任者付另一半。
     * - 流局滿貫是規則直接給出分數的特殊結果，不逐筆列出。
     *
     * @param preview 預覽情境。
     * @param winnerCount 榮和贏家數。
     * @return 依座位排列、每個座位的收付。
     */
    private fun previewWinPayments(preview: WinSettlementPreview, winnerCount: Int): List<List<SettlementPaymentReason>> {
        val amounts = List(PREVIEW_SCORES_BEFORE.size) { linkedMapOf<String, Int>() }
        fun pay(seatIndex: Int, reasonId: String, amount: Int) {
            amounts[seatIndex][reasonId] = (amounts[seatIndex][reasonId] ?: 0) + amount
        }
        val win = BuiltInPaymentReasonIds.WIN
        val honba = RiichiPaymentReasonIds.HONBA
        val total = previewWinTotal(preview)
        when (preview) {
            WinSettlementPreview.NAGASHI -> return List(PREVIEW_SCORES_BEFORE.size) { emptyList() }
            WinSettlementPreview.TSUMO -> {
                listOf(1 to 2_000, 2 to 2_000, 3 to 3_900).forEach { (payer, amount) ->
                    pay(payer, BuiltInPaymentReasonIds.SELF_DRAWN_ON, -amount)
                    pay(payer, honba, -PREVIEW_HONBA_PER_PAYER)
                }
                pay(0, win, total)
                pay(0, honba, PREVIEW_HONBA_PER_PAYER * 3)
            }
            WinSettlementPreview.PAO -> {
                pay(1, RiichiPaymentReasonIds.DEAL_IN, -total / 2)
                pay(1, honba, -PREVIEW_HONBA_PER_PAYER * 3)
                pay(2, BuiltInPaymentReasonIds.PAO, -total / 2)
                pay(0, win, total)
                pay(0, honba, PREVIEW_HONBA_PER_PAYER * 3)
            }
            WinSettlementPreview.RON, WinSettlementPreview.YAKUMAN -> repeat(winnerCount) { winnerIndex ->
                pay(winnerCount, RiichiPaymentReasonIds.DEAL_IN, -total)
                pay(winnerCount, honba, -PREVIEW_HONBA_PER_PAYER * 3)
                pay(winnerIndex, win, total)
                pay(winnerIndex, honba, PREVIEW_HONBA_PER_PAYER * 3)
            }
        }
        pay(0, RiichiPaymentReasonIds.DEPOSITS, PREVIEW_DEPOSITS)
        return amounts.map { byReason -> byReason.map { (reasonId, amount) -> SettlementPaymentReason(reasonId, amount) } }
    }

    /**
     * 預覽分數的名次：分數較高者在前，同分時座位較前者在前。
     *
     * @param scores 依座位排列的分數。
     * @param seatIndex 要查的座位。
     * @return 從 1 起算的名次。
     */
    private fun previewRank(scores: List<Int>, seatIndex: Int): Int = 1 + scores.indices.count { other -> scores[other] > scores[seatIndex] || (scores[other] == scores[seatIndex] && other < seatIndex) }

    /** `win_settlement` 的固定測試情境。 */
    private enum class WinSettlementPreview {
        /** 一般榮和。 */
        RON,

        /** 一般自摸。 */
        TSUMO,

        /** 役滿榮和。 */
        YAKUMAN,

        /** 含包牌責任的役滿榮和。 */
        PAO,

        /** 流局滿貫。 */
        NAGASHI,
    }

    /**
     * 台灣麻將胡牌結算預覽的情境。
     *
     * @property argument 指令中的 literal。
     */
    private enum class TaiwanWinSettlementPreview(val argument: String) {
        /** 閒家自摸，附兩張花牌、常見台種，以及只算莊家那一份的連兩莊。 */
        TSUMO("tsumo"),

        /** 閒家胡莊家的牌，附兩張花牌、含八台以上項目的台種與莊家一台。 */
        RON("ron"),

        /** 閒家八仙過海：不攤牌，八張花牌，莊家一台只算莊家那一份。 */
        EIGHT_FLOWERS("eight_flowers"),

        /** 七搶一：不攤牌，自己的七張花與被搶的那張。 */
        SEVEN_FLOWERS("seven_flowers"),
    }

    /**
     * `win_settlement sichuan` 的固定測試情境。
     *
     * @property argument 指令引數。
     */
    private enum class SichuanWinSettlementPreview(val argument: String) {
        /** 自摸，三家各付一份，不列明細。 */
        TSUMO("tsumo"),

        /** 槓上炮，附呼叫轉移。 */
        RON("ron"),

        /** 血戰到底的中途胡牌面板：只列分數變化。 */
        CONTINUING("continuing"),

        /** 本局結束：先前的槓上炮只列贏家詳情，最後的自摸合計整局排行。 */
        ROUND_END("round_end"),
    }

    /** 演出預覽的子指令名稱、引數名稱與取樣設定。 */
    /**
     * 程序常駐的演出預覽指令子樹。執行時以 [commands] 取得指令來源所屬存檔的 [DebugPresentationCommand]；
     * 展示理由、階段、副露組數與中止流局原因的補全只用凍結的登記與固定值，沒有存檔時也可用。
     *
     * @property commands 執行時取得所屬存檔 debug 處理物件的查找。
     * @property showcaseRegistry 列舉可用的 showcase cue。
     * @property exhaustiveDrawReasonDisplayNameRegistry 列舉可用的中止流局原因 ID。
     * @property tilePreviewSupport 提供 `tile` 引數節點與牌面補全。
     */
    internal class Tree(
        private val commands: WorldCommands<DebugPresentationCommand>,
        private val showcaseRegistry: WinCelebrationShowcaseRegistry,
        private val exhaustiveDrawReasonDisplayNameRegistry: ExhaustiveDrawReasonDisplayNameRegistry,
        private val tilePreviewSupport: DebugTilePreviewSupport,
    ) {
        /**
         * 讓節點執行時以所屬存檔的 [DebugPresentationCommand] 執行 [body]。
         *
         * @param T 指令節點型別。
         * @param body 以處理物件與指令情境執行指令。
         * @return 接好執行器的原節點。
         */
        private fun <T : ArgumentBuilder<CommandSourceStack, T>> T.executesIn(body: DebugPresentationCommand.(CommandContext<CommandSourceStack>) -> Int): T = executes { context -> commands.execute(context.source) { it.body(context) } }

        /**
         * 加入可省略的 `tile` 引數，執行時以所屬存檔的 [DebugPresentationCommand] 執行 [body]。
         *
         * @param node 要擴充的指令節點。
         * @param body 以處理物件、來源與可空牌面執行指令。
         * @return 加入引數與執行回呼的原節點。
         */
        private fun tileArgumentIn(
            node: LiteralArgumentBuilder<CommandSourceStack>,
            body: DebugPresentationCommand.(CommandSourceStack, String?) -> Int,
        ): LiteralArgumentBuilder<CommandSourceStack> = tilePreviewSupport.withOptionalTileArgument(node) { source, tile ->
            commands.execute(source) { it.body(source, tile) }
        }

        /**
         * 建立 `win <tsumo|ron> [tile]`：完整重播胡牌慶祝演出。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildWinCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(WIN_SUBCOMMAND)
            .then(tileArgumentIn(literal(TSUMO_ARGUMENT)) { source, tileArg -> previewWin(source, isTsumo = true, tileArg) })
            .then(tileArgumentIn(literal(RON_ARGUMENT)) { source, tileArg -> previewWin(source, isTsumo = false, tileArg) })

        /**
         * 建立 `showcase`：單家、多家、指定 cue、單一 phase 與含副露的鞘翅煙火預覽。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildShowcaseCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(SHOWCASE_SUBCOMMAND)
            .then(
                literal(MELDS_ARGUMENT)
                    .executesIn { context -> previewMeldShowcase(context.source, listOf(MELD_SHOWCASE_CUE)) }
                    .then(
                        argument(WINNER_COUNT_ARGUMENT, IntegerArgumentType.integer(1, 3))
                            .executesIn { context ->
                                val count = IntegerArgumentType.getInteger(context, WINNER_COUNT_ARGUMENT)
                                previewMeldShowcase(context.source, List(count) { MELD_SHOWCASE_CUE })
                            }
                            .then(
                                argument(CUE_ARGUMENT, StringArgumentType.greedyString())
                                    .suggests(::suggestShowcaseCueList)
                                    .executesIn { context ->
                                        val count = IntegerArgumentType.getInteger(context, WINNER_COUNT_ARGUMENT)
                                        val supplied = StringArgumentType.getString(context, CUE_ARGUMENT).split(",").filter(String::isNotBlank)
                                        previewMeldShowcase(context.source, expandShowcaseCues(supplied, count, MELD_SHOWCASE_CUE))
                                    },
                            ),
                    ),
            )
            .then(
                withOptionalCueArgument(literal(TSUMO_ARGUMENT), allowMultiple = false) { source, cue ->
                    previewShowcase(source, isTsumo = true, listOf(cue ?: DEFAULT_SHOWCASE_CUE))
                },
            )
            .then(
                withOptionalCueArgument(literal(RON_ARGUMENT), allowMultiple = true) { source, cues ->
                    previewShowcase(source, isTsumo = false, (cues ?: DEFAULT_SHOWCASE_CUE).split(",").take(3))
                },
            )
            .then(
                literal(MULTI_RON_ARGUMENT).then(
                    argument(WINNER_COUNT_ARGUMENT, IntegerArgumentType.integer(2, 3))
                        .executesIn { context ->
                            val count = IntegerArgumentType.getInteger(context, WINNER_COUNT_ARGUMENT)
                            previewShowcase(context.source, isTsumo = false, List(count) { DEFAULT_SHOWCASE_CUE })
                        }
                        .then(
                            argument(CUE_ARGUMENT, StringArgumentType.greedyString())
                                .suggests(::suggestShowcaseCueList)
                                .executesIn { context ->
                                    val count = IntegerArgumentType.getInteger(context, WINNER_COUNT_ARGUMENT)
                                    val supplied = StringArgumentType.getString(context, CUE_ARGUMENT).split(",").filter(String::isNotBlank)
                                    val cues = expandShowcaseCues(supplied, count, DEFAULT_SHOWCASE_CUE)
                                    previewShowcase(context.source, isTsumo = false, cues)
                                },
                        ),
                ),
            )
            .then(
                literal(PHASE_ARGUMENT).then(
                    argument(PHASE_NAME_ARGUMENT, StringArgumentType.word())
                        .suggests(::suggestShowcasePhases)
                        .executesIn { context -> previewShowcasePhase(context.source, StringArgumentType.getString(context, PHASE_NAME_ARGUMENT), DEFAULT_SHOWCASE_CUE) }
                        .then(
                            argument(CUE_ARGUMENT, IdentifierArgument.id())
                                .suggests(::suggestSingleShowcaseCue)
                                .executesIn { context ->
                                    previewShowcasePhase(
                                        source = context.source,
                                        phase = StringArgumentType.getString(context, PHASE_NAME_ARGUMENT),
                                        cue = IdentifierArgument.getId(context, CUE_ARGUMENT).toString(),
                                    )
                                },
                        ),
                ),
            )

        /**
         * 建立 `exhaustive_draw_settlement`：`riichi` 底下日麻的一般、副露、九種九牌與分數變動預覽，`sichuan` 的川麻流局查叫，
         * 以及不分規則、依流局原因 ID 預覽的中止流局。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildExhaustiveDrawSettlementCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(EXHAUSTIVE_DRAW_SETTLEMENT_SUBCOMMAND)
            .then(buildRiichiExhaustiveDrawSettlementCommand())
            .then(literal(SICHUAN_ARGUMENT).executesIn { context -> previewSichuanExhaustiveDraw(context.source) })
            .then(
                literal(ABORTIVE_ARGUMENT).then(
                    argument(REASON_ARGUMENT, IdentifierArgument.id())
                        .suggests(::suggestAbortiveDrawReasons)
                        .executesIn { context ->
                            previewSettlement(context.source, IdentifierArgument.getId(context, REASON_ARGUMENT).toString(), 0)
                        },
                ),
            )

        /**
         * 建立 `exhaustive_draw_settlement riichi`：日麻的流局結算預覽，選項見 [RiichiExhaustiveDrawPreviewOptions]，例如
         * `riichi [tenpai=2,melds=1,score=9000]`；`riichi kyuushu` 另外預覽九種九牌。
         *
         * @return 日麻流局結算預覽的子指令節點。
         */
        private fun buildRiichiExhaustiveDrawSettlementCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(RIICHI_ARGUMENT)
            .executesIn { context -> previewRiichiExhaustiveDraw(context.source, RiichiExhaustiveDrawPreviewOptions.DEFAULT) }
            .then(literal(KYUUSHU_ARGUMENT).executesIn { context -> previewSettlement(context.source, RiichiExhaustiveDrawReason.KyuushuKyuuhai.id, 1, proof = true) })
            .then(
                debugOptionsArgument(OPTIONS_ARGUMENT, RiichiExhaustiveDrawPreviewOptions.SYNTAX).executes { context ->
                    // 選項有誤時在這裡丟出指令錯誤，不進入存檔的處理物件。
                    val options = RiichiExhaustiveDrawPreviewOptions.from(context, OPTIONS_ARGUMENT)
                    commands.execute(context.source) { it.previewRiichiExhaustiveDraw(context.source, options) }
                },
            )

        /**
         * 建立 `win_settlement`：`riichi` 底下日麻的自摸、榮和（可指定贏家數）、役滿、包牌役滿與流局滿貫，`taiwan` 底下
         * 台灣麻將的自摸、胡牌、八仙過海與七搶一，以及 `sichuan` 底下四川麻將的自摸、槓上炮與中途胡牌的結算預覽。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildWinSettlementCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(WIN_SETTLEMENT_SUBCOMMAND)
            .then(buildRiichiWinSettlementCommand())
            .then(
                TaiwanWinSettlementPreview.entries.fold(literal(TAIWAN_ARGUMENT)) { node, preview ->
                    node.then(literal(preview.argument).executesIn { context -> previewTaiwanWinSettlement(context.source, preview) })
                },
            )
            .then(
                SichuanWinSettlementPreview.entries.fold(literal(SICHUAN_ARGUMENT)) { node, preview ->
                    node.then(literal(preview.argument).executesIn { context -> previewSichuanWinSettlement(context.source, preview) })
                },
            )

        /**
         * 建立 `win_settlement riichi`：日麻的自摸、榮和、役滿、包牌役滿與流局滿貫結算預覽。
         *
         * @return 日麻胡牌結算預覽的子指令節點。
         */
        private fun buildRiichiWinSettlementCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(RIICHI_ARGUMENT)
            .then(literal(TSUMO_ARGUMENT).executesIn { context -> previewWinSettlement(context.source, WinSettlementPreview.TSUMO, 1) })
            .then(
                literal(RON_ARGUMENT)
                    .executesIn { context -> previewWinSettlement(context.source, WinSettlementPreview.RON, 1) }
                    .then(
                        argument(WINNER_COUNT_ARGUMENT, IntegerArgumentType.integer(1, 3)).executesIn { context ->
                            previewWinSettlement(
                                source = context.source,
                                preview = WinSettlementPreview.RON,
                                winnerCount = IntegerArgumentType.getInteger(context, WINNER_COUNT_ARGUMENT),
                            )
                        },
                    ),
            )
            .then(literal(YAKUMAN_ARGUMENT).executesIn { context -> previewWinSettlement(context.source, WinSettlementPreview.YAKUMAN, 1) })
            .then(literal(PAO_ARGUMENT).executesIn { context -> previewWinSettlement(context.source, WinSettlementPreview.PAO, 1) })
            .then(literal(NAGASHI_ARGUMENT).executesIn { context -> previewWinSettlement(context.source, WinSettlementPreview.NAGASHI, 1) })

        /**
         * 建立 `match_settlement`：終局排名揭曉預覽，可指定玩家數。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildMatchSettlementCommand(): LiteralArgumentBuilder<CommandSourceStack> = literal(MATCH_SETTLEMENT_SUBCOMMAND)
            .executesIn { context -> previewMatchSettlement(context.source, 4) }
            .then(
                argument(PLAYER_COUNT_ARGUMENT, IntegerArgumentType.integer(2, 4))
                    .executesIn { context ->
                        previewMatchSettlement(
                            source = context.source,
                            playerCount = IntegerArgumentType.getInteger(context, PLAYER_COUNT_ARGUMENT),
                        )
                    },
            )

        /**
         * 建立 `continuing_win`：讀取或設定本桌胡牌後本局繼續的覆寫模式。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildContinuingWinCommand(): LiteralArgumentBuilder<CommandSourceStack> = DebugWinRoundContinuationMode.entries.fold(
            initial = literal(CONTINUING_WIN_SUBCOMMAND)
                .executesIn { context -> reportContinuingWinMode(context.source) },
        ) { node, mode ->
            node.then(
                literal(mode.name.lowercase()).executesIn { context ->
                    setContinuingWinMode(context.source, mode)
                },
            )
        }

        /**
         * 建立 `win_showcase_override`：指定或清除本桌下一次胡牌演出的 cue。
         *
         * @return 已包含引數與執行處理的子指令節點，供上層指令註冊。
         */
        fun buildWinShowcaseOverrideCommand(): LiteralArgumentBuilder<CommandSourceStack> = withOptionalCueArgument(
            node = literal(WIN_SHOWCASE_OVERRIDE_SUBCOMMAND).then(
                literal(CLEAR_ARGUMENT).executesIn { context -> clearWinShowcaseOverride(context.source) },
            ),
            allowMultiple = false,
        ) { source, cue -> armWinShowcaseOverride(source, cue) }

        /**
         * 為演出指令加入可省略的展示理由引數。
         *
         * @param node 要擴充的指令節點。
         * @param allowMultiple 是否接受逗號分隔清單，否則要求單一識別碼。
         * @param onExecute 以這次存檔的處理物件、來源與可空引數執行指令的回呼。
         * @return 加入引數與執行回呼的原節點。
         */
        private fun withOptionalCueArgument(
            node: LiteralArgumentBuilder<CommandSourceStack>,
            allowMultiple: Boolean,
            onExecute: DebugPresentationCommand.(CommandSourceStack, String?) -> Int,
        ): LiteralArgumentBuilder<CommandSourceStack> {
            node.executes { ctx -> commands.execute(ctx.source) { it.onExecute(ctx.source, null) } }
            return if (allowMultiple) {
                node.then(
                    argument(CUE_ARGUMENT, StringArgumentType.greedyString())
                        .suggests(::suggestShowcaseCueList)
                        .executes { ctx -> commands.execute(ctx.source) { it.onExecute(ctx.source, StringArgumentType.getString(ctx, CUE_ARGUMENT)) } },
                )
            } else {
                node.then(
                    argument(CUE_ARGUMENT, IdentifierArgument.id())
                        .suggests(::suggestSingleShowcaseCue)
                        .executes { ctx ->
                            commands.execute(ctx.source) { it.onExecute(ctx.source, IdentifierArgument.getId(ctx, CUE_ARGUMENT).toString()) }
                        },
                )
            }
        }

        /**
         * 列出單一展示理由的 Tab 補全候選。
         *
         * @param context 指令情境，目前不參與候選篩選。
         * @param builder 接收補全候選的建構器。
         * @return 非同步補全結果。
         */
        private fun suggestSingleShowcaseCue(
            context: CommandContext<CommandSourceStack>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> = suggestShowcaseCues(context, builder, allowMultiple = false)

        /**
         * 補全逗號分隔展示理由清單的最後一段。
         *
         * @param context 指令情境，目前不參與候選篩選。
         * @param builder 接收補全候選的建構器。
         * @return 保留已輸入前綴的非同步補全結果。
         */
        private fun suggestShowcaseCueList(
            context: CommandContext<CommandSourceStack>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> = suggestShowcaseCues(context, builder, allowMultiple = true)

        /**
         * 從正式登錄表建立展示理由補全，不另維護識別碼清單。
         *
         * @param context 指令情境，目前不參與候選篩選。
         * @param builder 含未完成輸入的補全建構器。
         * @param allowMultiple 是否只補全逗號清單的最後一段。
         * @return 非同步補全結果。
         */
        private fun suggestShowcaseCues(
            context: CommandContext<CommandSourceStack>,
            builder: SuggestionsBuilder,
            allowMultiple: Boolean,
        ): CompletableFuture<Suggestions> {
            buildShowcaseCueSuggestions(builder.remaining, showcaseRegistry.cueKeys, allowMultiple).forEach(builder::suggest)
            return builder.buildFuture()
        }

        /**
         * 補全 TNT 演出時間線可跳轉的固定階段。
         *
         * @param context 指令情境，目前不參與候選篩選。
         * @param builder 含未完成階段名稱的補全建構器。
         * @return 非同步補全結果。
         */
        private fun suggestShowcasePhases(
            context: CommandContext<CommandSourceStack>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            SHOWCASE_PHASES.filter { it.startsWith(builder.remaining, ignoreCase = true) }.forEach(builder::suggest)
            return builder.buildFuture()
        }

        /**
         * 補全已登記的途中流局原因，排除另有入口的一般流局與九種九牌。
         *
         * @param context 指令情境，目前不參與候選篩選。
         * @param builder 含未完成原因識別碼的補全建構器。
         * @return 依識別碼排序的非同步補全結果。
         */
        private fun suggestAbortiveDrawReasons(
            context: CommandContext<CommandSourceStack>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            exhaustiveDrawReasonDisplayNameRegistry.reasonIds
                .asSequence()
                .filterNot { it in NON_ABORTIVE_DRAW_REASON_IDS }
                .filter { it.startsWith(builder.remaining, ignoreCase = true) }
                .sorted()
                .forEach(builder::suggest)
            return builder.buildFuture()
        }
    }

    private companion object {
        /** `win` 子指令 literal。 */
        const val WIN_SUBCOMMAND: String = "win"

        /** `showcase` 子指令 literal。 */
        const val SHOWCASE_SUBCOMMAND: String = "showcase"

        /** `showcase multi_ron` literal。 */
        const val MULTI_RON_ARGUMENT: String = "multi_ron"

        /** 贏家數量引數名稱。 */
        const val WINNER_COUNT_ARGUMENT: String = "winner_count"

        /** showcase cue 引數名稱。 */
        const val CUE_ARGUMENT: String = "cue"

        /** `showcase phase` literal。 */
        const val PHASE_ARGUMENT: String = "phase"

        /** showcase phase 名稱引數。 */
        const val PHASE_NAME_ARGUMENT: String = "phase_name"

        /** 省略 cue 時使用的預設演出。 */
        val DEFAULT_SHOWCASE_CUE: String = RiichiWinCelebrationCueIds.yakuman(RiichiYakuType.KokushiMusou)

        /** `showcase melds` 省略 cue 時使用的演出。 */
        val MELD_SHOWCASE_CUE: String = RiichiWinCelebrationCueIds.yakuman(RiichiYakuType.Suukantsu)

        /** `showcase melds` 的單騎待牌，也是和牌張。 */
        const val MELD_SHOWCASE_WAIT_ASSET: String = "north"

        /** 自摸 literal。 */
        const val TSUMO_ARGUMENT: String = "tsumo"

        /** 榮和 literal。 */
        const val RON_ARGUMENT: String = "ron"

        /** `continuing_win` 子指令 literal。 */
        const val CONTINUING_WIN_SUBCOMMAND: String = "continuing_win"

        /** `win_showcase_override` 子指令 literal。 */
        const val WIN_SHOWCASE_OVERRIDE_SUBCOMMAND: String = "win_showcase_override"

        /** 清除覆寫的 literal。 */
        const val CLEAR_ARGUMENT: String = "clear"

        /** 中途流局預覽不列出的流局原因：一般荒牌流局，以及由玩家宣告、另有預覽方式的九種九牌。 */
        val NON_ABORTIVE_DRAW_REASON_IDS: Set<String> = setOf(
            RiichiExhaustiveDrawReason.Normal.id,
            RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
            TaiwanExhaustiveDrawReason.Normal.id,
        )

        const val EXHAUSTIVE_DRAW_SETTLEMENT_SUBCOMMAND: String = "exhaustive_draw_settlement"

        /** `win_settlement` 子指令 literal。 */
        const val WIN_SETTLEMENT_SUBCOMMAND: String = "win_settlement"

        /** `match_settlement` 子指令 literal。 */
        const val MATCH_SETTLEMENT_SUBCOMMAND: String = "match_settlement"

        /** 一般和牌預覽顯示的符數。 */
        const val PREVIEW_FU: Int = 30

        /** 和牌預覽開始時各座位的分數。場上另有一根供託。 */
        val PREVIEW_SCORES_BEFORE: List<Int> = listOf(25_000, 30_000, 22_000, 22_000)

        /** 流局滿貫預覽各座位的分數變化：座位 0 是子家，座位 3 是莊家。 */
        val PREVIEW_NAGASHI_DELTAS: List<Int> = listOf(8_000, -2_000, -2_000, -4_000)

        /** 和牌預覽一本場時每位付款者多付的點數。 */
        const val PREVIEW_HONBA_PER_PAYER: Int = 100

        /** 和牌預覽場上供託的點數。 */
        const val PREVIEW_DEPOSITS: Int = 1_000

        /** 役滿預覽顯示的役滿合計倍數。 */
        const val PREVIEW_YAKUMAN_MULTIPLIER: Int = 3

        /** 副露布局預覽 literal。 */
        const val MELDS_ARGUMENT: String = "melds"

        /** 九種九牌流局 literal。 */
        const val KYUUSHU_ARGUMENT: String = "kyuushu"

        /** 役滿結算 literal。 */
        const val YAKUMAN_ARGUMENT: String = "yakuman"

        /** 流局滿貫結算 literal。 */
        const val NAGASHI_ARGUMENT: String = "nagashi"

        /** 台灣麻將預覽分類 literal。 */
        const val TAIWAN_ARGUMENT: String = "taiwan"

        /** 日本麻將預覽分類 literal。 */
        const val RIICHI_ARGUMENT: String = "riichi"

        /** 四川麻將預覽分類 literal。 */
        const val SICHUAN_ARGUMENT: String = "sichuan"

        /** 台灣麻將一般胡牌預覽的立牌張數。 */
        const val TAIWAN_PREVIEW_HAND_SIZE: Int = 16

        /** 台灣麻將結算預覽的贏家得分。 */
        const val TAIWAN_PREVIEW_SCORE: Int = 340

        /** 四川胡牌預覽贏家的清一色筒子手牌，只供版面測試。 */
        val SICHUAN_PREVIEW_HAND: List<String> = listOf("p1", "p1", "p1", "p3", "p3", "p3", "p5", "p5", "p5", "p7", "p7", "p7", "p9")

        /** 四川胡牌預覽的和牌。 */
        const val SICHUAN_PREVIEW_WINNING_TILE: String = "p9"

        /** 四川胡牌預覽開始時各座位的分數。 */
        val SICHUAN_PREVIEW_SCORES_BEFORE: List<Int> = listOf(8, 12, 6, 10)

        /** 四川槓上炮預覽中以呼叫轉移轉給贏家的槓錢。 */
        const val SICHUAN_PREVIEW_KAN_MONEY: Int = 2

        /** 包牌役滿結算預覽 literal。 */
        const val PAO_ARGUMENT: String = "pao"

        /** 中止流局 literal。 */
        const val ABORTIVE_ARGUMENT: String = "abortive"

        /** 玩家人數引數名稱。 */
        const val PLAYER_COUNT_ARGUMENT: String = "player_count"

        /** 流局原因 ID 引數名稱。 */
        const val REASON_ARGUMENT: String = "reason"

        /** 可單獨重播的 showcase 階段名稱。 */
        val SHOWCASE_PHASES: List<String> = listOf("launch", "orbit", "place", "ignite", "explode", "reveal")

        /** 結算預覽中每位玩家的固定聽牌張。 */
        val DEFAULT_WAITING_TILE_ASSETS: List<String> = listOf("m1", "m4", "m7")

        /** 九種九牌流局預覽使用的固定手牌。 */
        val KYUUSHU_PREVIEW_ASSETS: List<String> = listOf(
            "m1", "m9", "p1", "p9", "s1", "s9", "east", "south", "west", "north", "red_dragon", "green_dragon", "white_dragon", "m1",
        )

        /** `[名稱=值,...]` 選項的引數名稱。 */
        const val OPTIONS_ARGUMENT: String = "options"

        /** 副露布局預覽至少保留的暗手張數。 */
        const val MIN_DEBUG_CONCEALED_HAND_SIZE: Int = 1

        /** Brigadier 成功回傳值。 */
        const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}

/**
 * 將 debug 指令提供的 cue 展開成指定贏家數量。單一 cue 套用至所有贏家，多個 cue 則依序對應，
 * 未提供的尾端位置使用 [defaultCue]。
 *
 * @param supplied 指令提供的展示理由清單。
 * @param winnerCount 要產生的贏家數，須為非負值。
 * @param defaultCue 未提供展示理由時的替代值。
 * @return 長度等於贏家數的展示理由清單。多餘輸入忽略。
 * @throws IllegalArgumentException 贏家數為負值時拋出。
 */
internal fun expandShowcaseCues(
    supplied: List<String>,
    winnerCount: Int,
    defaultCue: String,
): List<String> = when (supplied.size) {
    0 -> List(winnerCount) { defaultCue }
    1 -> List(winnerCount) { supplied.single() }
    else -> List(winnerCount) { index -> supplied.getOrNull(index) ?: defaultCue }
}

/**
 * 依目前輸入內容建立完整 showcase cue key 候選。逗號清單只替換最後一段。
 *
 * @param remaining 尚未完成的引數文字。
 * @param cueKeys 可供選擇的展示理由識別碼。
 * @param allowMultiple 是否接受逗號分隔清單。
 * @return 不區分大小寫比對前綴後，依識別碼排序的完整補全候選。
 */
internal fun buildShowcaseCueSuggestions(
    remaining: String,
    cueKeys: Set<String>,
    allowMultiple: Boolean,
): List<String> {
    val separatorIndex = if (allowMultiple) remaining.lastIndexOf(',') else -1
    val completedPrefix = remaining.takeIf { separatorIndex >= 0 }?.substring(0, separatorIndex + 1).orEmpty()
    val currentToken = remaining.substring(separatorIndex + 1)
    return cueKeys
        .asSequence()
        .filter { candidate -> candidate.startsWith(currentToken, ignoreCase = true) }
        .sorted()
        .map { candidate -> completedPrefix + candidate }
        .toList()
}

/**
 * 流局結算預覽中一位玩家的指定結果。
 *
 * @property previousScore 結算前的分數。
 * @property statusId 狀態識別碼。沒有狀態時為 null。
 * @property paymentReasons 依序列出的收付原因與金額，合計就是這位玩家的分數變動。
 */
private data class PreviewSeatResult(val previousScore: Int, val statusId: String?, val paymentReasons: List<SettlementPaymentReason>)

/** 川麻流局結算預覽的示意結果：依序為聽牌、花豬、沒聽牌與已和牌的玩家。 */
private val SICHUAN_PREVIEW_SEAT_RESULTS: List<PreviewSeatResult> = listOf(
    PreviewSeatResult(
        previousScore = 6,
        statusId = BuiltInExhaustiveDrawSettlementStatusIds.TENPAI,
        paymentReasons = listOf(
            SettlementPaymentReason(SichuanSettlementIds.FLOWER_PIG_CHECK, 8),
            SettlementPaymentReason(SichuanSettlementIds.NOT_READY_CHECK, 1),
            SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, 2),
        ),
    ),
    PreviewSeatResult(
        previousScore = 4,
        statusId = SichuanSettlementIds.FLOWER_PIG,
        paymentReasons = listOf(
            SettlementPaymentReason(SichuanSettlementIds.FLOWER_PIG_CHECK, -16),
            SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, 2),
        ),
    ),
    PreviewSeatResult(
        previousScore = 2,
        statusId = BuiltInExhaustiveDrawSettlementStatusIds.NOTEN,
        paymentReasons = listOf(
            SettlementPaymentReason(SichuanSettlementIds.FLOWER_PIG_CHECK, 8),
            SettlementPaymentReason(SichuanSettlementIds.NOT_READY_CHECK, -1),
            SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, -6),
        ),
    ),
    PreviewSeatResult(
        previousScore = 12,
        statusId = null,
        paymentReasons = listOf(element = SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, 2)),
    ),
)
