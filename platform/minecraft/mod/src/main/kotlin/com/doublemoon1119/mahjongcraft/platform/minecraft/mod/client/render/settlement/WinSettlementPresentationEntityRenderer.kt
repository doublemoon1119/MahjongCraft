package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExtensionPresentationField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationAlignment
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationAnimationEffect
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationArrowDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationContainerStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationTimelineAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.entity.winSettlementTileGroups
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownFocus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementRankingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementWinnerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.BuiltInWinSettlementTemplateKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver.Companion.anchorOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver.Companion.arrange
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver.Companion.crossAxisOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver.Companion.fittedScale
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver.Companion.unweighted
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationNodeSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationTextMeasurer
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ScoreRankingAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementTextKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.outermostContainer
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TILE_BACK_PREVIEW_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.backAppearance
import com.mojang.blaze3d.vertex.PoseStack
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * 逐位贏家詳情與最終共用排行的 client-only billboard renderer。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property templateRegistry 提供贏家詳情版面模板與欄位 provider。
 * @property portraitRenderer 繪製玩家頭像。
 * @property tileFaceRenderer 繪製版面中的牌張。
 * @property playerNames 依桌子與玩家 ID 解析顯示名稱。
 * @property configStore 提供胡牌結算面板可見性設定。
 * @property indicatorTextResolver 解析排名中的付款原因指示器文字與顏色。
 * @property tileAppearanceResolver 依桌子目前公開規則解析牌組外觀。
 * @property tileAssets 查詢牌面樣式指定的牌身與牌背外觀。
 * @property continueClicks 處理點擊空白處換頁。
 */
class WinSettlementPresentationEntityRenderer(
    context: EntityRendererProvider.Context,
    private val templateRegistry: WinSettlementPresentationTemplateRegistry,
    private val portraitRenderer: PlayerPortraitRenderer,
    private val tileFaceRenderer: MahjongTileFaceRenderer,
    private val playerNames: ClientPlayerDisplayNameResolver,
    private val configStore: MahjongClientConfigStore,
    private val indicatorTextResolver: PublicPlayerIndicatorTextResolver,
    private val tileAppearanceResolver: ClientTileAppearanceResolver,
    private val tileAssets: MinecraftTileAssetRegistry,
    private val continueClicks: SettlementContinueClicks,
) : EntityRenderer<WinSettlementPresentationEntity>(context) {
    private val textRenderer = context.font

    /** 宣告式版面的量測與配置。文字寬度用本 renderer 的字型量測。 */
    private val layoutSolver = PresentationLayoutSolver(
        templateRegistry = templateRegistry,
        textMeasurer = object : PresentationTextMeasurer {
            override fun measure(text: PresentationValue.TextValue): Float = textRenderer.width(Component.translatable(text.translationKey, *text.arguments.toTypedArray())).toFloat()

            override fun measurePlain(text: String): Float = textRenderer.width(text).toFloat()
        },
    )

    /** 每個面板目前展開明細的玩家。面板消失後跟著回收。 */
    private val breakdownFocuses = WeakHashMap<WinSettlementPresentationEntity, SettlementBreakdownFocus<String>>()

    /**
     * 滑鼠模式中點擊後停住明細的玩家，供自動測試確認。
     *
     * @param entity 結算面板。
     * @return 玩家識別碼。沒有停住時為 null。
     */
    fun pinnedPlayer(entity: WinSettlementPresentationEntity): String? = breakdownFocuses[entity]?.pinned

    /** 目前這次 [render] 呼叫所屬的桌子 ID，[playerName] 解析名稱時查詢用。每次 render 開頭重設。 */
    private var currentTableId: Uuid? = null

    /** 目前繪製的胡牌明細中最外層的容器。它的背景就是整個面板的底，可以換成底圖。 */
    private var panelContainer: PresentationLayout? = null

    /** 目前繪製的胡牌明細底部為換頁提示多留的高度。 */
    private var detailHintHeight = 0f

    /** 目前正在繪製的面板固定在畫面上的程度。 */
    private var screenShare = 0f

    /** 面板固定在畫面上時，不管牌桌是否在畫面中都要繪製。 */
    override fun shouldRender(entity: WinSettlementPresentationEntity, frustum: Frustum, x: Double, y: Double, z: Double): Boolean = SettlementPanelPlacement.followsScreen(entity.managedTableId) ||
        super.shouldRender(entity, frustum, x, y, z)

    override fun render(
        entity: WinSettlementPresentationEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!entity.displayConfirmed) return
        // 固定在畫面上的結算面板一律顯示。留在牌桌上方的照個人設定。
        if (!configStore.current.presentationVisibility.winSettlementEnabled && (entity.isCompact || !SettlementPanelPlacement.followsScreen(entity.managedTableId))) return
        currentTableId = entity.managedTableId
        val appearance = tileAppearanceResolver.resolve(entity.managedTableId)
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val elapsed = entity.elapsedTicks(tickDelta)
        if (elapsed < 0.0 || elapsed > entity.endGameTime - entity.startGameTime) return
        val rankingStart = entity.rankingStartTick().toDouble()
        val continueOffered = !entity.isCompact && continueClicks.isOffered(entity.managedTableId)
        detailHintHeight = if (continueOffered) SettlementInspectHint.bandHeight() else 0f
        val hintHeight = detailHintHeight
        val ranking = if (!entity.isCompact && elapsed >= rankingStart && entity.rankings.isNotEmpty()) {
            measureRankingPanel(entity.rankings, SettlementPanelPlacement.screenShareOf(entity.managedTableId), continueOffered)
        } else {
            null
        }
        val position = entity.getPosition(tickDelta)
        val placement = SettlementPanelPlacement.of(
            dispatcher = entityRenderDispatcher,
            worldOrigin = position.add(0.0, PANEL_ORIGIN_HEIGHT, 0.0),
            worldScale = SCALE,
            tableId = entity.managedTableId,
            // 只列分數變化的小面板出現時還在打牌，留在牌桌上方，不擋住畫面。
            bounds = if (entity.isCompact) null else ranking?.bounds ?: DETAIL_BOUNDS.copy(bottom = DETAIL_BOUNDS.bottom + hintHeight),
        )
        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            // 面板在世界畫完後才畫，期間其他實體可能已改過目前的桌子，畫之前重新指定。
            currentTableId = entity.managedTableId
            screenShare = placement.screenShare
            detailHintHeight = hintHeight
            // 換下一位贏家或排名時面板淡出淡入，後面的牌桌維持調暗。
            val duration = (entity.endGameTime - entity.startGameTime).toDouble()
            val backdropAlpha = WorldPanelRenderer.phaseAlpha(elapsed, 0.0, 12.0, duration - WinSettlementPresentationEntity.FADE_OUT_TICKS, duration)
            placement.drawBackdrop(panelMatrices, position, backdropAlpha, panelConsumers)
            panelMatrices.pushPose()
            placement.apply(panelMatrices, position)
            when {
                entity.isCompact -> renderCompactPanel(entity, elapsed, panelMatrices, panelConsumers)
                elapsed < rankingStart -> renderWinnerPhase(entity, elapsed, panelMatrices, panelConsumers, appearance)
                ranking != null -> {
                    val aim = SettlementPanelGaze.aim(
                        camera = entityRenderDispatcher.camera,
                        tableId = entity.managedTableId,
                        placement = placement,
                        raise = ranking.raise,
                    )
                    renderRankingPhase(entity, ranking, elapsed - rankingStart, aim, panelMatrices, panelConsumers)
                }
            }
            panelMatrices.popPose()
        }
    }

    /**
     * 按揭曉時間選出目前贏家並繪製該位玩家的結算詳情。
     *
     * @param entity 提供贏家、模板及揭曉時間的結算 entity。
     * @param elapsed 此次結算演出已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板與文字頂點緩衝。
     * @param appearance 本次結算使用的公開牌組外觀。
     */
    private fun renderWinnerPhase(
        entity: WinSettlementPresentationEntity,
        elapsed: Double,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        var index = 0
        while (index + 1 < entity.winners.size && elapsed >= entity.winnerStartTick(index + 1)) index++
        val winner = entity.winners[index]
        val local = elapsed - entity.winnerStartTick(index)
        val duration = entity.winnerDurationTicks(winner).toDouble()
        val alpha = WorldPanelRenderer.phaseAlpha(local, 0.0, 12.0, duration - 12.0, duration)
        if (alpha <= MIN_VISIBLE_ALPHA) return
        val template = templateRegistry.findTemplate(entity.templateKey)
            ?: templateRegistry.findTemplate(BuiltInWinSettlementTemplateKeys.GENERIC)
        if (template != null) {
            val prompt = continueClicks.update(entity, elapsed, onPlayer = false)
            renderDeclarativeTemplate(entity, winner, template.root, local, alpha, prompt, matrices, consumers, appearance)
        }
    }

    /**
     * 第三方模板使用受控文字／牌面／動畫原語，不接受任意 callback。
     *
     * @param entity 提供贏家欄位資料的結算 entity。
     * @param winner 目前要顯示的贏家資料。
     * @param root 模板版面的根節點。
     * @param local 此位贏家演出已經過的 tick。
     * @param alpha 面板透明度。
     * @param prompt 面板右下角的換頁提示。沒有時為 null。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板、文字與牌面頂點緩衝。
     * @param appearance 本次結算使用的公開牌組外觀。
     */
    private fun renderDeclarativeTemplate(
        entity: WinSettlementPresentationEntity,
        winner: WinSettlementWinnerSnapshot,
        root: PresentationLayout,
        local: Double,
        alpha: Float,
        prompt: SettlementContinuePrompt?,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        val snapshot = winner.toFieldSnapshot(entity, appearance)
        val size = layoutSolver.measure(root, snapshot)
        val scale = minOf(1f, PresentationLayoutSolver.MAX_WIDTH / size.width.coerceAtLeast(1f), PresentationLayoutSolver.MAX_HEIGHT / size.height.coerceAtLeast(1f))
        matrices.pushPose()
        matrices.scale(scale, scale, 1f)
        panelContainer = outermostContainer(root)
        renderLayout(root, snapshot, -size.width / 2f, -size.height / 2f, local, alpha, matrices, consumers, appearance = appearance)
        SettlementInspectHint.render(
            font = textRenderer,
            text = SettlementInspectHint.text(inspectable = false, prompt = prompt),
            panelHalfWidth = size.width / 2f,
            panelBottom = size.height / 2f + detailHintHeight,
            alpha = alpha,
            matrices = matrices,
            consumers = consumers,
        )
        matrices.popPose()
    }

    /**
     * 畫出版面中的箭頭：三角形的頭部加上細長的箭身，上下置中在節點高度的中線。
     *
     * @param arrow 箭頭節點。
     * @param x 節點左界。
     * @param y 節點上界。
     * @param alpha 面板透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供箭頭頂點緩衝。
     */
    private fun renderArrow(arrow: PresentationLayout.Arrow, x: Float, y: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        val a = ((arrow.argb ushr 24) / 255f * alpha * 255f).roundToInt().coerceIn(0, 255)
        if (a <= 0) return
        val r = (arrow.argb shr 16) and 0xFF
        val g = (arrow.argb shr 8) and 0xFF
        val b = arrow.argb and 0xFF
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(WorldPanelRenderType.layer)
        val centerY = y + arrow.height / 2f
        val headLength = minOf(arrow.width, arrow.height * ARROW_HEAD_LENGTH_RATIO)
        val shaftHalf = arrow.height * ARROW_SHAFT_THICKNESS_RATIO / 2f
        // 以指向左邊畫，指向右邊時左右鏡射。
        val pointsRight = arrow.direction == PresentationArrowDirection.RIGHT

        fun px(offset: Float): Float = if (pointsRight) x + arrow.width - offset else x + offset
        val tip = px(0f)
        val headBase = px(headLength)
        val tail = px(arrow.width)
        buffer.addVertex(matrix, tip, centerY, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, headBase, y, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, headBase, y + arrow.height, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, tip, centerY, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, headBase, centerY - shaftHalf, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, tail, centerY - shaftHalf, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, tail, centerY + shaftHalf, ARROW_Z).setColor(r, g, b, a).finishVertex()
        buffer.addVertex(matrix, headBase, centerY + shaftHalf, ARROW_Z).setColor(r, g, b, a).finishVertex()
    }

    /**
     * 將贏家與結算 entity 的同步資料轉成模板解析用欄位快照。蓋著的牌在這裡換成牌背，不把牌面交給模板。
     *
     * @param entity 提供結果類型、排名與揭曉時序的結算 entity。
     * @param appearance 本次結算使用的公開牌組外觀。
     * @return 對應此贏家的模板欄位與擴充欄位快照。
     */
    private fun WinSettlementWinnerSnapshot.toFieldSnapshot(
        entity: WinSettlementPresentationEntity,
        appearance: MinecraftTileSetAppearanceDefinition,
    ): WinSettlementPresentationFieldSnapshot {
        val fields = details.mapNotNull { detail ->
            val id = runCatching { PresentationFieldId(detail.id) }.getOrNull() ?: return@mapNotNull null
            val value = when (detail.type) {
                WinSettlementPresentationEntity.DETAIL_TEXT -> PresentationValue.TextValue(detail.values.firstOrNull().orEmpty(), detail.values.drop(1))
                WinSettlementPresentationEntity.DETAIL_TILES -> PresentationValue.TileListValue(detail.values)
                WinSettlementPresentationEntity.DETAIL_ENTRIES -> PresentationValue.EntryListValue(
                    entries = detail.values.chunked(WinSettlementPresentationEntity.ENTRY_VALUE_COUNT)
                        .filter { it.size == WinSettlementPresentationEntity.ENTRY_VALUE_COUNT }
                        .map {
                            PresentationValue.EntryListValue.Entry(
                                translationKey = it[0],
                                translationArgument = it[5].ifBlank { null },
                                trailingText = it[1],
                                trailingTranslationKey = it[2].ifBlank { null },
                                trailingTranslationArgument = it[3].ifBlank { null },
                                emphasis = EntryEmphasis.entries.firstOrNull { emphasis -> emphasis.name == it[4] } ?: EntryEmphasis.NORMAL,
                            )
                        },
                )
                else -> return@mapNotNull null
            }
            ExtensionPresentationField(id, value)
        }
        return WinSettlementPresentationFieldSnapshot(
            outcomeId = entity.outcomeId,
            isTsumo = entity.isTsumo,
            winActionLabelKey = entity.winActionLabelKey,
            winnerId = playerId,
            winnerDisplayName = playerName(playerId),
            winnerIsAi = isAi,
            responsiblePlayerId = responsiblePlayerId,
            responsiblePlayerDisplayName = responsiblePlayerId?.let(::playerName),
            responsiblePlayerIsAi = responsiblePlayerId?.let { id -> entity.rankings.firstOrNull { it.playerId == id }?.isAi ?: false },
            totalScore = totalScore,
            tileAssetKeys = handAssetKeys + melds.flatMap { it.assetKeys },
            tileGroups = winSettlementTileGroups(handAssetKeys, melds) { asset -> tileAssets.backAppearance(asset, appearance).id },
            winningTileAssetKey = winningTileAssetKey,
            extensionFields = fields,
            initialFadeTicks = entity.revealTiming.initialFadeTicks,
            entryStaggerTicks = entity.revealTiming.entryStaggerTicks,
            scoreRevealTicks = entity.revealTiming.scoreRevealTicks,
            scoreRevealDelayTicks = WinSettlementPresentationEntity.scoreRevealDelayTicks(
                layout = WinSettlementPresentationEntity.layoutOf(entity.templateKey),
            ).toInt(),
            winnerPosition = entity.firstWinnerPosition + entity.winners.indexOf(this),
            winnerCount = entity.winnerTotal,
        )
    }

    /**
     * 依版面節點型別繪製節點及子節點。
     *
     * @param layout 要繪製的版面節點。
     * @param snapshot 此贏家可供模板解析的欄位快照。
     * @param x 節點左上角 X 座標。
     * @param y 節點左上角 Y 座標。
     * @param local 此位贏家演出已經過的 tick。
     * @param alpha 節點透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供繪製頂點緩衝。
     * @param appearance 本次結算使用的公開牌組外觀。
     * @param allocatedWidth 父容器分配的寬度。未提供時使用節點自然寬度。
     */
    private fun renderLayout(
        layout: PresentationLayout,
        snapshot: WinSettlementPresentationFieldSnapshot,
        x: Float,
        y: Float,
        local: Double,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
        allocatedWidth: Float? = null,
    ) {
        val measured = layoutSolver.measure(layout, snapshot)
        val size = if (allocatedWidth != null) PresentationNodeSize(allocatedWidth, measured.height) else measured
        when (layout) {
            is PresentationLayout.Text -> (layoutSolver.resolve(layout, snapshot) as? PresentationValue.TextValue)?.let {
                val text = Component.translatable(it.translationKey, *it.arguments.toTypedArray())
                if (allocatedWidth == null) {
                    draw(text, x, y, Align.LEFT, color(layout.argb and 0xFFFFFF, alpha * ((layout.argb ushr 24) / 255f)), layout.scale, matrices, consumers)
                } else {
                    val align = when (layout.alignment) {
                        PresentationAlignment.START -> Align.LEFT
                        PresentationAlignment.CENTER -> Align.CENTER
                        PresentationAlignment.END -> Align.RIGHT
                    }
                    val anchorX = when (align) {
                        Align.LEFT -> x
                        Align.CENTER -> x + allocatedWidth / 2f
                        Align.RIGHT -> x + allocatedWidth
                    }
                    val naturalWidth = textRenderer.width(text).toFloat().coerceAtLeast(1f)
                    draw(
                        text = text,
                        x = anchorX,
                        y = y,
                        align = align,
                        color = color(layout.argb and 0xFFFFFF, alpha * ((layout.argb ushr 24) / 255f)),
                        scale = minOf(layout.scale, allocatedWidth.coerceAtLeast(1f) / naturalWidth),
                        matrices = matrices,
                        consumers = consumers,
                    )
                }
            }
            is PresentationLayout.PlayerIdentity -> (layoutSolver.resolve(layout, snapshot) as? PresentationValue.PlayerIdentityValue)?.let { identity ->
                var cursor = x
                val faceSize = PresentationLayoutSolver.FACE_SIZE * layout.scale
                if (layout.showFace) {
                    renderPlayerFace(identity.playerId, identity.isAi, cursor, y, alpha, matrices, consumers, faceSize)
                    cursor += faceSize + if (layout.showName) layout.spacing * layout.scale else 0f
                }
                if (layout.showName) {
                    val nameY = if (layout.showFace) WorldPanelRenderer.textTopCenteredOn(y + faceSize / 2f, layout.scale) else y
                    draw(Component.literal(identity.displayName), cursor, nameY, Align.LEFT, color(layout.argb and 0xFFFFFF, alpha * ((layout.argb ushr 24) / 255f)), layout.scale, matrices, consumers)
                }
            }
            is PresentationLayout.Tile -> (layoutSolver.resolve(layout, snapshot) as? PresentationValue.TileValue)?.let {
                renderTile(it.assetKey, x + layout.width / 2f, y + layout.height / 2f, layout.width, layout.height, alpha, matrices, consumers, appearance)
            }
            is PresentationLayout.TileList -> (layoutSolver.resolve(layout, snapshot) as? PresentationValue.TileListValue)?.assetKeys.orEmpty().forEachIndexed { index, asset ->
                renderTile(asset, x + layout.tileWidth / 2f + index * (layout.tileWidth + layout.spacing), y + layout.tileHeight / 2f, layout.tileWidth, layout.tileHeight, alpha, matrices, consumers, appearance)
            }
            is PresentationLayout.TileGroups -> {
                var tileX = x + layout.tileWidth / 2f
                val groups = (layoutSolver.resolve(layout, snapshot) as? PresentationValue.TileGroupsValue)?.groups.orEmpty().filter(List<PresentationTile>::isNotEmpty)
                groups.forEachIndexed { groupIndex, group ->
                    group.forEach { tile ->
                        when (tile) {
                            is PresentationTile.Face -> renderTile(tile.assetKey, tileX, y + layout.tileHeight / 2f, layout.tileWidth, layout.tileHeight, alpha, matrices, consumers, appearance)
                            is PresentationTile.Back -> renderTile(
                                asset = TILE_BACK_PREVIEW_ASSET_KEY,
                                cx = tileX,
                                cy = y + layout.tileHeight / 2f,
                                width = layout.tileWidth,
                                height = layout.tileHeight,
                                alpha = alpha,
                                matrices = matrices,
                                consumers = consumers,
                                appearance = tileAssets.findAppearance(tile.appearanceId) ?: appearance,
                            )
                        }
                        tileX += layout.tileWidth + layout.tileSpacing
                    }
                    if (groupIndex != groups.lastIndex) tileX += layout.groupSpacing - layout.tileSpacing
                }
            }
            is PresentationLayout.RepeatEntries -> (layoutSolver.resolve(layout, snapshot) as? PresentationValue.EntryListValue)?.entries.orEmpty().forEachIndexed { index, entry ->
                val reveal = ((local - snapshot.initialFadeTicks - index * snapshot.entryStaggerTicks) / 6.0).coerceIn(0.0, 1.0).toFloat()
                if (reveal <= MIN_VISIBLE_ALPHA) return@forEachIndexed
                val entryScale = 0.85f
                val emphasisScale = if (entry.emphasis == EntryEmphasis.HIGHLIGHTED) lerp(1.08f, 1f, reveal) else 1f
                val count = (layoutSolver.resolve(layout, snapshot) as? PresentationValue.EntryListValue)?.entries?.size ?: 0
                val columns = ((count + layout.entriesPerColumn - 1) / layout.entriesPerColumn).coerceAtLeast(1)
                val columnWidth = layout.width / columns
                val column = index / layout.entriesPerColumn
                val row = index % layout.entriesPerColumn
                val rowX = x + column * columnWidth
                val rowY = y + row * layout.rowHeight
                val title = entry.translationArgument?.let { Component.translatable(entry.translationKey, it) } ?: Component.translatable(entry.translationKey)
                val titleScale = fittedScale(textRenderer.width(title).toFloat(), columnWidth - 44f, entryScale)
                val titleY = rowY + crossAxisOffset(layout.rowHeight, textRenderer.lineHeight * titleScale, layout.verticalAlignment)
                val trailing = entry.trailingTranslationKey?.let { key ->
                    entry.trailingTranslationArgument?.let { Component.translatable(key, it) } ?: Component.translatable(key)
                } ?: entry.trailingText.takeIf(String::isNotBlank)?.let(Component::literal)
                val trailingY = rowY + crossAxisOffset(layout.rowHeight, textRenderer.lineHeight * entryScale, layout.verticalAlignment)
                matrices.pushPose()
                matrices.translate(rowX, rowY + layout.rowHeight / 2f, 0f)
                matrices.scale(emphasisScale, emphasisScale, 1f)
                matrices.translate(-rowX, -(rowY + layout.rowHeight / 2f), 0f)
                val (titleRgb, trailingRgb) = when (entry.emphasis) {
                    EntryEmphasis.NORMAL -> 0xFFFFFF to 0xFFE08A
                    EntryEmphasis.HIGHLIGHTED -> 0xFFD45A to 0xFF8C42
                    EntryEmphasis.CONDITIONAL -> (StandardWinSettlementLayout.CONDITIONAL_ARGB and 0xFFFFFF) to (CONDITIONAL_TRAILING_ARGB and 0xFFFFFF)
                }
                draw(title, rowX, titleY, Align.LEFT, color(titleRgb, alpha * reveal), titleScale, matrices, consumers)
                if (trailing != null) draw(trailing, x + (column + 1) * columnWidth - 5f, trailingY, Align.RIGHT, color(trailingRgb, alpha * reveal), entryScale, matrices, consumers)
                matrices.popPose()
            }
            is PresentationLayout.Row -> {
                renderContainer(layout === panelContainer, layout.style, x, y, size, alpha, matrices, consumers)
                val contentWidth = size.width - layout.style.padding * 2f
                val slots = layoutSolver.allocateMainAxis(layout.children, contentWidth, layout.spacing, snapshot)
                val positions = arrange(slots.map { it.second }, contentWidth, layout.spacing, layout.arrangement, layout.children.map { layoutSolver.occupies(it, snapshot) })
                layout.children.forEachIndexed { index, child ->
                    val childHeight = layoutSolver.measure(child.unweighted(), snapshot).height
                    val childY = y + layout.style.padding + crossAxisOffset(size.height - layout.style.padding * 2f, childHeight, layout.alignment)
                    renderLayout(child.unweighted(), snapshot, x + layout.style.padding + positions[index], childY, local, alpha, matrices, consumers, appearance, slots[index].second)
                }
            }
            is PresentationLayout.Column -> {
                renderContainer(layout === panelContainer, layout.style, x, y, size, alpha, matrices, consumers)
                val contentHeight = size.height - layout.style.padding * 2f
                val heights = layoutSolver.allocateVerticalMainAxis(layout.children, contentHeight, layout.spacing, snapshot)
                val positions = arrange(heights, contentHeight, layout.spacing, layout.arrangement, layout.children.map { layoutSolver.occupies(it, snapshot) })
                layout.children.forEachIndexed { index, child ->
                    val childLayout = child.unweighted()
                    val childWidth = layoutSolver.measure(childLayout, snapshot).width
                    val childX = x + layout.style.padding + crossAxisOffset(size.width - layout.style.padding * 2f, childWidth, layout.alignment)
                    renderLayout(childLayout, snapshot, childX, y + layout.style.padding + positions[index], local, alpha, matrices, consumers, appearance)
                }
            }
            is PresentationLayout.Weighted -> renderLayout(layout.child, snapshot, x, y, local, alpha, matrices, consumers, appearance)
            is PresentationLayout.Grid -> {
                renderContainer(layout === panelContainer, layout.style, x, y, size, alpha, matrices, consumers)
                val childSizes = layout.children.map { layoutSolver.measure(it, snapshot) }
                val cellWidth = childSizes.maxOfOrNull(PresentationNodeSize::width) ?: 0f
                val cellHeight = childSizes.maxOfOrNull(PresentationNodeSize::height) ?: 0f
                layout.children.forEachIndexed { index, child ->
                    renderLayout(child, snapshot, x + layout.style.padding + (index % layout.columns) * (cellWidth + layout.horizontalSpacing), y + layout.style.padding + (index / layout.columns) * (cellHeight + layout.verticalSpacing), local, alpha, matrices, consumers, appearance)
                }
            }
            is PresentationLayout.Spacer -> Unit
            is PresentationLayout.Arrow -> renderArrow(layout, x, y, alpha, matrices, consumers)
            is PresentationLayout.SizeConstraint -> renderLayout(layout.child, snapshot, x, y, local, alpha, matrices, consumers, appearance)
            is PresentationLayout.Box -> {
                renderContainer(layout === panelContainer, layout.style, x, y, size, alpha, matrices, consumers)
                layout.children.forEach { positioned ->
                    val childSize = layoutSolver.measure(positioned.child, snapshot)
                    val childX = x + layout.style.padding + positioned.x - anchorOffset(childSize.width, positioned.horizontalAnchor)
                    val childY = y + layout.style.padding + positioned.y - anchorOffset(childSize.height, positioned.verticalAnchor)
                    renderLayout(positioned.child, snapshot, childX, childY, local, alpha, matrices, consumers, appearance)
                }
            }
            is PresentationLayout.Positioned -> renderLayout(layout.child, snapshot, x, y, local, alpha, matrices, consumers, appearance)
            is PresentationLayout.IfPresent -> if (templateRegistry.findFieldProvider(layout.fieldId)?.provide(snapshot) != null) {
                renderLayout(layout.child, snapshot, x, y, local, alpha, matrices, consumers, appearance, allocatedWidth)
            }
            is PresentationLayout.Animated -> renderAnimatedLayout(layout, snapshot, x, y, local, alpha, matrices, consumers, appearance, allocatedWidth)
        }
    }

    /**
     * 根據時間軸套用動畫效果後繪製子版面。
     *
     * @param layout 動畫版面節點。
     * @param snapshot 此贏家可供模板解析的欄位快照。
     * @param x 節點左上角 X 座標。
     * @param y 節點左上角 Y 座標。
     * @param local 此位贏家演出已經過的 tick。
     * @param alpha 節點透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供繪製頂點緩衝。
     * @param appearance 本次結算使用的公開牌組外觀。
     * @param allocatedWidth 父容器分配的寬度。未提供時使用子節點自然寬度。
     */
    private fun renderAnimatedLayout(
        layout: PresentationLayout.Animated,
        snapshot: WinSettlementPresentationFieldSnapshot,
        x: Float,
        y: Float,
        local: Double,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
        allocatedWidth: Float?,
    ) {
        val start = animationAnchorTick(layout.timeline.anchor, snapshot) + layout.timeline.offsetTicks
        val progress = ((local - start) / layout.timeline.durationTicks).coerceIn(0.0, 1.0).toFloat()
        if (local < start) return
        val size = layoutSolver.measure(layout.child, snapshot).let { if (allocatedWidth == null) it else PresentationNodeSize(allocatedWidth, it.height) }
        var animatedAlpha = alpha
        var translateX = 0f
        var translateY = 0f
        var scaleX = 1f
        var scaleY = 1f
        layout.effects.forEach { effect ->
            when (effect) {
                is PresentationAnimationEffect.Fade -> animatedAlpha *= lerp(effect.fromAlpha, effect.toAlpha, progress)
                is PresentationAnimationEffect.Slide -> {
                    translateX += lerp(effect.fromX, 0f, progress)
                    translateY += lerp(effect.fromY, 0f, progress)
                }
                is PresentationAnimationEffect.ScaleKeyframes -> {
                    val scale = scaleAt(effect, progress)
                    scaleX *= scale
                    scaleY *= scale
                }
                is PresentationAnimationEffect.HorizontalReveal -> scaleX *= lerp(effect.fromScale, 1f, progress)
                is PresentationAnimationEffect.BackgroundPulse -> renderAnimatedOverlay(effect.argb, x, y, size, alpha * pulse(progress), matrices, consumers)
                is PresentationAnimationEffect.HighlightSweep -> renderHighlightSweep(effect, x, y, size, progress, alpha, matrices, consumers)
            }
        }
        if (animatedAlpha <= MIN_VISIBLE_ALPHA) return
        matrices.pushPose()
        val originX = x + anchorOffset(size.width, layout.transformOriginX)
        val originY = y + anchorOffset(size.height, layout.transformOriginY)
        matrices.translate(originX + translateX, originY + translateY, 0f)
        matrices.scale(scaleX, scaleY, 1f)
        matrices.translate(-originX, -originY, 0f)
        renderLayout(layout.child, snapshot, x, y, local, animatedAlpha, matrices, consumers, appearance, allocatedWidth)
        matrices.popPose()
    }

    /**
     * 依動畫時間錨點計算此效果在本贏家詳情中的起始 tick。
     *
     * @param anchor 動畫使用的時間錨點。
     * @param snapshot 提供進場、條目與分數時序的欄位快照。
     * @return 相對本贏家階段起點的整數 tick。
     */
    private fun animationAnchorTick(anchor: PresentationTimelineAnchor, snapshot: WinSettlementPresentationFieldSnapshot): Int {
        val entries = snapshot.extensionFields.mapNotNull { it.value as? PresentationValue.EntryListValue }.sumOf { it.entries.size }
        return when (anchor) {
            PresentationTimelineAnchor.PANEL_START -> 0
            PresentationTimelineAnchor.ENTRIES_START -> snapshot.initialFadeTicks
            PresentationTimelineAnchor.AFTER_ENTRIES -> snapshot.initialFadeTicks + entries * snapshot.entryStaggerTicks
            PresentationTimelineAnchor.SCORE_REVEAL ->
                snapshot.initialFadeTicks + entries * snapshot.entryStaggerTicks + snapshot.scoreRevealDelayTicks
        }
    }

    /**
     * 在相鄰縮放關鍵影格之間線性內插倍率。
     *
     * @param effect 含有有序縮放關鍵影格的動畫效果。
     * @param progress 動畫進度。
     * @return 此進度對應的縮放倍率。
     */
    private fun scaleAt(effect: PresentationAnimationEffect.ScaleKeyframes, progress: Float): Float {
        val rightIndex = effect.keyframes.indexOfFirst { it.progress >= progress }.coerceAtLeast(1)
        val left = effect.keyframes[rightIndex - 1]
        val right = effect.keyframes[rightIndex]
        val local = ((progress - left.progress) / (right.progress - left.progress)).coerceIn(0f, 1f)
        return lerp(left.scale, right.scale, local)
    }

    /**
     * 以容器繪製器輸出動畫背景色板。
     *
     * @param argb 背景 ARGB 顏色。
     * @param x 色板左上角 X 座標。
     * @param y 色板左上角 Y 座標。
     * @param size 色板寬高。
     * @param alpha 顯示透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供背景頂點緩衝。
     */
    private fun renderAnimatedOverlay(argb: Int, x: Float, y: Float, size: PresentationNodeSize, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        renderContainer(isPanel = false, PresentationContainerStyle(backgroundArgb = argb), x, y, size, alpha, matrices, consumers)
    }

    /**
     * 繪製依動畫進度由左至右移動的高亮掃光。
     *
     * @param effect 掃光寬度及顏色設定。
     * @param x 節點左上角 X 座標。
     * @param y 節點左上角 Y 座標。
     * @param size 節點版面尺寸。
     * @param progress 掃光動畫進度。
     * @param alpha 節點透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供掃光頂點緩衝。
     */
    private fun renderHighlightSweep(
        effect: PresentationAnimationEffect.HighlightSweep,
        x: Float,
        y: Float,
        size: PresentationNodeSize,
        progress: Float,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val left = x - effect.width + (size.width + effect.width * 2f) * progress
        renderAnimatedOverlay(effect.argb, left, y, PresentationNodeSize(effect.width, size.height), alpha * pulse(progress), matrices, consumers)
    }

    /**
     * 取得由 0 上升至 1 再回到 0 的三角脈衝值。
     *
     * @param progress 動畫進度。
     * @return 介於 0 與 1 的脈衝值。
     */
    private fun pulse(progress: Float): Float = 1f - abs(progress * 2f - 1f)

    /**
     * 以指定進度在線性區間內插兩個浮點值。
     *
     * @param from 起點值。
     * @param to 終點值。
     * @param progress 內插進度。
     * @return 內插結果。
     */
    private fun lerp(from: Float, to: Float, progress: Float): Float = from + (to - from) * progress

    /**
     * 繪製排名列玩家的頭像。
     *
     * @param player 排名玩家快照。
     * @param x 頭像左側 X 座標。
     * @param y 頭像上側 Y 座標。
     * @param alpha 頭像透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供頭像頂點緩衝。
     */
    private fun renderRankingPortrait(
        player: WinSettlementRankingSnapshot,
        x: Float,
        y: Float,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) = renderPlayerFace(player.playerId, player.isAi, x, y, alpha, matrices, consumers)

    /**
     * 透過共用 renderer 繪製指定玩家的頭像。
     *
     * @param playerId 玩家 ID。
     * @param isAi 玩家是否為 AI。
     * @param x 頭像左側 X 座標。
     * @param y 頭像上側 Y 座標。
     * @param alpha 頭像透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供頭像頂點緩衝。
     * @param size 頭像邊長。
     */
    private fun renderPlayerFace(
        playerId: String,
        isAi: Boolean,
        x: Float,
        y: Float,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        size: Float = PresentationLayoutSolver.FACE_SIZE,
    ) = portraitRenderer.render(
        playerId = parseCanonicalUuid(playerId),
        isAi = isAi,
        x = x,
        y = y,
        size = size,
        alpha = alpha,
        z = 0f,
        matrices = matrices,
        consumers = consumers,
    )

    /**
     * 繪製容器背景與邊框。兩者皆透明時不輸出頂點。整個面板最外層的背景可以換成底圖，不受模板的顏色影響，底部多留放換頁提示的高度。
     *
     * @param isPanel 是否為整個面板最外層的容器，見 [panelContainer]。
     * @param style 背景、邊框顏色與邊框寬度。
     * @param x 容器左上角 X 座標。
     * @param y 容器左上角 Y 座標。
     * @param contentSize 容器內容的寬高。
     * @param alpha 動畫透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供背景及邊框頂點緩衝。
     */
    private fun renderContainer(
        isPanel: Boolean,
        style: PresentationContainerStyle,
        x: Float,
        y: Float,
        contentSize: PresentationNodeSize,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val size = if (isPanel) contentSize.copy(height = contentSize.height + detailHintHeight) else contentSize
        val backgroundAlpha = style.backgroundArgb ushr 24
        if (backgroundAlpha == 0 && style.borderWidth <= 0f) return
        if (backgroundAlpha != 0) {
            if (isPanel) {
                SettlementPanelBackground.draw(
                    left = x,
                    top = y,
                    right = x + size.width,
                    bottom = y + size.height,
                    worldArgb = style.backgroundArgb,
                    alpha = alpha,
                    screenShare = screenShare,
                    z = 0.5f,
                    matrices = matrices,
                    consumers = consumers,
                    // 模板有自己的邊框時不再加上另一圈。
                    outlined = style.borderWidth <= 0f,
                )
            } else {
                val color = WorldPanelRenderer.withAlpha(style.backgroundArgb, backgroundAlpha / 255f * alpha)
                WorldPanelRenderer.drawBackground(x, y, x + size.width, y + size.height, color, 0.5f, matrices, consumers)
            }
        }
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(WorldPanelRenderType.layer)
        fun quad(left: Float, top: Float, right: Float, bottom: Float, argb: Int) {
            val a = (((argb ushr 24) and 0xFF) * alpha).roundToInt()
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            buffer.addVertex(matrix, left, top, 0.5f).setColor(r, g, b, a).finishVertex()
            buffer.addVertex(matrix, right, top, 0.5f).setColor(r, g, b, a).finishVertex()
            buffer.addVertex(matrix, right, bottom, 0.5f).setColor(r, g, b, a).finishVertex()
            buffer.addVertex(matrix, left, bottom, 0.5f).setColor(r, g, b, a).finishVertex()
        }
        if (style.borderWidth > 0f && (style.borderArgb ushr 24) != 0) {
            val w = style.borderWidth
            quad(x, y, x + size.width, y + w, style.borderArgb)
            quad(x, y + size.height - w, x + size.width, y + size.height, style.borderArgb)
            quad(x, y, x + w, y + size.height, style.borderArgb)
            quad(x + size.width - w, y, x + size.width, y + size.height, style.borderArgb)
        }
    }

    /**
     * 繪製最終排名與分數變化。排名列下方的明細區一次條列一位玩家的收付，與流局面板畫法相同：依最後名次輪流，
     * 玩家看著哪一行就顯示哪一行，見 [SettlementBreakdownFocus.update]。面板大小整段不變，會碰到桌面時整個面板墊高。
     *
     * @param entity 提供排名快照及時間軸的結算 entity。
     * @param panel 量測好的排名面板內容與大小。
     * @param local 排名階段開始後已經過的 tick。
     * @param aim 玩家看著與點擊面板上的哪裡，見 [SettlementPanelGaze.aim]。看著的位置在蹲下時才用來停住或挑選明細，
     *   沒蹲下時只用來決定是否顯示 [SettlementInspectHint]。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板、頭像與文字頂點緩衝。
     */
    private fun renderRankingPhase(
        entity: WinSettlementPresentationEntity,
        panel: RankingPanel,
        local: Double,
        aim: SettlementPanelAim,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val rankingTicks = entity.rankingTicks().toDouble()
        val alpha = WorldPanelRenderer.phaseAlpha(local, 0.0, 12.0, rankingTicks, rankingTicks + WinSettlementPresentationEntity.FADE_OUT_TICKS)
        if (alpha <= MIN_VISIBLE_ALPHA) return
        val (layout, linesById, breakdown, turnOrder, areaTop, panelBottom, raise) = panel
        val rankRightX = layout[SettlementRankingColumnId.RANK].right
        val faceLeftX = layout[SettlementRankingColumnId.FACE].left
        val nameLeftX = layout[SettlementRankingColumnId.NAME].left
        val scoreRightX = layout[SettlementRankingColumnId.SCORE].right
        val deltaRightX = layout[SettlementRankingColumnId.DELTA].right
        // 明細區從名次欄的左界開始，不對齊排名列的頭像欄；原因較長時面板跟著變寬。
        val areaFaceLeftX = layout[SettlementRankingColumnId.RANK].left
        val areaNameLeftX = areaFaceLeftX + (nameLeftX - faceLeftX)
        val panelHalfWidth = breakdown.panelHalfWidth
        matrices.pushPose()
        matrices.translate(0f, -raise, 0f)
        val progress = ((local - 35.0) / 48.0).coerceIn(0.0, 1.0)
        val presentation = ScoreRankingPresentation(entity.rankings.map { it.toRankingPlayer() })
        val rows = ScoreRankingAnimation.rows(presentation, progress)
        val snapshotsById = entity.rankings.associateBy { it.playerId }
        val focus = breakdownFocuses.getOrPut(entity) { SettlementBreakdownFocus() }

        // 換名次途中依交錯進度排列，位置連續變化。
        val rowTopById = rows.associate { row ->
            row.player.playerId.toString() to RANKING_FIRST_ROW_Y + RANKING_ROW_HEIGHT * rows.filter { it !== row }.sumOf { other ->
                (row.position - other.position).coerceIn(0.0, 1.0)
            }.toFloat()
        }
        val lookPoint = aim.look
        val inspecting = SettlementPanelGaze.inspecting()
        val gazePoint = lookPoint.takeIf { inspecting }
        val rowAreas = rowTopById.map { (id, top) -> Triple(id, top - ROW_HIT_TOP_MARGIN, top + RANKING_ROW_HEIGHT - ROW_HIT_TOP_MARGIN) }
        // 只有一位玩家有明細時沒有別人可以查看，點在哪裡都算空白處。
        val clickedRow = SettlementPanelGaze.rowAt(aim.clicked, panelHalfWidth, rowAreas).takeIf { SettlementInspectHint.isOffered(turnOrder.map { it.second }) }
        focus.click(count = aim.clickCount, target = clickedRow, turnOrder = turnOrder)
        val prompt = continueClicks.update(
            panel = entity,
            elapsed = local + entity.rankingStartTick(),
            onPlayer = turnOrder.any { it.first == clickedRow && it.second > 0 },
        )
        val gazed = SettlementPanelGaze.rowAt(point = gazePoint, panelHalfWidth = panelHalfWidth, rows = rowAreas)
        // 名稱太長被截短時，游標移上去顯示全文，期間停在同一位玩家。
        val cutLabel = focus.shownAt(local)?.let { shown ->
            SettlementPaymentBreakdown.hoveredCutLabel(textRenderer, linesById[shown].orEmpty(), breakdown, lookPoint, areaTop)
        }
        cutLabel?.let(MouseModeHook::showTooltip)
        val levels = focus.update(
            elapsed = local,
            settledTick = WinSettlementPresentationEntity.RANKING_SETTLED_SOUND_TICKS.toDouble(),
            turnOrder = turnOrder,
            gazed = gazed,
            holding = cutLabel != null || SettlementPanelGaze.within(gazePoint, panelHalfWidth, areaTop - SettlementPaymentBreakdown.AREA_GAP / 2f, panelBottom),
        )
        renderPanel(panelHalfWidth, RANKING_PANEL_TOP, panelBottom, alpha, matrices, consumers)
        if (turnOrder.any { it.second > 0 }) {
            val lastRowRevealedTick = WinSettlementPresentationEntity.RANKING_ROW_START_TICKS +
                (entity.rankings.size - 1) * WinSettlementPresentationEntity.RANKING_ROW_STAGGER_TICKS + RANKING_ROW_REVEAL_TICKS
            SettlementRankingHighlightRenderer.renderDivider(
                panelHalfWidth = panelHalfWidth,
                y = areaTop - SettlementPaymentBreakdown.AREA_GAP / 2f,
                alpha = alpha,
                matrices = matrices,
                consumers = consumers,
                progress = SettlementRankingHighlightRenderer.dividerProgress(local, lastRowRevealedTick),
            )
        }
        draw(Component.translatable(WinSettlementTextKeys.SCORE_RANKING), 0f, -42f, Align.CENTER, color(0xFFD45A, alpha), 1.25f, matrices, consumers)
        val ranks = ScoreRankingAnimation.liveRanks(rows)
        val settledRankings = entity.settledRankings()
        rows.sortedBy { it.player.previousRank }.forEachIndexed { index, row ->
            val reveal = ((local - WinSettlementPresentationEntity.RANKING_ROW_START_TICKS - index * WinSettlementPresentationEntity.RANKING_ROW_STAGGER_TICKS) / RANKING_ROW_REVEAL_TICKS).coerceIn(0.0, 1.0).toFloat()
            if (reveal <= 0f) return@forEachIndexed
            val y = rowTopById.getValue(row.player.playerId.toString())
            val rowAlpha = alpha * reveal
            val snapshot = snapshotsById.getValue(row.player.playerId.toString())
            SettlementRankingHighlightRenderer.renderFocus(panelHalfWidth, y, rowAlpha * (levels[snapshot.playerId] ?: 0f), matrices, consumers)
            val settledEffect = SettlementRankingSettledEffect.resolve(
                elapsed = local,
                settledTick = WinSettlementPresentationEntity.RANKING_SETTLED_SOUND_TICKS.toDouble(),
                rankChanged = snapshot in settledRankings,
            )
            SettlementRankingHighlightRenderer.render(
                panelHalfWidth = panelHalfWidth,
                y = y,
                alpha = rowAlpha,
                effect = settledEffect,
                matrices = matrices,
                consumers = consumers,
            )
            matrices.pushPose()
            matrices.translate(0f, y, 0f)
            matrices.scale(settledEffect.rowScale, settledEffect.rowScale, 1f)
            matrices.pushPose()
            matrices.translate(rankRightX, 0f, 0f)
            matrices.scale(settledEffect.rankScale, settledEffect.rankScale, 1f)
            draw(
                text = Component.literal(ranks.getValue(row.player.playerId).toString()),
                x = 0f,
                y = 0f,
                align = Align.RIGHT,
                color = color(SettlementRankingHighlightRenderer.mixRgb(0xFFD45A, 0xFFFFFF, settledEffect.rankWhiteness), rowAlpha),
                scale = 1f,
                matrices = matrices,
                consumers = consumers,
            )
            matrices.popPose()
            renderRankingPortrait(snapshot, faceLeftX, WorldPanelRenderer.iconTopCenteredOnText(0f, PresentationLayoutSolver.FACE_SIZE), rowAlpha, matrices, consumers)
            draw(Component.literal(fitPlayerName(playerName(row.player.playerId.toString()))), nameLeftX, 0f, Align.LEFT, color(0xFFFFFF, rowAlpha), 1f, matrices, consumers)
            draw(Component.literal(row.score.toString()), scoreRightX, 0f, Align.RIGHT, color(0xFFF3C4, rowAlpha), 1f, matrices, consumers)
            SettlementPaymentBreakdown.drawTotalDelta(textRenderer, row.delta, deltaRightX, rowAlpha, matrices, consumers)
            matrices.popPose()
        }
        levels.forEach { (playerId, level) ->
            val areaAlpha = alpha * SettlementPaymentBreakdown.areaAlpha(level)
            if (areaAlpha <= MIN_VISIBLE_ALPHA) return@forEach
            val snapshot = snapshotsById.getValue(playerId)
            matrices.pushPose()
            matrices.translate(0f, areaTop, 0f)
            renderRankingPortrait(snapshot, areaFaceLeftX, WorldPanelRenderer.iconTopCenteredOnText(0f, PresentationLayoutSolver.FACE_SIZE), areaAlpha, matrices, consumers)
            draw(Component.literal(fitPlayerName(playerName(playerId))), areaNameLeftX, 0f, Align.LEFT, color(AREA_NAME_RGB, areaAlpha), 1f, matrices, consumers)
            SettlementPaymentBreakdown.drawLines(
                font = textRenderer,
                lines = linesById.getValue(playerId),
                nameLeftX = areaNameLeftX,
                columns = breakdown,
                alpha = areaAlpha,
                matrices = matrices,
                consumers = consumers,
            )
            matrices.popPose()
        }
        focus.indicator?.let { SettlementRankingHighlightRenderer.renderIndicator(it, deltaRightX, areaTop, alpha, matrices, consumers) }
        val inspectable = SettlementInspectHint.isOffered(turnOrder.map { it.second }) &&
            !inspecting &&
            focus.pinned == null &&
            SettlementPanelGaze.within(lookPoint, panelHalfWidth, RANKING_PANEL_TOP, panelBottom)
        SettlementInspectHint.render(textRenderer, SettlementInspectHint.text(inspectable, prompt), panelHalfWidth, panelBottom, alpha, matrices, consumers)
        matrices.popPose()
    }

    /**
     * 排名面板的內容與大小。
     *
     * @property layout 排名各欄的位置。
     * @property linesById 每位玩家的收付明細。
     * @property breakdown 明細區各欄的位置，也決定面板寬度。
     * @property turnOrder 輪流展開明細的玩家與行數。
     * @property areaTop 明細區上緣。
     * @property panelBottom 面板下界，還沒有往上移。
     * @property raise 內容往上移多少，避免碰到桌面。
     */
    private data class RankingPanel(
        val layout: SettlementRankingLayout,
        val linesById: Map<String, List<SettlementPaymentBreakdown.Line>>,
        val breakdown: SettlementPaymentBreakdown.Columns,
        val turnOrder: List<Pair<String, Int>>,
        val areaTop: Float,
        val panelBottom: Float,
        val raise: Float,
    ) {
        /** 面板往上移之後佔用的範圍。 */
        val bounds: SettlementPanelPlacement.Bounds
            get() = SettlementPanelPlacement.Bounds(halfWidth = breakdown.panelHalfWidth, top = RANKING_PANEL_TOP - raise, bottom = panelBottom - raise)
    }

    /**
     * 量測排名面板。明細區以最多行的玩家計算，整段播放期間面板大小不變。
     *
     * 固定在畫面上時加寬到與贏家詳情一樣寬，換頁時左右邊緣不動，太長的收付名稱截短。
     *
     * @param rankings 依名次排列的玩家結算資料。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @param continueOffered 底部留位置放換頁提示。
     * @return 面板的內容與大小。
     */
    private fun measureRankingPanel(rankings: List<WinSettlementRankingSnapshot>, screenShare: Float, continueOffered: Boolean): RankingPanel {
        val natural = measureRankingLayout(rankings, minPanelHalfWidth = 0f)
        val layout = if (screenShare > 0f) {
            measureRankingLayout(rankings, minPanelHalfWidth = Mth.lerp(screenShare, natural.panelHalfWidth, maxOf(natural.panelHalfWidth, DETAIL_BOUNDS.halfWidth)))
        } else {
            natural
        }
        // 明細區從名次欄的左界開始，不對齊排名列的頭像欄；原因較長時面板跟著變寬。
        val areaNameLeftX = layout[SettlementRankingColumnId.RANK].left + layout[SettlementRankingColumnId.NAME].left - layout[SettlementRankingColumnId.FACE].left
        val linesById = rankings.associate { it.playerId to SettlementPaymentBreakdown.lines(it.paymentReasons, indicatorTextResolver) }
        val turnOrder = WinSettlementPresentationEntity.breakdownTurnOrder(rankings)
        val rowsBottom = RANKING_FIRST_ROW_Y + rankings.size * RANKING_ROW_HEIGHT
        val maxLineCount = turnOrder.maxOfOrNull { it.second } ?: 0
        val hintHeight = if (continueOffered || SettlementInspectHint.isOffered(turnOrder.map { it.second })) SettlementInspectHint.bandHeight() else 0f
        val panelBottom = rowsBottom + SettlementPaymentBreakdown.areaHeight(maxLineCount) + hintHeight + RANKING_PANEL_BOTTOM_PADDING
        return RankingPanel(
            layout = layout,
            linesById = linesById,
            breakdown = SettlementPaymentBreakdown.columns(
                font = textRenderer,
                lines = linesById.values.flatten(),
                nameLeftX = areaNameLeftX,
                deltaRightX = layout[SettlementRankingColumnId.DELTA].right,
                panelHalfWidth = layout.panelHalfWidth,
                panelPadding = PANEL_PADDING,
                screenShare = screenShare,
            ),
            turnOrder = turnOrder,
            areaTop = rowsBottom + SettlementPaymentBreakdown.AREA_GAP,
            panelBottom = panelBottom,
            raise = SettlementPanelLift.raise(panelBottom, WinSettlementPresentationEntity.STAGE_HEIGHT_ABOVE_TABLE + PANEL_ORIGIN_HEIGHT, SCALE),
        )
    }

    /**
     * 繪製只列分數變化的小面板：沒有標題、名次與排序動畫，分數有變的玩家各佔一行頭像、名稱與分數變化，得分多的在上。
     *
     * @param entity 提供排名快照及時間軸的結算 entity。
     * @param elapsed 面板出現後已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板、頭像與文字頂點緩衝。
     */
    private fun renderCompactPanel(entity: WinSettlementPresentationEntity, elapsed: Double, matrices: PoseStack, consumers: MultiBufferSource) {
        // 下一面板提早出現時結束時間會縮短，淡出跟著提早。
        val duration = (entity.endGameTime - entity.startGameTime).toDouble()
        val alpha = WorldPanelRenderer.phaseAlpha(
            value = elapsed,
            inStart = 0.0,
            inEnd = minOf(WinSettlementPresentationEntity.COMPACT_FADE_IN_TICKS.toDouble(), duration / 2.0),
            outStart = maxOf(duration - WinSettlementPresentationEntity.COMPACT_FADE_OUT_TICKS, duration / 2.0),
            outEnd = duration,
        )
        if (alpha <= MIN_VISIBLE_ALPHA) return
        val players = entity.rankings
            .filter { it.currentScore != it.previousScore }
            .sortedWith(compareByDescending<WinSettlementRankingSnapshot> { it.currentScore.toLong() - it.previousScore }.thenBy { it.seatIndex })
        if (players.isEmpty()) return
        val names = players.associate { it.playerId to fitPlayerName(playerName(it.playerId)) }
        val nameWidth = names.values.maxOf { textRenderer.width(it) }.toFloat()
        val deltaWidth = SettlementPaymentBreakdown.deltaColumnWidth(players.maxOf { textRenderer.width(SettlementRankingLayout.formatDelta(it.currentScore.toLong() - it.previousScore)) }.toFloat())
        val faceSize = PresentationLayoutSolver.FACE_SIZE
        val contentWidth = faceSize + COMPACT_COLUMN_GAP + nameWidth + COMPACT_DELTA_GAP + deltaWidth
        val halfWidth = contentWidth / 2f + COMPACT_PADDING
        val faceLeftX = -contentWidth / 2f
        val nameLeftX = faceLeftX + faceSize + COMPACT_COLUMN_GAP
        val deltaRightX = contentWidth / 2f
        val top = -players.size * COMPACT_ROW_HEIGHT / 2f
        renderPanel(halfWidth, top - COMPACT_PADDING / 2f, top + players.size * COMPACT_ROW_HEIGHT + COMPACT_PADDING / 2f, alpha, matrices, consumers)
        players.forEachIndexed { index, player ->
            val textTop = top + index * COMPACT_ROW_HEIGHT + (COMPACT_ROW_HEIGHT - WorldPanelRenderer.VISIBLE_TEXT_HEIGHT) / 2f
            renderRankingPortrait(player, faceLeftX, WorldPanelRenderer.iconTopCenteredOnText(textTop, faceSize), alpha, matrices, consumers)
            draw(Component.literal(names.getValue(player.playerId)), nameLeftX, textTop, Align.LEFT, color(0xFFFFFF, alpha), 1f, matrices, consumers)
            matrices.pushPose()
            matrices.translate(0f, textTop, 0f)
            SettlementPaymentBreakdown.drawTotalDelta(textRenderer, player.currentScore.toLong() - player.previousScore, deltaRightX, alpha, matrices, consumers)
            matrices.popPose()
        }
    }

    /**
     * 依排名文字的實際像素寬度量測欄位，包含分數與增減。
     *
     * @param players 所有排名玩家快照。
     * @param minPanelHalfWidth 面板半寬至少多少。
     * @return 排名列共用的水平欄位版面。
     */
    private fun measureRankingLayout(players: List<WinSettlementRankingSnapshot>, minPanelHalfWidth: Float): SettlementRankingLayout {
        val (scoreWidth, plainDeltaWidth) = SettlementRankingLayout.scoreColumnWidths(players.map { it.previousScore to it.currentScore }, textRenderer::width)
        return SettlementRankingLayout.arrange(
            columns = SettlementRankingLayout.standardColumns(
                faceSize = PresentationLayoutSolver.FACE_SIZE,
                scoreWidth = scoreWidth,
                deltaWidth = SettlementPaymentBreakdown.deltaColumnWidth(plainDeltaWidth),
            ),
            panelPadding = PANEL_PADDING,
            minPanelHalfWidth = minPanelHalfWidth,
        )
    }

    /**
     * 將玩家名稱裁切至排名欄位的固定最大寬度。
     *
     * @param name 原始玩家名稱。
     * @return 可放入名稱欄的文字。
     */
    private fun fitPlayerName(name: String): String = WorldPanelRenderer.fitText(textRenderer, name, SettlementRankingLayout.NAME_MAX_WIDTH)

    /**
     * 將同步排名快照轉成共用分數動畫模型。
     *
     * @return 含玩家、分數與名次變化的動畫資料。
     */
    private fun WinSettlementRankingSnapshot.toRankingPlayer() = ScoreRankingPlayer(parseCanonicalUuid(playerId), seatIndex, isAi, previousScore, currentScore, previousRank, currentRank)

    /**
     * 依目前結算所屬桌子解析玩家顯示名稱。
     *
     * @param id 玩家 ID。
     * @return 共用名稱解析器提供的顯示名稱。
     */
    private fun playerName(id: String): String = playerNames.resolve(currentTableId, id)

    /**
     * 繪製排名階段使用的半透明黑色面板。
     *
     * @param halfWidth 面板半寬。
     * @param top 面板上緣 Y 座標。
     * @param bottom 面板下緣 Y 座標。
     * @param alpha 面板透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板頂點緩衝。
     */
    private fun renderPanel(halfWidth: Float, top: Float, bottom: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        SettlementPanelBackground.draw(
            left = -halfWidth,
            top = top,
            right = halfWidth,
            bottom = bottom,
            worldArgb = WorldPanelRenderer.withAlpha(0x000000, 0.78f),
            alpha = alpha,
            screenShare = screenShare,
            z = 0.5f,
            matrices = matrices,
            consumers = consumers,
        )
    }

    /**
     * 在模板版面指定中心繪製一張牌面。
     *
     * @param asset 牌面資產 key。
     * @param cx 牌面中心 X 座標。
     * @param cy 牌面中心 Y 座標。
     * @param width 牌面寬度。
     * @param height 牌面高度。
     * @param alpha 牌面透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供牌面頂點緩衝。
     * @param appearance 規則的牌組外觀，決定牌體與未知牌面材質。
     */
    private fun renderTile(
        asset: String,
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        appearance: MinecraftTileSetAppearanceDefinition,
    ) {
        tileFaceRenderer.renderWorldPanel(asset, cx, cy, width, height, alpha, 0f, matrices, consumers, appearance)
    }

    /**
     * 依指定水平對齊方式、顏色與縮放繪製文字。
     *
     * @param text 要繪製的文字。
     * @param x 對齊錨點 X 座標。
     * @param y 文字基準 Y 座標。
     * @param align 文字相對錨點的水平對齊方式。
     * @param color 文字 ARGB 顏色。
     * @param scale 文字縮放倍率。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供文字頂點緩衝。
     */
    private fun draw(text: Component, x: Float, y: Float, align: Align, color: Int, scale: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        matrices.pushPose()
        matrices.translate(x, y, 0f)
        matrices.scale(scale, scale, 1f)
        val width = textRenderer.width(text).toFloat()
        val localX = when (align) {
            Align.LEFT -> 0f
            Align.CENTER -> -width / 2f
            Align.RIGHT -> -width
        }
        textRenderer.drawInBatch(text, localX, 0f, color, false, matrices.last().pose(), consumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
        matrices.popPose()
    }

    /**
     * 將 RGB 顏色與動畫透明度合成 ARGB。
     *
     * @param rgb 不含 alpha 的 RGB 顏色。
     * @param alpha 動畫透明度。
     * @return 合成後的 ARGB 顏色。
     */
    private fun color(rgb: Int, alpha: Float) = WorldPanelRenderer.withAlpha(rgb, alpha)

    /** 繪製不使用單一材質。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: WinSettlementPresentationEntity): ResourceLocation = InventoryMenu.BLOCK_ATLAS

    /** 文字相對水平錨點的對齊方式。 */
    private enum class Align {
        /** 錨點為文字左緣。 */
        LEFT,

        /** 錨點為文字中心。 */
        CENTER,

        /** 錨點為文字右緣。 */
        RIGHT,
    }

    private companion object {
        /** 只適用於部分付款者的條目右側數值顏色。 */
        const val CONDITIONAL_TRAILING_ARGB: Int = 0xFF5FB8F0.toInt()

        const val SCALE = 0.02f
        const val PANEL_PADDING = 12f
        const val MIN_VISIBLE_ALPHA = 0.02f

        /** 排名第一列的位置。 */
        const val RANKING_FIRST_ROW_Y = -20f

        /** 面板原點在舞台上方的高度。 */
        const val PANEL_ORIGIN_HEIGHT = 0.55

        /** 贏家詳情面板最大的範圍，內容較少時大小仍以它計算，換贏家時文字大小不變。 */
        val DETAIL_BOUNDS = SettlementPanelPlacement.Bounds(
            halfWidth = PresentationLayoutSolver.MAX_WIDTH / 2f,
            top = -PresentationLayoutSolver.MAX_HEIGHT / 2f,
            bottom = PresentationLayoutSolver.MAX_HEIGHT / 2f,
        )

        /** 排名面板最後一行下方的留白。 */
        const val RANKING_PANEL_BOTTOM_PADDING = 8f

        /** 排行面板的上界。 */
        const val RANKING_PANEL_TOP = -55f

        /** 判斷視線落在哪一行時，每一行往上多算的範圍，涵蓋文字上方的留白。 */
        const val ROW_HIT_TOP_MARGIN = 4f

        /** 排名每一行滑進來的時間。 */
        const val RANKING_ROW_REVEAL_TICKS = 6.0

        /** 箭頭頭部長度相對高度的比例。 */
        const val ARROW_HEAD_LENGTH_RATIO = 0.6f

        /** 箭身粗細相對箭頭高度的比例。 */
        const val ARROW_SHAFT_THICKNESS_RATIO = 0.3f

        /** 箭頭的 Z 座標，位於面板底色之上、文字之下。 */
        const val ARROW_Z = 0.25f

        /** 明細區開頭玩家名稱的顏色。 */
        const val AREA_NAME_RGB = 0xFFE08A

        /** 排名列名稱那一行佔用的高度。 */
        const val RANKING_ROW_HEIGHT = 16f

        /** 小面板每位玩家一行的高度。 */
        const val COMPACT_ROW_HEIGHT = 14f

        /** 小面板內容與面板邊緣的距離。 */
        const val COMPACT_PADDING = 6f

        /** 小面板頭像與名稱的間距。 */
        const val COMPACT_COLUMN_GAP = 4f

        /** 小面板名稱與分數變化的最小間距。 */
        const val COMPACT_DELTA_GAP = 10f
    }
}
