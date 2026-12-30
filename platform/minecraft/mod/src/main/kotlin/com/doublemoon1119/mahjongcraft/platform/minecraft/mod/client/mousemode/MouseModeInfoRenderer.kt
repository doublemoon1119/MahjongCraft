package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.HandReadinessRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.playerInfoDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelBreakdownStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.gameProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.shownChangesFor
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式中畫在畫面邊緣的本局資訊與各家資訊，代替飄在牌桌上方的面板。
 *
 * - 各家資訊的方向與從鏡頭看過去的相同。玩家可以在 HUD 位置編輯器調整每一個的位置，預設讓開各家的外觀。
 * - 與已經放好的資訊重疊時往下讓開。
 * - 輪到的那一家外面圍一圈亮黃色的框。
 * - 玩家在空白處按住左鍵時，其他各家的分數改為與自己的分差。
 * - 牌牆中翻開的牌排在本局資訊的文字下方，牌牆藏起來時也看得到。
 * - 胡大牌演出與結算期間漸漸淡出，之後再淡入。進入與離開時跟著鏡頭淡入淡出。
 * - 旁觀看得到各家手牌的對局時，列出各家聽的牌，可以在設定中關閉。
 * - 不受面板顯示設定影響，因為在這個鏡頭下看不到牌桌上方的面板。
 *
 * @property camera 滑鼠模式的鏡頭。
 * @property roundInfo 提供本局資訊的文字。
 * @property playerInfo 牌桌上方的玩家資訊面板，期間不畫。
 * @property panels 畫出本局資訊與各家資訊。
 * @property indicatorTexts 將分數增減的原因轉成文字與顏色。
 * @property displayNames 解析各家顯示的名稱。
 * @property automaticControls 畫面左側的自動操作清單，各家的資訊要讓開它。
 * @property positions 各個 HUD 的位置。
 * @property wall 找出牌牆中翻開的牌。
 * @property appearances 牌組外觀。
 * @property stateStore 提供旁觀時各家聽的牌。
 * @property waitRows 排出各家聽的牌。
 * @property configStore 提供是否顯示聽的牌的設定。
 * @property clock 計算淡入淡出的時鐘。
 */
class MouseModeInfoRenderer(
    private val camera: MouseModeCamera,
    private val roundInfo: RoundInfoPanelRenderer,
    private val playerInfo: PlayerInfoPanelRenderer,
    private val panels: MouseModeInfoPanels,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val displayNames: ClientPlayerDisplayNameResolver,
    private val automaticControls: AutomaticControlStatusHudRenderer,
    private val positions: MouseModeHudPositions,
    private val wall: MouseModeWall,
    private val appearances: ClientTileAppearanceResolver,
    private val stateStore: ClientMahjongStateStore,
    private val waitRows: HandReadinessRows,
    private val configStore: MahjongClientConfigStore,
    private val clock: RealTimeClientMonotonicClock,
) {
    /** 正在顯示的牌桌與自己的座位。沒有顯示時為 null。 */
    private var seat: MouseModeSeat? = null

    /** 演出與結算期間為 0，平時為 1，之間是正在淡入淡出。 */
    var visibility = 1.0
        private set

    /** 上一幀的時間。沒有顯示時為 null。 */
    private var lastFrame: Duration? = null

    /** 最近一幀的縮放。 */
    private var scale = MouseModePanelScale.FULL

    /** 最近一幀各家資訊框縮放前的範圍，以座位索引為鍵。 */
    private val boxAreas = mutableMapOf<Int, ScreenRectangle>()

    /**
     * 游標在哪一家的資訊框上。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 座位索引。不在資訊框上時為 null。
     */
    fun seatAt(mouseX: Double, mouseY: Double): Int? = boxAreas.entries.firstOrNull { (_, area) -> scale.covers(area, mouseX, mouseY) }?.key

    /** 最近一幀各家資訊框縮放前的範圍，以畫面上的方向為鍵。 */
    private val sideAreas = mutableMapOf<MouseModeHudElement, ScreenRectangle>()

    /**
     * 畫面上正在顯示的資訊的範圍，包含自動操作清單。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 各個資訊的範圍，沒有顯示的不包含在內。
     */
    fun shownAreas(screenWidth: Int, screenHeight: Int): Map<MouseModeHudElement, ScreenRectangle> = buildMap {
        roundArea?.let { put(MouseModeHudElement.ROUND_INFO, scale.toScreen(it)) }
        automaticArea(screenWidth, screenHeight)?.let { put(MouseModeHudElement.AUTOMATIC_CONTROL, it) }
        putAll(sideAreas.mapValues { (_, area) -> scale.toScreen(area) })
    }

    /** 自動操作清單的範圍。沒有顯示時為 null。 */
    private fun automaticArea(screenWidth: Int, screenHeight: Int): ScreenRectangle? = automaticControls.currentPanel(screenWidth, screenHeight)?.layout?.bounds
        ?.let { ScreenRectangle(it.left, it.top, it.width, it.height) }

    /** 最近一幀本局資訊縮放前的範圍。沒有顯示時為 null。 */
    private var roundArea: ScreenRectangle? = null

    /**
     * 游標是否在任何一個資訊框上，這時點擊不會點到後面的牌桌。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在資訊框上時為 true。
     */
    fun covers(mouseX: Double, mouseY: Double): Boolean = roundArea?.let { scale.covers(it, mouseX, mouseY) } == true || seatAt(mouseX, mouseY) != null

    /**
     * 一家資訊框的中心，供自動測試把游標放在上面。
     *
     * @param seatIndex 座位索引。
     * @return 中心的 GUI 座標。沒有顯示時為 null。
     */
    fun boxCenter(seatIndex: Int): Pair<Int, Int>? = boxAreas[seatIndex]?.let(scale::toScreen)?.let { (it.left() + it.right()) / 2 to (it.top() + it.bottom()) / 2 }

    /** 讓牌桌上方的面板在期間不畫。只能在用戶端初始化時呼叫一次。 */
    fun register() {
        val replaced = { seat?.tableId?.takeIf { camera.isAway } }
        roundInfo.replacedTable = replaced
        playerInfo.replacedTable = replaced
    }

    /**
     * 指定要顯示哪張牌桌、從哪個座位看。離開後鏡頭回到玩家的視角之前繼續顯示同一張。
     *
     * @param seat 牌桌與座位。
     */
    fun show(seat: MouseModeSeat) {
        this.seat = seat
    }

    /**
     * 繪製這一幀的資訊。
     *
     * @param context 本次 GUI 繪製環境。
     */
    fun render(context: GuiGraphics) {
        boxAreas.clear()
        sideAreas.clear()
        roundArea = null
        val shown = seat ?: return
        if (!camera.isAway) {
            seat = null
            lastFrame = null
            visibility = 1.0
            return
        }
        if (Minecraft.getInstance().options.hideGui) return
        val entities = Minecraft.getInstance().level?.entitiesForRendering() ?: return
        val round = entities.firstOrNull { it is MahjongRoundInfoEntity && it.managedTableId == shown.tableId } as? MahjongRoundInfoEntity
        val players = entities.firstOrNull { it is MahjongPlayerInfoEntity && it.managedTableId == shown.tableId } as? MahjongPlayerInfoEntity
        val status = entities.firstOrNull { it is MahjongTableStatusEntity && it.managedTableId == shown.tableId } as? MahjongTableStatusEntity
        fade(visible = players?.isInvisible == false)
        val opacity = (visibility * camera.progress).toFloat()
        if (opacity < MINIMUM_OPACITY) return
        context.setColor(1f, 1f, 1f, opacity)
        RenderSystem.enableBlend()
        scale = MouseModePanelScale.current(context.guiWidth(), context.guiHeight())
        context.pose().pushPose()
        context.pose().scale(scale.factor, scale.factor, 1f)
        val screen = scale.inside(ScreenRectangle(0, 0, context.guiWidth(), context.guiHeight()))
        roundArea = round?.let {
            val tiles = wall.indicatorAssetKeys(Minecraft.getInstance(), shown.tableId, it.maximumFaceUpWallTiles)
            panels.drawRound(
                context = context,
                round = MouseModeInfoPanels.Round(texts = roundInfo.texts(it.lines, it.offlinePaused), tiles = tiles),
                bounds = screen,
                appearance = appearances.resolve(shown.tableId),
            )
        }
        if (players != null) drawPlayers(context, players, shown, screen, status?.turnSeat, drawsIcons = opacity >= ICON_OPACITY)
        context.pose().popPose()
        context.setColor(1f, 1f, 1f, 1f)
    }

    /**
     * 往完全顯示或完全消失前進一幀。
     *
     * @param visible 現在是否應該顯示。
     */
    private fun fade(visible: Boolean) {
        val now = clock.now()
        val step = (now - (lastFrame ?: now)) / FADE_TIME
        lastFrame = now
        visibility = (visibility + if (visible) step else -step).coerceIn(0.0, 1.0)
    }

    /**
     * 自動操作清單的位置，不與本局資訊重疊。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param width 清單的寬度。
     * @param height 清單的高度。
     * @return 清單的範圍。
     */
    fun automaticControlArea(screenWidth: Int, screenHeight: Int, width: Int, height: Int): ScreenRectangle = MouseModeHudLayout(
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        config = positions.current,
    ).place(MouseModeHudElement.AUTOMATIC_CONTROL, width, height, listOfNotNull(roundArea?.let(scale::toScreen)))

    /**
     * 版面編輯器中範例內容的大小。
     *
     * @param element 本局資訊或某一家的資訊。
     * @return 寬度與高度。
     */
    internal fun previewSize(element: MouseModeHudElement): Pair<Int, Int> {
        if (element == MouseModeHudElement.ROUND_INFO) return panels.roundSize(previewRound())
        return panels.boxSize(previewBox(element))
    }

    /**
     * 在版面編輯器中畫出範例內容。
     *
     * @param context 本次 GUI 繪製環境。
     * @param element 本局資訊或某一家的資訊。
     * @param area 範圍，大小與 [previewSize] 相同。
     * @param screen 整個畫面的範圍，與 [area] 使用相同的座標。
     */
    internal fun renderPreview(context: GuiGraphics, element: MouseModeHudElement, area: ScreenRectangle, screen: ScreenRectangle) {
        if (element == MouseModeHudElement.ROUND_INFO) {
            panels.drawRoundAt(context, previewRound(), area, appearances.resolve(seat?.tableId))
            return
        }
        // 按鈕的範例是鳴左邊玩家打出的牌。
        val hasTurn = element == MouseModeHudElement.PLAYER_LEFT
        panels.drawBox(context = context, box = previewBox(element), area = area, hasTurn = hasTurn, drawsIcons = true, screen = screen)
    }

    /** 範例的本局資訊。 */
    private fun previewRound(): MouseModeInfoPanels.Round = MouseModeInfoPanels.Round(
        texts = roundInfo.texts(
            lines = listOf(
                RoundInfoLine(BuiltInRoundInfoLineKeys.ROUND_NUMBER, listOf(RoundInfoArgument.Number(MouseModeInfoPreview.ROUND_NUMBER))),
                RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(MouseModeInfoPreview.WALL_REMAINING))),
            ),
            offlinePaused = false,
        ),
        tiles = MouseModeWall.withFaceDown(listOf(MouseModeInfoPreview.INDICATOR), MouseModeInfoPreview.MAXIMUM_INDICATORS),
    )

    /**
     * 範例的一家資訊。自己的名稱與頭像是目前的玩家，其他家是 AI。
     *
     * @param element 要示範的那一家。
     * @return 資訊框的內容。
     */
    private fun previewBox(element: MouseModeHudElement): MouseModeInfoPanels.Box {
        val profile = Minecraft.getInstance().gameProfile
        val side = PREVIEW_PLAYERS.indexOf(element)
        val name = if (side == 0) profile.name else "AI $side"
        val player = MahjongPlayerInfoEntry(
            playerId = if (side == 0) profile.id.toKotlinUuid() else Uuid.fromLongs(0L, side.toLong()),
            playerName = name,
            isAi = side != 0,
            seatIndex = side,
            seatWind = Wind.entries[side],
            score = PREVIEW_SCORE,
            indicators = emptyList(),
        )
        return MouseModeInfoPanels.Box(player = player, name = name, isDealer = side == 0, rows = emptyList(), historyMatchId = null)
    }

    /**
     * 畫各家的資訊，並記下各自的範圍。
     *
     * @param context 本次 GUI 繪製環境。
     * @param entity 各家的公開資訊。
     * @param seat 牌桌與自己的座位。
     * @param screen 整個畫面縮放前的範圍。
     * @param turnSeat 輪到的座位。沒有時為 null。
     * @param drawsIcons 是否畫物品圖示。圖示不會變透明，淡出時先不畫。
     */
    private fun drawPlayers(
        context: GuiGraphics,
        entity: MahjongPlayerInfoEntity,
        seat: MouseModeSeat,
        screen: ScreenRectangle,
        turnSeat: Int?,
        drawsIcons: Boolean,
    ) {
        val players = entity.players
        if (seat.seatIndex !in players.indices) return
        panels.drawPlayers(
            context = context,
            boxes = players.map { box(it, entity) },
            playerCount = players.size,
            ownSeat = seat.seatIndex,
            bounds = screen,
            occupied = listOfNotNull(roundArea, automaticArea(context.guiWidth(), context.guiHeight())?.let(scale::around)),
            turnSeat = turnSeat,
            drawsIcons = drawsIcons,
            movesUp = true,
            screen = screen,
            ownScore = players[seat.seatIndex].score.takeIf { (Minecraft.getInstance().screen as? MouseModeScreen)?.comparesScores == true },
        ).forEach { drawn ->
            boxAreas[drawn.seatIndex] = drawn.area
            sideAreas[drawn.element] = drawn.area
        }
    }

    /**
     * 整理一家要顯示的內容。
     *
     * @param player 這一家。
     * @param entity 所屬的公開資訊。
     * @return 資訊框的內容。
     */
    private fun box(player: MahjongPlayerInfoEntry, entity: MahjongPlayerInfoEntity): MouseModeInfoPanels.Box {
        val changes = entity.scoreChanges.shownChangesFor(player.seatIndex, entity.level().gameTime).map { (reasonId, delta) ->
            val (label, color) = indicatorTexts.resolve(PublicPlayerIndicator(reasonId))
            MouseModeInfoPanels.Row(
                label = label,
                color = OPAQUE or WorldPanelBreakdownStyle.dim(color and RGB),
                amount = panels.signedScore(delta.toLong()),
            )
        }
        val name = playerInfoDisplayName(player) { id: Uuid ->
            displayNames.resolve(tableId = entity.managedTableId, playerId = id.toString(), isAiHint = true)
        }
        return panels.box(
            player = player,
            name = name,
            isDealer = entity.dealerPlayerId == player.playerId,
            firstRows = changes,
            readiness = entity.managedTableId?.let { waitsOf(it, player.playerId) }?.let(waitRows::rows).orEmpty(),
        )
    }

    /**
     * 旁觀時一家聽的牌。
     *
     * @param tableId 牌桌識別碼。
     * @param playerId 這一家的玩家。
     * @return 手牌分析。沒有聽牌、不能看或關閉顯示時為 null。
     */
    fun waitsOf(tableId: Uuid, playerId: Uuid): HandReadinessSnapshot? = stateStore.spectatorHandAnalysis(tableId)
        ?.takeIf { configStore.current.mouseMode.waitsEnabled }
        ?.readiness?.get(playerId)

    private companion object {
        /** 範例的各家，自己在第一個。 */
        val PREVIEW_PLAYERS: List<MouseModeHudElement> = listOf(
            MouseModeHudElement.PLAYER_SELF,
            MouseModeHudElement.PLAYER_RIGHT,
            MouseModeHudElement.PLAYER_ACROSS,
            MouseModeHudElement.PLAYER_LEFT,
        )

        /** 範例的分數。 */
        const val PREVIEW_SCORE: Int = 25_000

        /** 完全淡入或淡出的時間。 */
        val FADE_TIME: Duration = 300.milliseconds

        /** 低於這個不透明度時不畫。原版會把幾乎透明的文字畫成不透明。 */
        const val MINIMUM_OPACITY: Float = 0.05f

        /** 至少這麼不透明時才畫物品圖示。 */
        const val ICON_OPACITY: Float = 0.5f

        /** 顏色中的不透明部分。 */
        const val OPAQUE: Int = 0xFF000000.toInt()

        /** 顏色中的 RGB 部分。 */
        const val RGB: Int = 0xFFFFFF
    }
}
