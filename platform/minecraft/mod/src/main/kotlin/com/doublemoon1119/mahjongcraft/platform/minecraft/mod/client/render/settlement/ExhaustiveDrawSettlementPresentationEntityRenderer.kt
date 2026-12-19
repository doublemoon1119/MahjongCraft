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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelBreakdownStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraFacingRotation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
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
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.InventoryMenu
import kotlin.math.roundToInt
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
) : EntityRenderer<ExhaustiveDrawSettlementPresentationEntity>(context) {
    private val logger = mahjongCraftLogger(ExhaustiveDrawSettlementPresentationEntityRenderer::class)

    private val textRenderer = context.font
    private val warnedUnknownReasonIds = mutableSetOf<String>()

    /** 目前這次 [render] 呼叫所屬的桌子 ID，[resolvePlayerName] 解析名稱時查詢用。每次 render 開頭重設。 */
    private var currentTableId: KotlinUuid? = null

    override fun render(
        entity: ExhaustiveDrawSettlementPresentationEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!entity.displayConfirmed) return
        if (!configStore.current.presentationVisibility.drawSettlementEnabled) return
        currentTableId = entity.managedTableId
        val appearance = tileAppearanceResolver.resolve(entity.managedTableId)
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val elapsed = entity.elapsedTicks(tickDelta)
        val duration = (entity.endGameTime - entity.startGameTime).toDouble()
        if (elapsed !in 0.0..duration) return
        val hasInformationPhase = entity.hasInformationPhase
        val informationAlpha = if (hasInformationPhase) WorldPanelRenderer.phaseAlpha(elapsed, 30.0, 40.0, 92.0, 100.0) else 0f
        val rankingAlpha = if (hasInformationPhase) {
            WorldPanelRenderer.phaseAlpha(elapsed, 100.0, 110.0, 220.0, 240.0)
        } else {
            WorldPanelRenderer.phaseAlpha(elapsed, 40.0, 50.0, 160.0, 180.0)
        }
        val panelAlpha = maxOf(informationAlpha, rankingAlpha)
        if (panelAlpha <= 0f) return
        val scoreAnimationStart = if (hasInformationPhase) 130.0 else 70.0
        val scoreProgress = ((elapsed - scoreAnimationStart) / 40.0).coerceIn(0.0, 1.0)
        val rankingLayout = measureLayout(entity.reasonId, entity.players)
        val informationPlayers = informationPlayers(entity.players)
        val informationLayout = measureInformationLayout(informationPlayers)
        val sharedPanelHalfWidth = maxOf(rankingLayout.panelHalfWidth, informationLayout.panelHalfWidth)
        val sharedPanelBottom = maxOf(rankingLayout.panelBottom, informationLayout.panelBottom)

        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            // 面板在世界畫完後才畫，期間其他實體可能已改過目前的桌子，畫之前重新指定。
            currentTableId = entity.managedTableId
            panelMatrices.pushPose()
            panelMatrices.translate(0.0, 0.55, 0.0)
            panelMatrices.mulPose(entityRenderDispatcher.cameraFacingRotation())
            panelMatrices.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE)
            renderPanel(sharedPanelHalfWidth, sharedPanelBottom, panelAlpha, panelMatrices, panelConsumers)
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
            animatedRows.forEach { row ->
                val player = row.player
                val rowProgress = rowRevealProgress(elapsed, row.revealIndex, hasInformationPhase)
                if (rowProgress <= 0f) return@forEach
                val targetY = FIRST_ROW_Y + rowTop(row, animatedRows)
                val settledEffect = SettlementRankingSettledEffect.resolve(
                    elapsed = elapsed,
                    settledTick = ExhaustiveDrawSettlementPresentationEntity.rankingSettledSoundTick(hasInformationPhase).toDouble(),
                    rankChanged = player.previousRank != player.currentRank,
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
                    settledEffect = settledEffect,
                    matrices = panelMatrices,
                    vertexConsumers = panelConsumers,
                )
            }
            panelMatrices.popPose()
        }
    }

    /**
     * 繪製排行榜與公開資訊共用的半透明背景。
     *
     * @param panelHalfWidth 面板半寬。
     * @param panelBottom 面板下界。
     * @param alpha 背景透明度基準。
     * @param matrices 目前繪製矩陣。
     * @param vertexConsumers 頂點消費者。
     */
    private fun renderPanel(
        panelHalfWidth: Float,
        panelBottom: Float,
        alpha: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        val matrix = matrices.last().pose()
        val buffer = vertexConsumers.getBuffer(WorldPanelRenderType.layer)
        val panelAlpha = (alpha * PANEL_ALPHA * 255).roundToInt()
        buffer.addVertex(matrix, -panelHalfWidth, PANEL_TOP, PANEL_Z).setColor(0, 0, 0, panelAlpha).finishVertex()
        buffer.addVertex(matrix, panelHalfWidth, PANEL_TOP, PANEL_Z).setColor(0, 0, 0, panelAlpha).finishVertex()
        buffer.addVertex(matrix, panelHalfWidth, panelBottom, PANEL_Z).setColor(0, 0, 0, panelAlpha).finishVertex()
        buffer.addVertex(matrix, -panelHalfWidth, panelBottom, PANEL_Z).setColor(0, 0, 0, panelAlpha).finishVertex()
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
        delta: Int,
        y: Float,
        alpha: Float,
        settledEffect: SettlementRankingSettledEffect.State,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
    ) {
        val deltaText = SettlementRankingLayout.formatDelta(delta)

        SettlementRankingHighlightRenderer.render(
            panelHalfWidth = layout.panelHalfWidth,
            y = y,
            alpha = alpha,
            effect = settledEffect,
            matrices = matrices,
            consumers = vertexConsumers,
            extraHeight = rowHeight(player) - ROW_HEIGHT,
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
        // 總變化放大並加粗，與下方同色的明細分數區分主次。放大時以文字垂直中心為準。
        matrices.pushPose()
        matrices.translate(layout.deltaRightX, -(DELTA_SCALE - 1f) * WorldPanelRenderer.VISIBLE_TEXT_HEIGHT / 2f, 0f)
        matrices.scale(DELTA_SCALE, DELTA_SCALE, 1f)
        drawText(Component.literal(deltaText).withStyle(ChatFormatting.BOLD), 0f, 0f, Alignment.RIGHT, withAlpha(deltaColor(delta), alpha), matrices, vertexConsumers)
        matrices.popPose()
        paymentReasonLines(player).forEachIndexed { index, line ->
            val lineY = PAYMENT_REASON_FIRST_LINE_Y + index * PAYMENT_REASON_LINE_HEIGHT
            val color = withAlpha(WorldPanelBreakdownStyle.dim(line.argb and 0xFFFFFF), alpha)
            drawText(PAYMENT_REASON_BULLET, layout.nameLeftX, lineY, Alignment.LEFT, color, matrices, vertexConsumers)
            drawText(line.label, layout.paymentReasonLabelLeftX, lineY, Alignment.LEFT, color, matrices, vertexConsumers)
            val amount = Component.literal(SettlementRankingLayout.formatDelta(line.amount))
            val amountLeftX = layout.paymentReasonAmountRightX - textRenderer.width(amount)
            val leader = WorldPanelBreakdownStyle.leader(
                font = textRenderer,
                width = amountLeftX - layout.paymentReasonLabelLeftX - textRenderer.width(line.label) - WorldPanelBreakdownStyle.LEADER_GAP * 2,
            )
            drawText(
                text = Component.literal(leader),
                anchorX = amountLeftX - WorldPanelBreakdownStyle.LEADER_GAP,
                y = lineY,
                alignment = Alignment.RIGHT,
                color = withAlpha(WorldPanelBreakdownStyle.LEADER_RGB, alpha),
                matrices = matrices,
                vertexConsumers = vertexConsumers,
            )
            drawText(
                text = amount,
                anchorX = layout.paymentReasonAmountRightX,
                y = lineY,
                alignment = Alignment.RIGHT,
                color = withAlpha(deltaColor(line.amount), alpha),
                matrices = matrices,
                vertexConsumers = vertexConsumers,
            )
        }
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
     * 玩家因各原因收付的分數，例如「查大叫 -16」「退槓錢 +4」，依規則的結算順序各佔一行。
     *
     * @param player 玩家結算資料。
     * @return 各行的原因名稱、ARGB 顏色與分數。
     */
    private fun paymentReasonLines(player: ExhaustiveDrawSettlementPlayerSnapshot): List<PaymentReasonLine> = player.paymentReasons.map { reason ->
        val (label, argb) = indicatorTexts.resolve(PublicPlayerIndicator(reason.reasonId))
        PaymentReasonLine(label, argb, reason.amount)
    }

    /**
     * 玩家在排行榜佔用的高度：名稱那一行，加上每項收付原因各一行。
     *
     * @param player 玩家結算資料。
     * @return 列高。
     */
    private fun rowHeight(player: ExhaustiveDrawSettlementPlayerSnapshot): Float = ROW_HEIGHT + player.paymentReasons.size * PAYMENT_REASON_LINE_HEIGHT

    /**
     * 一列相對第一列的位置：排在它上面的各列高度總和。換名次途中，交錯的兩列按交錯的進度計入對方的高度，位置連續變化。
     *
     * @param row 要計算的列。
     * @param rows 同一畫面的所有列。
     * @return 相對第一列頂端的距離。
     */
    private fun rowTop(row: AnimatedRow, rows: List<AnimatedRow>): Float = rows.filter { it !== row }.sumOf { other ->
        rowHeight(other.player) * (row.position - other.position).coerceIn(0.0, 1.0)
    }.toFloat()

    /**
     * 分數變化的顏色：加分綠色、扣分紅色、不變灰色。
     *
     * @param delta 分數變化。
     * @return RGB 顏色。
     */
    private fun deltaColor(delta: Int): Int = when {
        delta > 0 -> 0x80FF80
        delta < 0 -> 0xFF8080
        else -> 0xC8C8C8
    }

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
     * @return 公開資訊面板尺寸及欄位位置。
     */
    private fun measureInformationLayout(players: List<ExhaustiveDrawSettlementPlayerSnapshot>): InformationLayout {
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
        val panelBottom = FIRST_ROW_Y + rowCount * INFORMATION_ROW_HEIGHT + PANEL_BOTTOM_PADDING
        return InformationLayout(totalWidth / 2f, panelBottom, faceLeftX, nameLeftX, statusLeftX, waitingTilesLeftX)
    }

    /**
     * 依所有起訖數值及本地化狀態的實際像素寬度建立穩定欄位。動畫中途不會改變面板尺寸。
     *
     * @param reasonId 流局原因的完整識別碼。
     * @param players 本局所有玩家的保存結算資料。
     * @return 排名面板欄位及尺寸。
     */
    private fun measureLayout(reasonId: String, players: List<ExhaustiveDrawSettlementPlayerSnapshot>): TableLayout {
        val (scoreWidth, plainDeltaWidth) = SettlementRankingLayout.scoreColumnWidths(players.map { it.previousScore to it.currentScore }, textRenderer::width)
        // 總變化以放大的粗體繪製，粗體每個字多佔 1 像素。
        val deltaWidth = (plainDeltaWidth + BOLD_EXTRA_WIDTH) * DELTA_SCALE
        val statusWidth = SettlementRankingLayout.contentColumnWidth(
            contentWidths = players.map { player -> settlementStatusText(reasonId, player)?.let(textRenderer::width)?.toFloat() ?: 0f },
            padding = STATUS_COLUMN_PADDING,
            minWidth = MIN_STATUS_COLUMN_WIDTH,
        )
        // 收付原因在名稱下方逐項條列，不佔用排名列的寬度。
        val paymentReasonLines = players.map(::paymentReasonLines)
        val paymentReasonLabelWidth = paymentReasonLines.flatten().maxOfOrNull { textRenderer.width(it.label).toFloat() } ?: 0f
        val paymentReasonAmountWidth = paymentReasonLines.flatten().maxOfOrNull { textRenderer.width(SettlementRankingLayout.formatDelta(it.amount)).toFloat() } ?: 0f
        val columns = SettlementRankingLayout.arrange(
            columns = SettlementRankingLayout.standardColumns(
                faceSize = FACE_SIZE,
                scoreWidth = scoreWidth,
                deltaWidth = deltaWidth,
                statusWidth = statusWidth,
            ),
            panelPadding = PANEL_PADDING,
        )
        val nameLeftX = columns[SettlementRankingColumnId.NAME].left
        val paymentReasonLabelLeftX = nameLeftX + textRenderer.width(PAYMENT_REASON_BULLET)
        // 明細分數與分數變化欄靠右對齊。原因名稱太長時往右推，面板跟著變寬。
        val paymentReasonMinimumRightX = paymentReasonLabelLeftX + paymentReasonLabelWidth + PAYMENT_REASON_AMOUNT_GAP + paymentReasonAmountWidth
        val paymentReasonAmountRightX = maxOf(columns[SettlementRankingColumnId.DELTA].right, paymentReasonMinimumRightX)
        val panelHalfWidth = if (paymentReasonLines.any { it.isNotEmpty() }) maxOf(columns.panelHalfWidth, paymentReasonAmountRightX + PANEL_PADDING) else columns.panelHalfWidth
        val panelBottom = FIRST_ROW_Y + (players.sumOf { rowHeight(it).toDouble() }.toFloat()).coerceAtLeast(ROW_HEIGHT) + PANEL_BOTTOM_PADDING
        return TableLayout(
            panelHalfWidth = panelHalfWidth,
            panelBottom = panelBottom,
            rankRightX = columns[SettlementRankingColumnId.RANK].right,
            faceLeftX = columns[SettlementRankingColumnId.FACE].left,
            nameLeftX = nameLeftX,
            statusCenterX = columns[SettlementRankingColumnId.STATUS].centerX,
            scoreRightX = columns[SettlementRankingColumnId.SCORE].right,
            deltaRightX = columns[SettlementRankingColumnId.DELTA].right,
            paymentReasonLabelLeftX = paymentReasonLabelLeftX,
            paymentReasonAmountRightX = paymentReasonAmountRightX,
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
     * @property statusCenterX 狀態欄中心。
     * @property scoreRightX 分數欄右界。
     * @property deltaRightX 分數變化欄右界。
     * @property paymentReasonLabelLeftX 收付原因名稱左界。
     * @property paymentReasonAmountRightX 收付原因分數右界。
     */
    private data class TableLayout(
        val panelHalfWidth: Float,
        val panelBottom: Float,
        val rankRightX: Float,
        val faceLeftX: Float,
        val nameLeftX: Float,
        val statusCenterX: Float,
        val scoreRightX: Float,
        val deltaRightX: Float,
        val paymentReasonLabelLeftX: Float,
        val paymentReasonAmountRightX: Float,
    )

    /**
     * 一項收付原因。
     *
     * @property label 原因名稱。
     * @property argb 原因名稱的 ARGB 顏色。
     * @property amount 這項原因的收付分數。
     */
    private data class PaymentReasonLine(
        val label: Component,
        val argb: Int,
        val amount: Int,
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
        val delta: Int,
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
        const val TEXT_SCALE = 0.02f
        const val TITLE_SCALE = 1.3f
        const val TITLE_Y = -49f
        const val FIRST_ROW_Y = -24f
        const val ROW_HEIGHT = 16f

        /** 每位玩家總變化的放大倍率。 */
        const val DELTA_SCALE = 1.25f

        /** 粗體比一般文字多佔的寬度，以最長的總變化文字估計。 */
        const val BOLD_EXTRA_WIDTH = 6f

        /** 第一項收付原因相對玩家第一行的位置。 */
        const val PAYMENT_REASON_FIRST_LINE_Y = 12f

        /** 每項收付原因佔用的高度。 */
        const val PAYMENT_REASON_LINE_HEIGHT = 10f

        /** 收付原因名稱與分數之間的最小間距。 */
        const val PAYMENT_REASON_AMOUNT_GAP = 12f

        /** 收付原因每項前的條列符號。 */
        val PAYMENT_REASON_BULLET: Component = Component.literal(WorldPanelBreakdownStyle.BULLET)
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
