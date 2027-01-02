package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundSlicer
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.BackgroundImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.FULL_BRIGHT_LIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.RoundInfoLineTextBuilder
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TextMarquee
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * 繪製平放在桌面上的局況面板，牌桌上的面板與牌譜回放的場景共用。不需要載入世界。
 *
 * - 外框與中央方塊以斜線在四個角落相連，分成四家。每一家左邊是風位、右邊是分數，朝向坐在那一側的人。
 * - 沒有人坐的一側只有底色與框線。已經胡牌離場的一家文字較暗。
 * - 莊家的風位有橘色底。輪到的一家整塊疊上金色，靠中央的內框線也變成金色，兩者的不透明度一起緩慢變化。
 * - 資源包有提供底圖時以底圖取代底色與框線。底圖以 64 格為一邊，外框與內框的位置固定，見 `docs/contributing/platform/minecraft/presentation.md`。
 * - 固定以最高亮度繪製，暗處仍可閱讀。
 * - 文字太寬時先縮小，縮到仍可閱讀的下限還放不下時逐字捲動。
 *
 * @property configStore 提供面板的顯示設定。
 * @property clock 決定提示明暗與文字捲動進度的時鐘。遊戲暫停時仍會前進，牌譜回放才會動。
 * @param roundInfoLineDisplayRegistry 將資料列 ID 解析為本地化顯示定義。
 * @param tileDisplayNameRegistry 將擴充牌種轉成名稱翻譯。
 * @param tileAssetRegistry 將牌種轉成素材 key。
 * @param tileEmojiRegistry 將素材 key 轉成牌面 emoji。
 */
class TableStatusPanelRenderer(
    private val configStore: MahjongClientConfigStore,
    private val clock: RealTimeClientMonotonicClock,
    roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    tileDisplayNameRegistry: TileDisplayNameRegistry,
    tileAssetRegistry: MinecraftTileAssetRegistry,
    tileEmojiRegistry: TileEmojiRegistry,
) {
    /** 局況文字參數診斷記錄器。 */
    private val logger = mahjongCraftLogger(TableStatusPanelRenderer::class)

    /** 局況資料列文字組合器。 */
    private val lineTextBuilder = RoundInfoLineTextBuilder(
        roundInfoLineDisplayRegistry = roundInfoLineDisplayRegistry,
        tileDisplayNameRegistry = tileDisplayNameRegistry,
        tileAssetRegistry = tileAssetRegistry,
        tileEmojiRegistry = tileEmojiRegistry,
    ) { message -> logger.warn(message) }

    /** 玩家是否要顯示桌面局況面板。 */
    val isEnabled: Boolean
        get() = configStore.current.presentationVisibility.tableStatusEnabled

    /**
     * 繪製面板。
     *
     * @param content 這一幀的內容。
     * @param matrices 目前的模型矩陣，原點在桌面正中央。
     * @param canvas 繪製環境。
     */
    internal fun render(content: TableStatusPanelContent, matrices: PoseStack, canvas: WorldCanvas) {
        val image = InterfaceBackgroundImages.select(InterfaceBackground.WORLD_TABLE_STATUS)?.image
        val hasImage = image != null
        val millis = clock.now().inWholeMilliseconds
        val surface = Canvas(matrices, canvas, millis)
        val pulse = pulseAt(millis.toDouble())
        val seatYaws = seatYaws(content)
        onSide(matrices, yaw = 0f) { drawBase(image, surface) }
        seatYaws.forEachIndexed { seat, yaw ->
            onSide(matrices, yaw) {
                val opacity = content.turnOpacity(seat)
                if (opacity > 0f) drawTurnMarker(pulse, opacity, hasImage, surface)
                if (seat == content.dealerSeat) surface.rect(DEALER_LEFT, DEALER_TOP, DEALER_RIGHT, DEALER_BOTTOM, DEALER_COLOR)
            }
        }
        // 文字在所有底色之後才送出，不會被後畫的半透明圖形蓋住。
        content.seats.zip(seatYaws).forEach { (seat, yaw) -> onSide(matrices, yaw) { drawSeatTexts(seat, surface) } }
        val page = content.page
        if (page is TableStatusPages.Page.Text) onSide(matrices, content.viewerYaw) { drawCenterTexts(page, content.remainingCount, surface) }
    }

    /**
     * 各座位所在一側的轉角。
     *
     * @param content 面板內容。
     * @return 依座位順序的轉角，以南側為 0 度、東側為 90 度。
     */
    private fun seatYaws(content: TableStatusPanelContent): List<Float> {
        if (content.seats.isEmpty()) return emptyList()
        val layout = MahjongTableSeatLayout.forPlayerCount(content.seats.size)
        return content.seats.indices.map { seat ->
            val side = SIDE_ORDER.indexOf(layout.sideOf(seat)) + content.tableFacing.ordinal
            (180f - 90f * side).mod(360f)
        }
    }

    /**
     * 轉到 [yaw] 那一側的平面座標：x 向右、y 朝向坐在那一側的人，負 z 朝上。
     *
     * @param matrices 目前的模型矩陣。
     * @param yaw 以南側為 0 度、東側為 90 度的轉角。
     * @param draw 在轉換後的座標中繪製。
     */
    private inline fun onSide(matrices: PoseStack, yaw: Float, draw: () -> Unit) {
        matrices.pushPose()
        matrices.mulPose(Axis.YP.rotationDegrees(yaw))
        matrices.mulPose(Axis.XP.rotationDegrees(90f))
        matrices.translate(0f, 0f, -BASE_LIFT)
        draw()
        matrices.popPose()
    }

    /**
     * 畫底圖，沒有底圖時畫底色、框線與四個角落的斜線。
     *
     * @param image 資源包提供的底圖。沒有時為 null。
     * @param canvas 繪製環境。
     */
    private fun drawBase(image: BackgroundImage?, canvas: Canvas) {
        if (image != null) {
            canvas.image(image)
            return
        }
        canvas.rect(-HALF, -HALF, HALF, HALF, BASE_COLOR)
        canvas.rect(-INNER, -INNER, INNER, INNER, CENTER_COLOR)
        canvas.frame(HALF, OUTER_LINE, LINE_COLOR)
        canvas.frame(INNER, INNER_LINE, LINE_COLOR)
        repeat(4) { turn ->
            canvas.matrices.pushPose()
            canvas.matrices.mulPose(Axis.ZP.rotationDegrees(45f + 90f * turn))
            canvas.rect(INNER * ROOT_TWO, -DIAGONAL_LINE / 2, (HALF - OUTER_LINE) * ROOT_TWO, DIAGONAL_LINE / 2, LINE_COLOR)
            canvas.matrices.popPose()
        }
    }

    /**
     * 畫「輪到誰」的提示：剛好填滿框線與斜線之間的金色，以及這一家靠中央的金色內框線。
     *
     * @param pulse 目前的亮度。
     * @param opacity 淡入淡出的不透明度。
     * @param hasImage 資源包是否提供底圖，底圖的框線較粗。
     * @param canvas 繪製環境。
     */
    private fun drawTurnMarker(pulse: Float, opacity: Float, hasImage: Boolean, canvas: Canvas) {
        val outer = HALF - if (hasImage) IMAGE_LINE else OUTER_LINE
        val gap = if (hasImage) IMAGE_DIAGONAL_GAP else DIAGONAL_GAP
        val fill = WorldPanelRenderer.withAlpha(TURN_COLOR, (FILL_DIM + (FILL_BRIGHT - FILL_DIM) * pulse) * opacity)
        canvas.quad(gap - INNER, INNER, INNER - gap, INNER, outer - gap, outer, gap - outer, outer, fill)
        val line = WorldPanelRenderer.withAlpha(TURN_COLOR, (LINE_DIM + (1f - LINE_DIM) * pulse) * opacity)
        canvas.rect(-INNER, INNER - if (hasImage) IMAGE_LINE else INNER_LINE, INNER, INNER, line)
    }

    /**
     * 畫一家的風位與分數。
     *
     * @param seat 這一家的資料。
     * @param canvas 繪製環境。
     */
    private fun drawSeatTexts(seat: TableStatusSeat, canvas: Canvas) {
        val color = if (seat.isFinished) FINISHED_TEXT_COLOR else TEXT_COLOR
        val wind = Component.translatable(seat.seatWind.panelKey()).withStyle(ChatFormatting.BOLD)
        canvas.text(wind, WIND_X, SEAT_TEXT_Y, WIND_SCALE, WIND_WIDTH, color)
        canvas.text(Component.literal(seat.score.toString()), SCORE_X, SEAT_TEXT_Y, SCORE_SCALE, SCORE_WIDTH, color)
    }

    /**
     * 畫中央的文字與剩餘張數。
     *
     * @param page 目前的文字頁。
     * @param remainingCount 剩餘張數。沒有時為 null。
     * @param canvas 繪製環境。
     */
    private fun drawCenterTexts(page: TableStatusPages.Page.Text, remainingCount: Int?, canvas: Canvas) {
        page.lines.forEachIndexed { index, line ->
            canvas.text(lineTextBuilder.buildLineText(line), 0f, TITLE_Y + index * TITLE_STEP, TITLE_SCALE, CENTER_WIDTH, TEXT_COLOR)
        }
        if (remainingCount != null) canvas.text(Component.literal(remainingCount.toString()), 0f, COUNT_Y, COUNT_SCALE, CENTER_WIDTH, TEXT_COLOR)
    }

    /** 風位在面板上的翻譯 key。 */
    private fun Wind.panelKey(): String = when (this) {
        Wind.EAST -> MinecraftMessageKeys.TABLE_STATUS_WIND_EAST
        Wind.SOUTH -> MinecraftMessageKeys.TABLE_STATUS_WIND_SOUTH
        Wind.WEST -> MinecraftMessageKeys.TABLE_STATUS_WIND_WEST
        Wind.NORTH -> MinecraftMessageKeys.TABLE_STATUS_WIND_NORTH
    }

    /**
     * 在面板平面上依送出順序疊圖形，文字略高於平面。
     *
     * @property matrices 目前的模型矩陣。
     * @property world 繪製環境。
     * @property millis 目前時間的毫秒數，決定放不下的文字捲動到哪裡。
     */
    private class Canvas(val matrices: PoseStack, private val world: WorldCanvas, private val millis: Long) {
        /** 畫矩形。 */
        fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int) = quad(left, top, right, top, right, bottom, left, bottom, color)

        /** 畫以原點為中心、一半寬度為 [half] 的方框，線向內畫。 */
        fun frame(half: Float, width: Float, color: Int) {
            rect(-half, -half, half, -half + width, color)
            rect(-half, half - width, half, half, color)
            rect(-half, -half + width, -half + width, half - width, color)
            rect(half - width, -half + width, half, half - width, color)
        }

        /** 畫滿整個面板的底圖。 */
        fun image(image: BackgroundImage) {
            world.geometry(matrices, TablePanelRenderType.image(image.texture)) { pose, buffer ->
                BackgroundSlicer.slice(image.scaling, 2 * HALF, 2 * HALF).forEach { (x, y) ->
                    buffer.vertex(pose, x.start - HALF, y.start - HALF, OPAQUE_WHITE, x.textureStart, y.textureStart)
                    buffer.vertex(pose, x.start - HALF, y.end - HALF, OPAQUE_WHITE, x.textureStart, y.textureEnd)
                    buffer.vertex(pose, x.end - HALF, y.end - HALF, OPAQUE_WHITE, x.textureEnd, y.textureEnd)
                    buffer.vertex(pose, x.end - HALF, y.start - HALF, OPAQUE_WHITE, x.textureEnd, y.textureStart)
                }
            }
        }

        /** 以左上、右上、右下、左下四個頂點畫四邊形。 */
        fun quad(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, x4: Float, y4: Float, color: Int) {
            val faint = isFaint(color ushr 24)
            world.geometry(matrices, if (faint) TablePanelRenderType.faintColor else TablePanelRenderType.color) { pose, buffer ->
                fun corner(x: Float, y: Float) = if (faint) buffer.faintVertex(pose, x, y, color) else buffer.vertex(pose, x, y, color)
                corner(x1, y1)
                corner(x4, y4)
                corner(x3, y3)
                corner(x2, y2)
            }
        }

        /** 送出一個頂點。純色圖形的貼圖全白，取哪個位置都一樣。 */
        private fun VertexConsumer.vertex(pose: PoseStack.Pose, x: Float, y: Float, color: Int, u: Float = 0.5f, v: Float = 0.5f) {
            addVertex(pose.pose(), x, y, 0f)
                .setColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24)
                .setUv(u, v)
                .setLight(FULL_BRIGHT_LIGHT)
                .finishVertex()
        }

        /** 送出 [TablePanelRenderType.faintColor] 的一個頂點。 */
        private fun VertexConsumer.faintVertex(pose: PoseStack.Pose, x: Float, y: Float, color: Int) {
            addVertex(pose.pose(), x, y, 0f)
                .setColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24)
                .finishVertex()
        }

        /** 以 ([x], [y]) 為中心畫一段文字。寬度超過 [maxWidth] 時先縮小，再逐字捲動。 */
        fun text(value: Component, x: Float, y: Float, size: Float, maxWidth: Float, color: Int) {
            val font = Minecraft.getInstance().font
            val scale = minOf(size, maxWidth / font.width(value).coerceAtLeast(1)).coerceAtLeast(MIN_TEXT_SCALE)
            val shown = visiblePart(font, value, (maxWidth / scale + 0.5f).toInt())
            matrices.pushPose()
            matrices.translate(x, y, -TEXT_LIFT)
            matrices.scale(scale, scale, scale)
            WorldPanelRenderer.drawText(
                text = shown,
                x = -(font.width(shown) - 1) / 2f,
                y = -WorldPanelRenderer.VISIBLE_TEXT_HEIGHT / 2f,
                color = color,
                z = 0f,
                matrices = matrices,
                canvas = world,
            )
            matrices.popPose()
        }

        /** 目前看得見的部分。整段放得下時是全部文字。 */
        private fun visiblePart(font: Font, value: Component, width: Int): Component {
            if (font.width(value) <= width) return value
            val text = value.string
            val lastStart = text.length - font.plainSubstrByWidth(text, width, true).length
            val start = TextMarquee.startAt(lastStart, millis)
            return Component.literal(font.plainSubstrByWidth(text.substring(start), width)).withStyle(value.style)
        }
    }

    companion object {
        /** 面板的一半寬度。 */
        const val HALF: Float = 0.285f

        /** 中央方塊的一半寬度。底圖的 64 格中，外框到中央方塊是 12 格。 */
        private const val INNER: Float = 0.178125f

        /** 外框線的寬度。 */
        private const val OUTER_LINE: Float = 0.005f

        /** 內框線的寬度。 */
        private const val INNER_LINE: Float = 0.004f

        /** 角落斜線的寬度。 */
        private const val DIAGONAL_LINE: Float = 0.004f

        /** 底圖中框線的寬度，等於底圖的一格。 */
        private const val IMAGE_LINE: Float = 2 * HALF / 64

        /** 提示的顏色與斜線中心在水平方向的距離。 */
        private const val DIAGONAL_GAP: Float = 0.0028f

        /** 有底圖時提示的顏色與斜線中心在水平方向的距離。 */
        private const val IMAGE_DIAGONAL_GAP: Float = 0.0046f

        /** 正方形對角線與一半寬度的比例。 */
        private const val ROOT_TWO: Float = 1.4142135f

        /** 面板高出桌面的距離，避免與桌面閃爍。 */
        private const val BASE_LIFT: Float = 0.003f

        /** 文字高出面板的距離。 */
        private const val TEXT_LIFT: Float = 0.004f

        /** 底圖維持原色的頂點顏色。 */
        private const val OPAQUE_WHITE: Int = 0xFFFFFFFF.toInt()

        /** 整塊的底色。 */
        private const val BASE_COLOR: Int = 0x3808321E

        /** 中央方塊再疊上的顏色。 */
        private const val CENTER_COLOR: Int = 0x70041A10

        /** 框線與斜線的顏色。 */
        private const val LINE_COLOR: Int = 0xB0EFE3B8.toInt()

        /** 文字的顏色。 */
        private const val TEXT_COLOR: Int = 0xFFEFE3B8.toInt()

        /** 已經離場的一家文字的顏色。 */
        private const val FINISHED_TEXT_COLOR: Int = 0x60EFE3B8

        /** 莊家風位的底色。 */
        private const val DEALER_COLOR: Int = 0xFFC8641E.toInt()

        /** 「輪到誰」提示的顏色。 */
        private const val TURN_COLOR: Int = 0xFFD24A

        /** 提示最暗時區域的不透明度。 */
        private const val FILL_DIM: Float = 0.22f

        /** 提示最亮時區域的不透明度。 */
        private const val FILL_BRIGHT: Float = 0.5f

        /** 提示最暗時內框線的不透明度。 */
        private const val LINE_DIM: Float = 0.38f

        /** 莊家風位底色的範圍，與斜線保持距離。 */
        private const val DEALER_LEFT: Float = -0.186f
        private const val DEALER_RIGHT: Float = -0.12f
        private const val DEALER_TOP: Float = 0.2f
        private const val DEALER_BOTTOM: Float = 0.266f

        /** 風位的水平中心，與莊家底色一致。 */
        private const val WIND_X: Float = (DEALER_LEFT + DEALER_RIGHT) / 2
        private const val WIND_SCALE: Float = 0.0076f
        private const val WIND_WIDTH: Float = 0.07f

        /** 風位與分數的垂直中心。 */
        private const val SEAT_TEXT_Y: Float = (DEALER_TOP + DEALER_BOTTOM) / 2
        private const val SCORE_X: Float = 0.038f
        private const val SCORE_SCALE: Float = 0.0088f
        private const val SCORE_WIDTH: Float = 0.27f

        /** 中央第一行文字的位置與行距。 */
        private const val TITLE_Y: Float = -0.116f
        private const val TITLE_STEP: Float = 0.082f
        private const val TITLE_SCALE: Float = 0.0092f

        /** 剩餘張數的位置與大小。 */
        private const val COUNT_Y: Float = 0.084f
        private const val COUNT_SCALE: Float = 0.0155f

        /** 中央文字可用的寬度。 */
        private const val CENTER_WIDTH: Float = 0.31f

        /** 仍可閱讀的最小文字縮放。 */
        private const val MIN_TEXT_SCALE: Float = 0.0036f

        /** 從北側開始的各側順序，與桌子朝向的順序一致。 */
        private val SIDE_ORDER = listOf(MahjongTableSide.NORTH, MahjongTableSide.EAST, MahjongTableSide.SOUTH, MahjongTableSide.WEST)

        /** 提示亮度變化一次的毫秒數。 */
        private const val PULSE_MILLIS: Double = 2000.0

        /** 文字的著色器會畫出來的最小不透明度，0 到 255。著色器丟掉低於 0.1 的像素。 */
        private const val MIN_TEXT_ALPHA: Int = 26

        /**
         * 顏色是否淡到文字的著色器不會畫出來。
         *
         * @param alpha 不透明度，0 到 255。
         * @return 不會畫出來時為 true，要改用 [TablePanelRenderType.faintColor]。
         */
        internal fun isFaint(alpha: Int): Boolean = alpha < MIN_TEXT_ALPHA

        /**
         * 「輪到誰」提示在 [millis] 時的亮度。
         *
         * @param millis 經過的毫秒數。
         * @return 0 到 1 的亮度。
         */
        internal fun pulseAt(millis: Double): Float = ((1 - cos(millis / PULSE_MILLIS * 2 * PI)) / 2).toFloat()

        /**
         * 觀看者位於桌子的哪一側。
         *
         * @param dx 觀看者相對桌子中心的 X 距離。
         * @param dz 觀看者相對桌子中心的 Z 距離。
         * @return 以南側為 0 度、東側為 90 度的轉角。
         */
        internal fun viewerYaw(dx: Double, dz: Double): Float = when {
            abs(dx) > abs(dz) -> if (dx > 0) 90f else 270f
            dz >= 0 -> 0f
            else -> 180f
        }
    }
}
