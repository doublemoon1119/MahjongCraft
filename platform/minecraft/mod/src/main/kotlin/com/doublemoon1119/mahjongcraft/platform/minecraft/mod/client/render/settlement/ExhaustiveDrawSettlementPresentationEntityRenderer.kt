package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInExhaustiveDrawSettlementStatusIds
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownFocus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ScoreRankingAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.exhaustiveDrawSettlementStatusTranslationKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.culling.Frustum
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.inventory.InventoryMenu
import java.util.WeakHashMap
import kotlin.uuid.Uuid as KotlinUuid

/**
 * 統一流局結算的 client-only billboard 排行榜。
 *
 * @param context Minecraft entity renderer 共用資源。
 * @property reasonDisplayNames 流局原因的本地化顯示名稱。
 * @property portraitRenderer 共用真人／AI 頭像 renderer。
 * @property tileFaceRenderer 共用牌面 renderer。
 * @property playerNames 共用玩家顯示名稱解析器。
 * @property configStore 控制流局結算呈現可見性的客戶端設定。
 * @property tileAppearanceResolver 依桌子目前公開規則解析牌組外觀。
 * @property indicatorTexts 規則自訂的玩家結算狀態與收付原因的文字與顏色。
 * @property continueClicks 處理點擊空白處換頁。
 */
class ExhaustiveDrawSettlementPresentationEntityRenderer(
    context: EntityRendererProvider.Context,
    private val reasonDisplayNames: ExhaustiveDrawReasonDisplayNameRegistry,
    private val portraitRenderer: PlayerPortraitRenderer,
    private val tileFaceRenderer: MahjongTileFaceRenderer,
    private val playerNames: ClientPlayerDisplayNameResolver,
    private val configStore: MahjongClientConfigStore,
    private val tileAppearanceResolver: ClientTileAppearanceResolver,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val continueClicks: SettlementContinueClicks,
) : EntityRenderer<ExhaustiveDrawSettlementPresentationEntity>(context) {
    private val logger = mahjongCraftLogger(ExhaustiveDrawSettlementPresentationEntityRenderer::class)

    private val textRenderer = context.font
    private val warnedUnknownReasonIds = mutableSetOf<String>()

    /** 每個面板目前展開明細的玩家。面板消失後跟著回收。 */
    private val breakdownFocuses = WeakHashMap<ExhaustiveDrawSettlementPresentationEntity, SettlementBreakdownFocus<String>>()

    /** 目前這次 [render] 呼叫所屬的桌子 ID，[resolvePlayerName] 解析名稱時查詢用。每次 render 開頭重設。 */
    private var currentTableId: KotlinUuid? = null

    /** 面板固定在畫面上時，不管牌桌是否在畫面中都要繪製。 */
    override fun shouldRender(entity: ExhaustiveDrawSettlementPresentationEntity, frustum: Frustum, x: Double, y: Double, z: Double): Boolean = SettlementPanelPlacement.followsScreen(entity.managedTableId) ||
        super.shouldRender(entity, frustum, x, y, z)

    override fun render(
        entity: ExhaustiveDrawSettlementPresentationEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!entity.displayConfirmed) return
        // 滑鼠模式中結算面板是畫面的一部分，一律顯示。
        if (!configStore.current.presentationVisibility.drawSettlementEnabled && !SettlementPanelPlacement.followsScreen(entity.managedTableId)) return
        currentTableId = entity.managedTableId
        val appearance = tileAppearanceResolver.resolve(entity.managedTableId)
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val elapsed = entity.elapsedTicks(tickDelta)
        val duration = (entity.endGameTime - entity.startGameTime).toDouble()
        if (elapsed !in 0.0..duration) return
        val hasInformationPhase = entity.hasInformationPhase
        val informationAlpha = if (hasInformationPhase) WorldPanelRenderer.phaseAlpha(elapsed, ExhaustiveDrawSettlementPresentationEntity.INFORMATION_FADE_IN_TICK.toDouble(), 40.0, INFORMATION_FADE_OUT_START, 100.0) else 0f
        // 有收付明細時，排行榜多留時間讓每位有明細的玩家輪流展開。
        val turnOrder = ExhaustiveDrawSettlementPresentationEntity.breakdownTurnOrder(entity.players)
        val extraTicks = SettlementBreakdownTiming.extraTicks(turnOrder.map { it.second }).toDouble()
        val rankingAlpha = if (hasInformationPhase) {
            WorldPanelRenderer.phaseAlpha(elapsed, 100.0, RANKING_FADE_IN_END, 220.0 + extraTicks, 240.0 + extraTicks)
        } else {
            WorldPanelRenderer.phaseAlpha(elapsed, 40.0, 50.0, 160.0 + extraTicks, 180.0 + extraTicks)
        }
        // 換頁時面板淡出淡入，後面的牌桌維持調暗。
        val backdropAlpha = if (hasInformationPhase) WorldPanelRenderer.phaseAlpha(elapsed, 30.0, 40.0, 220.0 + extraTicks, 240.0 + extraTicks) else rankingAlpha
        val settledTick = ExhaustiveDrawSettlementPresentationEntity.rankingSettledSoundTick(hasInformationPhase).toDouble()
        val panelAlpha = maxOf(informationAlpha, rankingAlpha)
        if (maxOf(panelAlpha, backdropAlpha) <= 0f) return
        val scoreAnimationStart = if (hasInformationPhase) 130.0 else 70.0
        val scoreProgress = ((elapsed - scoreAnimationStart) / 40.0).coerceIn(0.0, 1.0)
        val rankingPresentation = ScoreRankingPresentation(entity.players.map { player -> player.toScoreRankingPlayer() })
        val scoreRows = ScoreRankingAnimation.rows(rankingPresentation, scoreProgress)
        val liveRanks = ScoreRankingAnimation.liveRanks(scoreRows)
        val snapshotsById = entity.players.associateBy { parseCanonicalUuid(it.playerId) }
        val animatedRows = scoreRows.sortedBy { it.player.previousRank }.mapIndexed { rowIndex, row ->
            AnimatedRow(
                player = snapshotsById.getValue(row.player.playerId),
                revealIndex = rowIndex,
                score = row.score,
                delta = row.delta,
                position = row.position,
            )
        }
        val informationPlayers = informationPlayers(entity.players)
        val continueOffered = continueClicks.isOffered(entity.managedTableId)
        val informationLayout = measureInformationLayout(informationPlayers, continueOffered)
        // 排名列下方的明細區一次顯示一位玩家，排行頁的大小整段不變。聽牌頁與排行頁的背景各照自己的內容決定大小，
        // 換頁的淡出淡入期間平順過渡；會碰到桌面時整個面板墊高。
        val maxLineCount = turnOrder.maxOfOrNull { it.second } ?: 0
        // 固定在畫面上時兩頁一樣寬，換頁時左右邊緣不動。
        val screenShare = SettlementPanelPlacement.screenShareOf(entity.managedTableId)
        val rankingLayout = measureLayout(
            reasonId = entity.reasonId,
            players = entity.players,
            maxLineCount = maxLineCount,
            continueOffered = continueOffered,
            minPanelHalfWidth = if (hasInformationPhase) informationLayout.panelHalfWidth * screenShare else 0f,
            screenShare = screenShare,
        )
        val rankingShare = if (hasInformationPhase) {
            val linear = ((elapsed - INFORMATION_FADE_OUT_START) / (RANKING_FADE_IN_END - INFORMATION_FADE_OUT_START)).coerceIn(0.0, 1.0).toFloat()
            linear * linear * (3f - 2f * linear)
        } else {
            1f
        }
        val sharedPanelHalfWidth = Mth.lerp(
            if (hasInformationPhase) screenShare else 0f,
            Mth.lerp(rankingShare, informationLayout.panelHalfWidth, rankingLayout.panelHalfWidth),
            maxOf(informationLayout.panelHalfWidth, rankingLayout.panelHalfWidth),
        )
        val sharedPanelBottom = informationLayout.panelBottom + (rankingLayout.panelBottom - informationLayout.panelBottom) * rankingShare
        val raise = SettlementPanelLift.raise(sharedPanelBottom, ExhaustiveDrawSettlementPresentationEntity.STAGE_HEIGHT_ABOVE_TABLE + PANEL_ORIGIN_HEIGHT, TEXT_SCALE)
        val areaTop = FIRST_ROW_Y + entity.players.size * ROW_HEIGHT + SettlementPaymentBreakdown.AREA_GAP
        val focus = breakdownFocuses.getOrPut(entity) { SettlementBreakdownFocus() }
        val position = entity.getPosition(tickDelta)
        val placement = SettlementPanelPlacement.of(
            dispatcher = entityRenderDispatcher,
            worldOrigin = position.add(0.0, PANEL_ORIGIN_HEIGHT, 0.0),
            worldScale = TEXT_SCALE,
            tableId = entity.managedTableId,
            bounds = SettlementPanelPlacement.Bounds(halfWidth = sharedPanelHalfWidth, top = PANEL_TOP - raise, bottom = sharedPanelBottom - raise),
        )
        val aim = SettlementPanelGaze.aim(camera = entityRenderDispatcher.camera, tableId = entity.managedTableId, placement = placement, raise = raise)
        val lookPoint = aim.look
        val inspecting = SettlementPanelGaze.inspecting()
        val gazePoint = lookPoint.takeIf { inspecting }
        val rowAreas = animatedRows.map { row ->
            val top = FIRST_ROW_Y + rowTop(row, animatedRows) - ROW_HIT_TOP_MARGIN
            Triple(row.player.playerId, top, top + ROW_HEIGHT)
        }
        // 聽牌頁還沒有排行可以點，只有一位玩家有明細時也沒有別人可以查看，這時點在哪裡都算空白處。
        val selectable = rankingAlpha > 0f && SettlementInspectHint.isOffered(turnOrder.map { it.second })
        val clickedRow = SettlementPanelGaze.rowAt(aim.clicked, sharedPanelHalfWidth, rowAreas).takeIf { selectable }
        focus.click(count = aim.clickCount, target = clickedRow, turnOrder = turnOrder)
        val prompt = continueClicks.update(entity, elapsed, onPlayer = turnOrder.any { it.first == clickedRow && it.second > 0 })
        val inspectable = selectable &&
            !inspecting &&
            focus.pinned == null &&
            SettlementPanelGaze.within(lookPoint, sharedPanelHalfWidth, PANEL_TOP, sharedPanelBottom)
        val gazed = SettlementPanelGaze.rowAt(point = gazePoint, panelHalfWidth = sharedPanelHalfWidth, rows = rowAreas)
        // 名稱太長被截短時，游標移上去顯示全文，期間停在同一位玩家。
        val cutLabel = focus.shownAt(elapsed)?.takeIf { rankingAlpha > 0f }?.let { shown ->
            val reasons = entity.players.firstOrNull { it.playerId == shown }?.paymentReasons.orEmpty()
            SettlementPaymentBreakdown.hoveredCutLabel(textRenderer, SettlementPaymentBreakdown.lines(reasons, indicatorTexts), rankingLayout.breakdown, lookPoint, areaTop)
        }
        cutLabel?.let(MouseModeHook::showTooltip)
        val levels = focus.update(
            elapsed = elapsed,
            settledTick = settledTick,
            turnOrder = turnOrder,
            gazed = gazed,
            holding = cutLabel != null || SettlementPanelGaze.within(gazePoint, sharedPanelHalfWidth, areaTop - SettlementPaymentBreakdown.AREA_GAP / 2f, rankingLayout.panelBottom),
        )

        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            // 面板在世界畫完後才畫，期間其他實體可能已改過目前的桌子，畫之前重新指定。
            currentTableId = entity.managedTableId
            placement.drawBackdrop(panelMatrices, position, backdropAlpha, panelConsumers)
            // 換頁的瞬間兩頁都看不見，只留下調暗的牌桌。
            if (panelAlpha <= 0f) return@draw
            panelMatrices.pushPose()
            placement.apply(panelMatrices, position)
            panelMatrices.translate(0f, -raise, 0f)
            renderPanel(sharedPanelHalfWidth, sharedPanelBottom, panelAlpha, placement.screenShare, panelMatrices, panelConsumers)
            renderTitle(entity, panelAlpha, panelMatrices, panelConsumers)
            informationPlayers.forEachIndexed { index, player ->
                val rowProgress = informationRowRevealProgress(elapsed, index)
                val rowAlpha = informationAlpha * rowProgress
                if (rowAlpha > 0f) {
                    drawInformationRow(
                        player = player,
                        reasonId = entity.reasonId,
                        layout = informationLayout,
                        y = FIRST_ROW_Y + index * INFORMATION_ROW_HEIGHT - (1f - rowProgress) * INFORMATION_ROW_REVEAL_OFFSET,
                        alpha = rowAlpha,
                        matrices = panelMatrices,
                        vertexConsumers = panelConsumers,
                        appearance = appearance,
                    )
                }
            }
            val settledPlayers = entity.settledPlayers()
            animatedRows.forEach { row ->
                val player = row.player
                val rowProgress = rowRevealProgress(elapsed, row.revealIndex, hasInformationPhase)
                if (rowProgress <= 0f) return@forEach
                val targetY = FIRST_ROW_Y + rowTop(row, animatedRows)
                val settledEffect = SettlementRankingSettledEffect.resolve(
                    elapsed = elapsed,
                    settledTick = settledTick,
                    rankChanged = player in settledPlayers,
                )
                drawRow(
                    player = player,
                    reasonId = entity.reasonId,
                    displayedRank = liveRanks.getValue(parseCanonicalUuid(player.playerId)),
                    layout = rankingLayout,
                    score = row.score,
                    delta = row.delta,
                    y = targetY - (1f - rowProgress) * ROW_REVEAL_OFFSET,
                    alpha = rankingAlpha * rowProgress,
                    focusLevel = levels[player.playerId] ?: 0f,
                    settledEffect = settledEffect,
                    matrices = panelMatrices,
                    vertexConsumers = panelConsumers,
                )
            }
            if (maxLineCount > 0) {
                val lastRowRevealedTick = ExhaustiveDrawSettlementPresentationEntity.rowRevealTick(entity.players.size - 1, hasInformationPhase) + ROW_REVEAL_DURATION
                SettlementRankingHighlightRenderer.renderDivider(
                    panelHalfWidth = sharedPanelHalfWidth,
                    y = areaTop - SettlementPaymentBreakdown.AREA_GAP / 2f,
                    alpha = rankingAlpha,
                    matrices = panelMatrices,
                    consumers = panelConsumers,
                    progress = SettlementRankingHighlightRenderer.dividerProgress(elapsed, lastRowRevealedTick),
                )
            }
            levels.forEach { (playerId, level) ->
                val areaAlpha = rankingAlpha * SettlementPaymentBreakdown.areaAlpha(level)
                val player = entity.players.firstOrNull { it.playerId == playerId }
                if (areaAlpha > 0f && player != null) drawBreakdownArea(player, rankingLayout, areaTop, areaAlpha, panelMatrices, panelConsumers)
            }
            focus.indicator?.let { SettlementRankingHighlightRenderer.renderIndicator(it, rankingLayout.deltaRightX, areaTop, rankingAlpha, panelMatrices, panelConsumers) }
            SettlementInspectHint.render(textRenderer, SettlementInspectHint.text(inspectable, prompt), sharedPanelHalfWidth, sharedPanelBottom, panelAlpha, panelMatrices, panelConsumers)
            panelMatrices.popPose()
        }
    }

    /**
     * 繪製排行榜與公開資訊共用的半透明背景。
     *
     * @param panelHalfWidth 面板半寬。
     * @param panelBottom 面板下界。
     * @param alpha 背景透明度基準。
     * @param screenShare 面板固定在畫面上的程度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun renderPanel(
        panelHalfWidth: Float,
        panelBottom: Float,
        alpha: Float,
        screenShare: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        SettlementPanelBackground.draw(
            left = -panelHalfWidth,
            top = PANEL_TOP,
            right = panelHalfWidth,
            bottom = panelBottom,
            worldArgb = WorldPanelRenderer.withAlpha(0x000000, PANEL_ALPHA),
            alpha = alpha,
            screenShare = screenShare,
            z = PANEL_Z,
            matrices = matrices,
            consumers = vertexConsumers,
        )
    }

    /**
     * 繪製標題：流局原因，有人胡牌後才摸完牌牆時為本局結束。
     *
     * @param entity 流局結算舞台。
     * @param alpha 文字透明度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun renderTitle(entity: ExhaustiveDrawSettlementPresentationEntity, alpha: Float, matrices: PoseStack, vertexConsumers: MultiBufferSource) {
        matrices.pushPose()
        matrices.translate(0f, TITLE_Y, 0f)
        matrices.scale(TITLE_SCALE, TITLE_SCALE, 1f)
        val title = if (entity.afterWins) Component.translatable(MinecraftMessageKeys.ROUND_ENDED_TITLE) else reasonText(entity.reasonId)
        drawText(title.copy().withStyle(ChatFormatting.GOLD), 0f, 0f, Alignment.CENTER, withAlpha(0xFFD37A, alpha), matrices, vertexConsumers)
        matrices.popPose()
    }

    /**
     * 繪製單一排名列及結算動態效果。
     *
     * @param player 保存的玩家結算資料。
     * @param reasonId 流局原因的完整識別碼。
     * @param displayedRank 動畫期間顯示的即時名次。
     * @param layout 排名欄位幾何。
     * @param score 動畫期間顯示的分數。
     * @param delta 動畫期間顯示的分數變化。
     * @param y 此列目前的垂直位置。
     * @param alpha 此列透明度。
     * @param focusLevel 這位玩家在明細區的顯示程度，用來標示這一行。
     * @param settledEffect 名次結算動畫狀態。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun drawRow(
        player: ExhaustiveDrawSettlementPlayerSnapshot,
        reasonId: String,
        displayedRank: Int,
        layout: TableLayout,
        score: Int,
        delta: Long,
        y: Float,
        alpha: Float,
        focusLevel: Float,
        settledEffect: SettlementRankingSettledEffect.State,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        SettlementRankingHighlightRenderer.renderFocus(layout.panelHalfWidth, y, alpha * focusLevel, matrices, vertexConsumers)
        SettlementRankingHighlightRenderer.render(
            panelHalfWidth = layout.panelHalfWidth,
            y = y,
            alpha = alpha,
            effect = settledEffect,
            matrices = matrices,
            consumers = vertexConsumers,
        )
        matrices.pushPose()
        matrices.translate(0f, y, 0f)
        matrices.scale(settledEffect.rowScale, settledEffect.rowScale, 1f)
        matrices.pushPose()
        matrices.translate(layout.rankRightX, 0f, 0f)
        matrices.scale(settledEffect.rankScale, settledEffect.rankScale, 1f)
        drawText(
            text = Component.literal(displayedRank.toString()),
            anchorX = 0f,
            y = 0f,
            alignment = Alignment.RIGHT,
            color = withAlpha(SettlementRankingHighlightRenderer.mixRgb(0xFFD86A, 0xFFFFFF, settledEffect.rankWhiteness), alpha),
            matrices = matrices,
            vertexConsumers = vertexConsumers,
        )
        matrices.popPose()
        renderPortrait(player, layout.faceLeftX, WorldPanelRenderer.iconTopCenteredOnText(0f, FACE_SIZE), alpha, matrices, vertexConsumers)
        drawText(Component.literal(fitPlayerName(resolvePlayerName(player))), layout.nameLeftX, 0f, Alignment.LEFT, withAlpha(0xFFFFFF, alpha), matrices, vertexConsumers)
        settlementStatusText(reasonId, player)?.let { statusText ->
            drawText(statusText, layout.statusCenterX, 0f, Alignment.CENTER, withAlpha(0xFFE08A, alpha), matrices, vertexConsumers)
        }
        drawText(Component.literal(score.toString()), layout.scoreRightX, 0f, Alignment.RIGHT, withAlpha(0xFFF3C4, alpha), matrices, vertexConsumers)
        SettlementPaymentBreakdown.drawTotalDelta(textRenderer, delta, layout.deltaRightX, alpha, matrices, vertexConsumers)
        matrices.popPose()
    }

    /**
     * 在明細區繪製一位玩家的收付：開頭是頭像與名稱，下方逐項條列。
     *
     * @param player 玩家結算資料。
     * @param layout 排名面板欄位。
     * @param top 明細區上緣。
     * @param alpha 不透明度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun drawBreakdownArea(
        player: ExhaustiveDrawSettlementPlayerSnapshot,
        layout: TableLayout,
        top: Float,
        alpha: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        matrices.pushPose()
        matrices.translate(0f, top, 0f)
        renderPortrait(player, layout.areaFaceLeftX, WorldPanelRenderer.iconTopCenteredOnText(0f, FACE_SIZE), alpha, matrices, vertexConsumers)
        drawText(Component.literal(fitPlayerName(resolvePlayerName(player))), layout.areaNameLeftX, 0f, Alignment.LEFT, withAlpha(AREA_NAME_RGB, alpha), matrices, vertexConsumers)
        SettlementPaymentBreakdown.drawLines(
            font = textRenderer,
            lines = SettlementPaymentBreakdown.lines(player.paymentReasons, indicatorTexts),
            nameLeftX = layout.areaNameLeftX,
            columns = layout.breakdown,
            alpha = alpha,
            matrices = matrices,
            consumers = vertexConsumers,
        )
        matrices.popPose()
    }

    /**
     * 繪製第一階段公開資訊列：玩家身分、狀態與全部等待牌使用固定欄位對齊。
     *
     * @param player 玩家結算資料。
     * @param reasonId 流局原因的完整識別碼。
     * @param layout 公開資訊列欄位幾何。
     * @param y 此列垂直位置。
     * @param alpha 此列透明度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     * @param appearance 規則的牌組外觀，決定牌體與未知牌面材質。
     */
    private fun drawInformationRow(
        player: ExhaustiveDrawSettlementPlayerSnapshot,
        reasonId: String,
        layout: InformationLayout,
        y: Float,
        alpha: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        renderPortrait(player, layout.faceLeftX, WorldPanelRenderer.iconTopCenteredOnText(y, FACE_SIZE), alpha, matrices, vertexConsumers)
        drawText(
            text = Component.literal(fitPlayerName(resolvePlayerName(player))),
            anchorX = layout.nameLeftX,
            y = y,
            alignment = Alignment.LEFT,
            color = withAlpha(0xFFFFFF, alpha),
            matrices = matrices,
            vertexConsumers = vertexConsumers,
        )
        settlementStatusText(reasonId, player)?.let { status ->
            drawText(status, layout.statusLeftX, y, Alignment.LEFT, withAlpha(0xFFE08A, alpha), matrices, vertexConsumers)
        }
        var tileCenterX = layout.waitingTilesLeftX + WAIT_TILE_WIDTH / 2f
        player.waitingTileAssetKeys.forEach { assetKey ->
            renderTileFace(
                assetKey = assetKey,
                centerX = tileCenterX,
                centerY = y + WorldPanelRenderer.VISIBLE_TEXT_HEIGHT / 2f,
                width = WAIT_TILE_WIDTH,
                height = WAIT_TILE_HEIGHT,
                alpha = alpha,
                matrices = matrices,
                vertexConsumers = vertexConsumers,
                appearance = appearance,
            )
            tileCenterX += WAIT_TILE_WIDTH + WAIT_TILE_GAP
        }
    }

    /**
     * 交由共用 renderer 解析第三方來源與真人／AI fallback。
     *
     * @param player 玩家結算資料。
     * @param x 頭像左界。
     * @param y 頭像上界。
     * @param alpha 頭像透明度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun renderPortrait(
        player: ExhaustiveDrawSettlementPlayerSnapshot,
        x: Float,
        y: Float,
        alpha: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) = portraitRenderer.render(
        playerId = parseCanonicalUuid(player.playerId),
        isAi = player.isAi,
        x = x,
        y = y,
        size = FACE_SIZE,
        alpha = alpha,
        z = FACE_Z,
        matrices = matrices,
        consumers = vertexConsumers,
    )

    /**
     * 直接將既有麻將牌正面材質繪製成指定尺寸的 quad，避免 ItemRenderer 的 HEAD transform 再次縮小
     * 結算 UI。找不到第三方材質時安全退回 unknown 牌面。
     *
     * @param assetKey 牌面素材識別鍵。
     * @param centerX 牌面中心水平位置。
     * @param centerY 牌面中心垂直位置。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param alpha 牌面透明度。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     * @param appearance 規則的牌組外觀，決定牌體與未知牌面材質。
     */
    private fun renderTileFace(
        assetKey: String,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        alpha: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        tileFaceRenderer.renderWorldPanel(assetKey, centerX, centerY, width, height, alpha, TILE_FACE_Z, matrices, vertexConsumers, appearance)
    }

    /**
     * 依指定錨點與對齊方式繪製文字。
     *
     * @param text 要繪製的文字。
     * @param anchorX 對齊錨點的水平位置。
     * @param y 文字上界。
     * @param alignment 文字相對錨點的對齊方式。
     * @param color 含透明度的文字顏色。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun drawText(
        text: Component,
        anchorX: Float,
        y: Float,
        alignment: Alignment,
        color: Int,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        val width = textRenderer.width(text).toFloat()
        val x = when (alignment) {
            Alignment.LEFT -> anchorX
            Alignment.CENTER -> anchorX - width / 2f
            Alignment.RIGHT -> anchorX - width
        }
        textRenderer.drawInBatch(text, x, y, color, false, matrices.last().pose(), vertexConsumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
    }

    /**
     * 保證原版最多 16 字元的玩家名稱完整顯示。非標準長名稱以 `...` 收尾。
     *
     * @param name 玩家顯示名稱。
     * @return 符合名稱欄寬度的文字。
     */
    private fun fitPlayerName(name: String): String = WorldPanelRenderer.fitText(textRenderer, name, NAME_MAX_WIDTH)

    /**
     * 依目前桌子與保存身分解析玩家名稱。
     *
     * @param player 玩家結算資料。
     * @return 玩家顯示名稱。
     */
    private fun resolvePlayerName(player: ExhaustiveDrawSettlementPlayerSnapshot): String = playerNames.resolve(currentTableId, player.playerId, player.isAi)

    /**
     * 將流局原因 ID 解析為名稱：強制結束本局使用固定名稱，其他原因查規則登記的名稱，未知 ID 使用中立預設並只警告一次。
     *
     * @param reasonId 流局原因 ID，或強制結束本局的結果 ID。
     * @return 原因本地化文字。
     */
    private fun reasonText(reasonId: String): Component = if (reasonId == RoundConclusion.ForcedEnd.OUTCOME_ID) {
        Component.translatable(MinecraftMessageKeys.ROUND_OUTCOME_FORCED_END)
    } else {
        reasonDisplayNames.find(reasonId)?.let(Component::translatable)
    } ?: run {
        if (warnedUnknownReasonIds.add(reasonId)) logger.warn("Unknown exhaustive-draw reason display name: {}", reasonId)
        Component.translatable(BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL)
    }

    /**
     * 中央排行榜只顯示語意狀態。等待牌由手牌上方的獨立牌面面板承擔。
     *
     * - 聽牌與未聽使用流局原因登記的用語；規則沒有登記時不顯示。
     * - 規則自訂的狀態使用規則登記的公開指示器文字。
     *
     * @param reasonId 流局原因的完整識別碼。
     * @param player 玩家結算資料。
     * @return 已知狀態的翻譯文字。沒有對應狀態時為 null。
     */
    private fun settlementStatusText(reasonId: String, player: ExhaustiveDrawSettlementPlayerSnapshot): Component? {
        exhaustiveDrawSettlementStatusTranslationKey(reasonId, player.statusId, reasonDisplayNames)?.let { return Component.translatable(it) }
        val ruleStatusId = player.statusId?.takeUnless { it == BuiltInExhaustiveDrawSettlementStatusIds.TENPAI || it == BuiltInExhaustiveDrawSettlementStatusIds.NOTEN }
        return ruleStatusId?.let { indicatorTexts.resolve(PublicPlayerIndicator(it)).first }
    }

    /**
     * 一列相對第一列的位置：排在它上面的列數乘以列高。換名次途中，交錯的兩列按交錯的進度計入，位置連續變化。
     *
     * @param row 要計算的列。
     * @param rows 同一畫面的所有列。
     * @return 相對第一列頂端的距離。
     */
    private fun rowTop(row: AnimatedRow, rows: List<AnimatedRow>): Float = ROW_HEIGHT * rows.filter { it !== row }.sumOf { other ->
        (row.position - other.position).coerceIn(0.0, 1.0)
    }.toFloat()

    /**
     * 計算排行榜單列的揭示進度。
     *
     * @param elapsed 動畫開始後經過的遊戲 tick。
     * @param rowIndex 排名列索引。
     * @param hasInformationPhase 是否先播放公開資訊階段。
     * @return 限制在 0 到 1 的列揭示進度。
     */
    private fun rowRevealProgress(elapsed: Double, rowIndex: Int, hasInformationPhase: Boolean): Float {
        val start = ExhaustiveDrawSettlementPresentationEntity.rowRevealTick(rowIndex, hasInformationPhase).toDouble()
        return ((elapsed - start) / ROW_REVEAL_DURATION).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * 手牌完成翻開後逐列顯示公開資訊。
     *
     * @param elapsed 動畫開始後經過的遊戲 tick。
     * @param rowIndex 公開資訊列索引。
     * @return 限制在 0 到 1 的列揭示進度。
     */
    private fun informationRowRevealProgress(elapsed: Double, rowIndex: Int): Float {
        val start = ExhaustiveDrawSettlementPresentationEntity.informationRowRevealTick(rowIndex).toDouble()
        return ((elapsed - start) / INFORMATION_ROW_REVEAL_DURATION).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * 取得第一階段值得列出的玩家。未聽者已由桌上的蓋牌清楚表達，不重複占用面板。
     *
     * @param players 本局所有玩家的保存結算資料。
     * @return 有等待牌需要公開資訊列的玩家。
     */
    private fun informationPlayers(players: List<ExhaustiveDrawSettlementPlayerSnapshot>): List<ExhaustiveDrawSettlementPlayerSnapshot> = players.filter { player ->
        player.waitingTileAssetKeys.isNotEmpty()
    }

    /**
     * 建立集中式公開資訊欄位，最多十三張等待牌仍維持單列且不壓縮玩家名稱。
     *
     * @param players 要呈現公開資訊的玩家。
     * @param continueOffered 底部留位置放換頁提示。
     * @return 公開資訊面板尺寸及欄位位置。
     */
    private fun measureInformationLayout(players: List<ExhaustiveDrawSettlementPlayerSnapshot>, continueOffered: Boolean): InformationLayout {
        val maximumWaitingTileCount = players.maxOfOrNull { it.waitingTileAssetKeys.size } ?: 0
        val waitingTilesWidth = maximumWaitingTileCount * WAIT_TILE_WIDTH +
            (maximumWaitingTileCount - 1).coerceAtLeast(0) * WAIT_TILE_GAP
        val totalWidth = PANEL_PADDING * 2 + FACE_SIZE + COLUMN_GAP + NAME_MAX_WIDTH + SECTION_GAP +
            INFORMATION_STATUS_WIDTH + SECTION_GAP + waitingTilesWidth
        var cursor = -totalWidth / 2f + PANEL_PADDING
        val faceLeftX = cursor
        cursor += FACE_SIZE + COLUMN_GAP
        val nameLeftX = cursor
        cursor += NAME_MAX_WIDTH + SECTION_GAP
        val statusLeftX = cursor
        cursor += INFORMATION_STATUS_WIDTH + SECTION_GAP
        val waitingTilesLeftX = cursor
        val rowCount = players.size.coerceAtLeast(1)
        val panelBottom = FIRST_ROW_Y + rowCount * INFORMATION_ROW_HEIGHT + (if (continueOffered) SettlementInspectHint.bandHeight() else 0f) + PANEL_BOTTOM_PADDING
        return InformationLayout(totalWidth / 2f, panelBottom, faceLeftX, nameLeftX, statusLeftX, waitingTilesLeftX)
    }

    /**
     * 依所有起訖數值及本地化狀態的實際像素寬度建立穩定欄位。整段播放寬度與高度都不變，高度含明細區。
     *
     * @param reasonId 流局原因的完整識別碼。
     * @param players 本局所有玩家的保存結算資料。
     * @param maxLineCount 明細最多的玩家的行數。
     * @param continueOffered 底部留位置放換頁提示。
     * @param minPanelHalfWidth 面板半寬至少多少。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @return 排名面板欄位及尺寸。
     */
    private fun measureLayout(reasonId: String, players: List<ExhaustiveDrawSettlementPlayerSnapshot>, maxLineCount: Int, continueOffered: Boolean, minPanelHalfWidth: Float, screenShare: Float): TableLayout {
        val (scoreWidth, plainDeltaWidth) = SettlementRankingLayout.scoreColumnWidths(players.map { it.previousScore to it.currentScore }, textRenderer::width)
        val deltaWidth = SettlementPaymentBreakdown.deltaColumnWidth(plainDeltaWidth)
        val statusWidth = SettlementRankingLayout.contentColumnWidth(
            contentWidths = players.map { player -> settlementStatusText(reasonId, player)?.let(textRenderer::width)?.toFloat() ?: 0f },
            padding = STATUS_COLUMN_PADDING,
            minWidth = MIN_STATUS_COLUMN_WIDTH,
        )
        val columns = SettlementRankingLayout.arrange(
            columns = SettlementRankingLayout.standardColumns(
                faceSize = FACE_SIZE,
                scoreWidth = scoreWidth,
                deltaWidth = deltaWidth,
                statusWidth = statusWidth,
            ),
            panelPadding = PANEL_PADDING,
            minPanelHalfWidth = minPanelHalfWidth,
        )
        val nameLeftX = columns[SettlementRankingColumnId.NAME].left
        // 收付原因在明細區逐項條列，不佔用排名列的寬度；明細區從名次欄的左界開始，不對齊排名列的頭像欄。
        val areaFaceLeftX = columns[SettlementRankingColumnId.RANK].left
        val areaNameLeftX = areaFaceLeftX + (nameLeftX - columns[SettlementRankingColumnId.FACE].left)
        val breakdown = SettlementPaymentBreakdown.columns(
            font = textRenderer,
            lines = players.flatMap { SettlementPaymentBreakdown.lines(it.paymentReasons, indicatorTexts) },
            nameLeftX = areaNameLeftX,
            deltaRightX = columns[SettlementRankingColumnId.DELTA].right,
            panelHalfWidth = columns.panelHalfWidth,
            panelPadding = PANEL_PADDING,
            screenShare = screenShare,
        )
        val hintHeight = if (continueOffered || SettlementInspectHint.isOffered(players.map { it.paymentReasons.size })) SettlementInspectHint.bandHeight() else 0f
        val panelBottom = FIRST_ROW_Y + (players.size * ROW_HEIGHT).coerceAtLeast(ROW_HEIGHT) + SettlementPaymentBreakdown.areaHeight(maxLineCount) + hintHeight + PANEL_BOTTOM_PADDING
        return TableLayout(
            panelHalfWidth = breakdown.panelHalfWidth,
            panelBottom = panelBottom,
            rankRightX = columns[SettlementRankingColumnId.RANK].right,
            faceLeftX = columns[SettlementRankingColumnId.FACE].left,
            nameLeftX = nameLeftX,
            areaFaceLeftX = areaFaceLeftX,
            areaNameLeftX = areaNameLeftX,
            statusCenterX = columns[SettlementRankingColumnId.STATUS].centerX,
            scoreRightX = columns[SettlementRankingColumnId.SCORE].right,
            deltaRightX = columns[SettlementRankingColumnId.DELTA].right,
            breakdown = breakdown,
        )
    }

    /**
     * 將可持久化 Minecraft snapshot 投影為 Flow 層共用的規則中立排行關鍵影格。
     *
     * @receiver 可持久化的流局結算玩家快照。
     * @return 共用排行動畫使用的玩家資料。
     */
    private fun ExhaustiveDrawSettlementPlayerSnapshot.toScoreRankingPlayer(): ScoreRankingPlayer = ScoreRankingPlayer(
        playerId = parseCanonicalUuid(playerId),
        seatIndex = seatIndex,
        isAi = isAi,
        previousScore = previousScore,
        currentScore = currentScore,
        previousRank = previousRank,
        currentRank = currentRank,
    )

    /**
     * 將透明度套用至 RGB 顏色。
     *
     * @param rgb 不含 alpha 的 RGB 顏色。
     * @param alpha 透明度比例。
     * @return 合成後的 ARGB 顏色。
     */
    private fun withAlpha(rgb: Int, alpha: Float): Int = WorldPanelRenderer.withAlpha(rgb, alpha)

    /** 繪製不使用單一材質。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: ExhaustiveDrawSettlementPresentationEntity): ResourceLocation = InventoryMenu.BLOCK_ATLAS

    /** 文字相對水平錨點的對齊方式。 */
    private enum class Alignment {
        /** 從錨點向右繪製。 */
        LEFT,

        /** 以錨點置中。 */
        CENTER,

        /** 從錨點向左繪製。 */
        RIGHT,
    }

    /**
     * 排名面板固定欄位位置與整體尺寸。
     *
     * @property panelHalfWidth 排名面板半寬。
     * @property panelBottom 面板下界。
     * @property rankRightX 名次欄右界。
     * @property faceLeftX 頭像欄左界。
     * @property nameLeftX 名稱欄左界。
     * @property areaFaceLeftX 明細區頭像左界。
     * @property areaNameLeftX 明細區名稱與項目符號左界。
     * @property statusCenterX 狀態欄中心。
     * @property scoreRightX 分數欄右界。
     * @property deltaRightX 分數變化欄右界。
     * @property breakdown 收付明細的水平位置。
     */
    private data class TableLayout(
        val panelHalfWidth: Float,
        val panelBottom: Float,
        val rankRightX: Float,
        val faceLeftX: Float,
        val nameLeftX: Float,
        val areaFaceLeftX: Float,
        val areaNameLeftX: Float,
        val statusCenterX: Float,
        val scoreRightX: Float,
        val deltaRightX: Float,
        val breakdown: SettlementPaymentBreakdown.Columns,
    )

    /**
     * 單列排名動畫的已解析內容。
     *
     * @property player 對應的保存玩家資料。
     * @property revealIndex 揭示順序索引。
     * @property score 動畫中的分數。
     * @property delta 動畫中的分數差額。
     * @property position 動畫中的排名位置。
     */
    private data class AnimatedRow(
        val player: ExhaustiveDrawSettlementPlayerSnapshot,
        val revealIndex: Int,
        val score: Int,
        val delta: Long,
        val position: Double,
    )

    /**
     * 第一階段公開資訊面板的尺寸與欄位位置。
     *
     * @property panelHalfWidth 面板半寬。
     * @property panelBottom 面板下界。
     * @property faceLeftX 頭像欄左界。
     * @property nameLeftX 名稱欄左界。
     * @property statusLeftX 狀態欄左界。
     * @property waitingTilesLeftX 等待牌列左界。
     */
    private data class InformationLayout(
        val panelHalfWidth: Float,
        val panelBottom: Float,
        val faceLeftX: Float,
        val nameLeftX: Float,
        val statusLeftX: Float,
        val waitingTilesLeftX: Float,
    )

    private companion object {
        /** 聽牌頁開始淡出的時間點（tick），背景大小從這裡開始往排行頁過渡。 */
        const val INFORMATION_FADE_OUT_START: Double = ExhaustiveDrawSettlementPresentationEntity.INFORMATION_FADE_OUT_TICK.toDouble()

        /** 排行頁完成淡入的時間點（tick），背景大小在這裡過渡完成。 */
        const val RANKING_FADE_IN_END: Double = 110.0

        const val TEXT_SCALE = 0.02f
        const val TITLE_SCALE = 1.3f
        const val TITLE_Y = -49f
        const val FIRST_ROW_Y = -24f

        /** 面板原點在舞台上方的高度。 */
        const val PANEL_ORIGIN_HEIGHT = 0.55

        /** 判斷視線落在哪一行時，每一行往上多算的範圍，涵蓋文字上方的留白。 */
        const val ROW_HIT_TOP_MARGIN = 4f

        /** 明細區開頭玩家名稱的顏色。 */
        const val AREA_NAME_RGB = 0xFFE08A
        const val ROW_HEIGHT = 16f

        const val PANEL_TOP = -61f
        const val PANEL_BOTTOM_PADDING = 8f
        const val PANEL_ALPHA = 0.72f
        const val PANEL_Z = 0.5f
        const val FACE_Z = 0f
        const val FACE_SIZE = 10f
        const val NAME_MAX_WIDTH = 96
        const val PANEL_PADDING = 8f
        const val COLUMN_GAP = 7f
        const val SECTION_GAP = 9f
        const val MIN_STATUS_COLUMN_WIDTH = 48f
        const val STATUS_COLUMN_PADDING = 4f
        const val ROW_REVEAL_DURATION = 6.0
        const val ROW_REVEAL_OFFSET = 6f
        const val INFORMATION_STATUS_WIDTH = 48f
        const val INFORMATION_ROW_REVEAL_DURATION = 8.0
        const val INFORMATION_ROW_REVEAL_OFFSET = 5f
        const val INFORMATION_ROW_HEIGHT = 22f
        const val WAIT_TILE_WIDTH = 12f
        const val WAIT_TILE_HEIGHT = 16f
        const val WAIT_TILE_GAP = 2f
        const val TILE_FACE_Z = 0f
    }
}
