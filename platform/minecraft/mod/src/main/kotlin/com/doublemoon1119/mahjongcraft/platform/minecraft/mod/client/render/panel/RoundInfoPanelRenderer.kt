package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.RoundInfoLineTextBuilder
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import org.joml.Quaternionf
import kotlin.uuid.Uuid

/**
 * 繪製局況面板的內容，牌桌上的局況與畫面中的場景共用。不需要載入世界。
 *
 * - 局況只提供資料列 ID 與帶型別的參數，由 [RoundInfoLineTextBuilder] 組成文字，再依用戶端的語系顯示。
 * - 牌名、牌面 emoji 與規則訊息都透過各自的 registry 查詢。
 * - 未登記的資料列 ID 直接顯示原始 ID，不會讓整行消失。
 *
 * @property configStore 提供局況面板可見性設定。
 * @param roundInfoLineDisplayRegistry 將資料列 ID 解析為本地化顯示定義。
 * @param tileDisplayNameRegistry 將擴充牌種轉成名稱翻譯。
 * @param tileAssetRegistry 將牌種轉成素材 key。
 * @param tileEmojiRegistry 將素材 key 轉成牌面 emoji。
 */
class RoundInfoPanelRenderer(
    private val configStore: MahjongClientConfigStore,
    roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    tileDisplayNameRegistry: TileDisplayNameRegistry,
    tileAssetRegistry: MinecraftTileAssetRegistry,
    tileEmojiRegistry: TileEmojiRegistry,
) {
    /** 局況文字參數診斷記錄器。 */
    private val logger = mahjongCraftLogger(RoundInfoPanelRenderer::class)

    /** 局況資料列文字組合器。 */
    private val lineTextBuilder = RoundInfoLineTextBuilder(
        roundInfoLineDisplayRegistry = roundInfoLineDisplayRegistry,
        tileDisplayNameRegistry = tileDisplayNameRegistry,
        tileAssetRegistry = tileAssetRegistry,
        tileEmojiRegistry = tileEmojiRegistry,
    ) { message -> logger.warn(message) }

    /** 改以畫面邊緣的資訊代替這種面板的牌桌。沒有時為 null。 */
    var replacedTable: () -> Uuid? = { null }

    /**
     * 這張牌桌是否改以畫面邊緣的資訊代替面板。
     *
     * @param tableId 面板所屬的牌桌。不屬於任何牌桌時為 null。
     * @return 不必畫面板時為 true。
     */
    fun isReplacedAt(tableId: Uuid?): Boolean = tableId != null && tableId == replacedTable()

    /** 玩家是否要顯示局況面板。 */
    val isEnabled: Boolean
        get() = configStore.current.presentationVisibility.roundInfoEnabled

    /**
     * 局況的每一行文字。
     *
     * @param lines 局況資料列。
     * @param offlinePaused 是否在最後加上一行離線暫停提示。
     * @return 依顯示順序排列的文字。
     */
    fun texts(lines: List<RoundInfoLine>, offlinePaused: Boolean): List<Component> = lines.map(lineTextBuilder::buildLineText) + listOfNotNull(OFFLINE_PAUSED_LINE.takeIf { offlinePaused })

    /**
     * 繪製面板。玩家關閉局況面板時不畫。
     *
     * @param lines 局況資料列。
     * @param offlinePaused 是否在最後加上一行離線暫停提示。
     * @param facing 面板的轉向。
     * @param matrices 目前的模型矩陣，原點在面板中心。
     * @param consumers 頂點緩衝。
     * @param light 光照。
     */
    fun render(
        lines: List<RoundInfoLine>,
        offlinePaused: Boolean,
        facing: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        if (!isEnabled) return
        val textRenderer = Minecraft.getInstance().font
        val texts = texts(lines, offlinePaused)
        matrices.pushPose()
        matrices.mulPose(facing)
        matrices.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE)
        val lineHeight = textRenderer.lineHeight + LINE_SPACING
        val totalHeight = lineHeight * texts.size
        val maxWidth = texts.maxOfOrNull(textRenderer::width) ?: 0
        WorldPanelRenderer.drawPanel(
            background = InterfaceBackground.WORLD_ROUND_INFO,
            left = -maxWidth / 2f - PANEL_PADDING,
            top = -totalHeight / 2f - PANEL_PADDING,
            right = maxWidth / 2f + PANEL_PADDING,
            bottom = totalHeight / 2f + PANEL_PADDING,
            color = BACKGROUND_COLOR,
            z = 0f,
            matrices = matrices,
            consumers = consumers,
        )
        texts.forEachIndexed { index, text ->
            WorldPanelRenderer.drawText(
                renderer = textRenderer,
                text = text,
                x = -textRenderer.width(text) / 2.0f,
                y = -totalHeight / 2.0f + index * lineHeight,
                color = TEXT_COLOR,
                z = TEXT_Z,
                light = light,
                matrices = matrices,
                consumers = consumers,
            )
        }
        matrices.popPose()
    }

    private companion object {
        /** 所有真人都離線、對局暫停時加在面板最後的一行。 */
        val OFFLINE_PAUSED_LINE: Component = Component.translatable(
            MinecraftMessageKeys.ROUND_INFO_OFFLINE_PAUSED,
            Component.translatable(MinecraftMessageKeys.ROUND_INFO_PAUSED).withStyle(ChatFormatting.RED),
        )

        /** 文字縮放。 */
        const val TEXT_SCALE: Float = 0.025f

        /** 相鄰兩行文字之間的額外間距（像素，縮放前）。 */
        const val LINE_SPACING: Int = 2

        /** 單一背景四周的像素 padding。 */
        const val PANEL_PADDING: Float = 5f

        /** 文字顏色，不透明白色。 */
        const val TEXT_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 文字相對背景向觀看者方向移動的距離，避免兩者位於同一深度而閃爍。 */
        const val TEXT_Z: Float = -0.02f

        /** 文字背景色板，半透明黑底，比照 vanilla 名牌背景慣例，提升可讀性。 */
        const val BACKGROUND_COLOR: Int = 0xB01A2232.toInt()
    }
}
