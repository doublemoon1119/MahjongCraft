package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInExhaustiveDrawSettlementStatusIds
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.smoothStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementRankingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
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
import net.minecraft.util.Mth
import net.minecraft.world.inventory.InventoryMenu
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

    /** 排名頁。 */
    private val rankingPage = SettlementRankingPage(
        font = textRenderer,
        portraitRenderer = portraitRenderer,
        indicatorTexts = indicatorTexts,
        style = SettlementRankingPageStyle(panelTop = PANEL_TOP, firstRowY = FIRST_ROW_Y, panelPadding = PANEL_PADDING, rankRgb = 0xFFD86A, revealOffset = 6f),
        playerName = { resolvePlayerName(it) },
    )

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
        if (!entity.displayConfirmed || SettlementPanelPlacement.hiddenWithInterface(entity.managedTableId)) return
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
        val extraTicks = SettlementBreakdownTiming.extraTicks(entity.players.map { it.paymentReasons.size }).toDouble()
        val rankingAlpha = if (hasInformationPhase) {
            WorldPanelRenderer.phaseAlpha(elapsed, 100.0, RANKING_FADE_IN_END, 220.0 + extraTicks, 240.0 + extraTicks)
        } else {
            WorldPanelRenderer.phaseAlpha(elapsed, 40.0, 50.0, 160.0 + extraTicks, 180.0 + extraTicks)
        }
        val panelAlpha = maxOf(informationAlpha, rankingAlpha)
        // 換頁的瞬間兩頁都看不見，點擊仍要照常處理。
        val betweenPages = hasInformationPhase && elapsed in INFORMATION_FADE_OUT_START..RANKING_FADE_IN_END
        if (panelAlpha <= 0f && !betweenPages) return
        val scoreAnimationStart = if (hasInformationPhase) 130.0 else 70.0
        val informationPlayers = informationPlayers(entity.players)
        val continueOffered = continueClicks.isOffered(entity.managedTableId)
        val informationLayout = measureInformationLayout(informationPlayers, continueOffered)
        // 排名列下方的明細區一次顯示一位玩家，排行頁的大小整段不變。聽牌頁與排行頁的背景各照自己的內容決定大小，
        // 換頁的淡出淡入期間平順過渡；會碰到桌面時整個面板墊高。
        // 固定在畫面上時兩頁一樣寬，換頁時左右邊緣不動。
        val screenShare = SettlementPanelPlacement.screenShareOf(entity.managedTableId)
        val rankingPanel = rankingPage.measure(
            players = entity.players,
            continueOffered = continueOffered,
            screenShare = screenShare,
            statuses = entity.players.associate { it.playerId to settlementStatusText(entity.reasonId, it) },
            minPanelHalfWidth = { if (hasInformationPhase) informationLayout.panelHalfWidth * screenShare else 0f },
        )
        val rankingShare = if (hasInformationPhase) {
            smoothStep((elapsed - INFORMATION_FADE_OUT_START) / (RANKING_FADE_IN_END - INFORMATION_FADE_OUT_START)).toFloat()
        } else {
            1f
        }
        val sharedPanelHalfWidth = Mth.lerp(
            if (hasInformationPhase) screenShare else 0f,
            Mth.lerp(rankingShare, informationLayout.panelHalfWidth, rankingPanel.halfWidth),
            maxOf(informationLayout.panelHalfWidth, rankingPanel.halfWidth),
        )
        val sharedPanelBottom = informationLayout.panelBottom + (rankingPanel.bottom - informationLayout.panelBottom) * rankingShare
        val raise = SettlementPanelLift.raise(sharedPanelBottom, ExhaustiveDrawSettlementPresentationEntity.STAGE_HEIGHT_ABOVE_TABLE + PANEL_ORIGIN_HEIGHT, TEXT_SCALE)
        val position = entity.getPosition(tickDelta)
        val placement = SettlementPanelPlacement.of(
            dispatcher = entityRenderDispatcher,
            worldOrigin = position.add(0.0, PANEL_ORIGIN_HEIGHT, 0.0),
            worldScale = TEXT_SCALE,
            tableId = entity.managedTableId,
            bounds = SettlementPanelPlacement.Bounds(halfWidth = sharedPanelHalfWidth, top = PANEL_TOP - raise, bottom = sharedPanelBottom - raise),
        )
        val aim = SettlementPanelGaze.aim(camera = entityRenderDispatcher.camera, tableId = entity.managedTableId, placement = placement, raise = raise)
        val frame = rankingPage.update(
            entity = entity,
            panel = rankingPanel,
            timeline = SettlementRankingTimeline(
                elapsed = elapsed,
                scoreProgress = ((elapsed - scoreAnimationStart) / 40.0).coerceIn(0.0, 1.0),
                settledTick = ExhaustiveDrawSettlementPresentationEntity.rankingSettledSoundTick(hasInformationPhase).toDouble(),
                rowRevealTick = { index -> ExhaustiveDrawSettlementPresentationEntity.rowRevealTick(index, hasInformationPhase).toDouble() },
            ),
            aim = aim,
            // 聽牌頁還沒有排行可以點。
            visible = rankingAlpha > 0f,
            panelHalfWidth = sharedPanelHalfWidth,
            panelBottom = sharedPanelBottom,
            continuePrompt = { onPlayer -> continueClicks.update(entity, elapsed, onPlayer) },
        )

        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            // 面板在世界畫完後才畫，期間其他實體可能已改過目前的桌子，畫之前重新指定。
            currentTableId = entity.managedTableId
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
            rankingPage.render(frame, rankingAlpha, panelMatrices, panelConsumers)
            rankingPage.renderHint(frame, panelAlpha, panelMatrices, panelConsumers)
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
    private fun fitPlayerName(name: String): String = fitClientText(name, NAME_MAX_WIDTH, textRenderer::width)

    /**
     * 依目前桌子與保存身分解析玩家名稱。
     *
     * @param player 玩家結算資料。
     * @return 玩家顯示名稱。
     */
    private fun resolvePlayerName(player: SettlementRankingSnapshot): String = playerNames.resolve(currentTableId, player.playerId, player.isAi)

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
     * 將透明度套用至 RGB 顏色。
     *
     * @param rgb 不含 alpha 的 RGB 顏色。
     * @param alpha 透明度比例。
     * @return 合成後的 ARGB 顏色。
     */
    private fun withAlpha(rgb: Int, alpha: Float): Int = WorldPanelRenderer.withAlpha(rgb, alpha)

    /** 繪製不使用單一材質。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: ExhaustiveDrawSettlementPresentationEntity): Identifier = InventoryMenu.BLOCK_ATLAS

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
