package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ClaimedTileMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.framePartialTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TileActionPopupKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.DiscardSource
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式中別人打牌與鳴牌的提示，代替飄在牌上方的面板。
 *
 * - 不論離鏡頭多遠，在畫面上都一樣大，也不會超出畫面。
 * - 自己打出與鳴取的牌不提示。旁觀時每一家都提示。
 *
 * @property stateStore 查詢牌面、打出者與鳴牌者。
 * @property configStore 提示的顯示設定。
 * @property tileFaces 牌面繪製器。
 * @property tileAssets 牌面資源。
 * @property appearances 牌組外觀。
 */
class MouseModePopupRenderer(
    private val stateStore: ClientMahjongStateStore,
    private val configStore: MahjongClientConfigStore,
    private val tileFaces: MahjongTileFaceRenderer,
    private val tileAssets: MinecraftTileAssetRegistry,
    private val appearances: ClientTileAppearanceResolver,
) {
    /**
     * 提示中的一張牌。
     *
     * @property assetKey 牌面資源鍵。
     * @property claimed 是否為鳴取的那張。
     */
    private data class PopupTile(val assetKey: String, val claimed: Boolean)

    /**
     * 畫出這一幀的提示。
     *
     * @param context 本次 GUI 繪製環境。
     */
    fun render(context: GuiGraphics) {
        val client = Minecraft.getInstance()
        if (!MouseModeHook.isAway()) return
        client.level?.entitiesForRendering()?.forEach { tile ->
            if (tile !is MahjongTileEntity || tile.actionPopupKind == TileActionPopupKind.NONE) return@forEach
            val tableId = tile.managedTableId ?: return@forEach
            val view = MouseModeHook.cameraView(tableId) ?: return@forEach
            val opacity = tile.actionPopupOpacity(client.framePartialTick) * view.progress.toFloat()
            if (opacity < MINIMUM_OPACITY || isOwn(tile, tableId)) return@forEach
            val content = contentOf(tile, tableId)
            if (content.isNotEmpty()) draw(context, tile, view, content, opacity)
        }
    }

    /**
     * 提示的是不是本人的動作。
     *
     * @param tile 提示所屬的牌。
     * @param tableId 牌桌識別碼。
     * @return 本人打出或鳴取時為 true。
     */
    private fun isOwn(tile: MahjongTileEntity, tableId: Uuid): Boolean {
        val snapshot = stateStore.gameSnapshot(tableId) ?: return false
        val tileId = stateStore.snapshotTileId(tile) ?: return false
        val playerId = Minecraft.getInstance().player?.uuid?.toKotlinUuid() ?: return false
        return if (tile.actionPopupKind == TileActionPopupKind.DISCARD) {
            DiscardSource.of(snapshot, tileId, playerId)?.relation == RelativeDirection.Self
        } else {
            snapshot.players.firstOrNull { it.id == playerId }?.hand?.melds.orEmpty().any { meld -> meld.tiles.any { it.id == tileId } }
        }
    }

    /**
     * 提示要畫的牌。
     *
     * @param tile 提示所屬的牌。
     * @param tableId 牌桌識別碼。
     * @return 由左至右的牌。個人設定關閉，或有任何一張看不到牌面時為空清單。
     */
    private fun contentOf(tile: MahjongTileEntity, tableId: Uuid): List<PopupTile> {
        val visibility = configStore.current.presentationVisibility
        val tiles = when (tile.actionPopupKind) {
            TileActionPopupKind.DISCARD -> listOf(tile.logicalTileId to false).takeIf { visibility.discardPopupEnabled }
            TileActionPopupKind.MELD -> tile.meldActionPopupTiles.map { it.tileId to it.claimed }.takeIf { visibility.meldPopupEnabled }
            TileActionPopupKind.NONE -> null
        }.orEmpty()
        val content = tiles.mapNotNull { (tileId, claimed) ->
            stateStore.findManagedTileSnapshot(tableId, tile.managedMatchId, tileId)?.let { PopupTile(it.face?.toAssetKey(tileAssets) ?: UNKNOWN_TILE_ASSET_KEY, claimed) }
        }
        return content.takeIf { it.size == tiles.size && it.any { popup -> popup.assetKey != UNKNOWN_TILE_ASSET_KEY } }.orEmpty()
    }

    /**
     * 在牌的上方畫一個提示。
     *
     * @param context 本次 GUI 繪製環境。
     * @param tile 提示所屬的牌。
     * @param view 目前的鏡頭。
     * @param content 由左至右的牌。
     * @param opacity 不透明度。
     */
    private fun draw(context: GuiGraphics, tile: MahjongTileEntity, view: MouseModeCameraView, content: List<PopupTile>, opacity: Float) {
        val (right, up) = view.shot.screenPosition(tile.x, tile.y, tile.z, view.aspect) ?: return
        val (width, height) = sizeOf(content)
        val left = ((right + 1) / 2 * context.guiWidth() - width / 2.0).roundToInt().coerceIn(MARGIN, (context.guiWidth() - MARGIN - width).coerceAtLeast(MARGIN))
        val top = ((1 - up) / 2 * context.guiHeight() - DISTANCE - height).roundToInt().coerceIn(MARGIN, (context.guiHeight() - MARGIN - height).coerceAtLeast(MARGIN))
        drawAt(context, left, top, content, appearances.resolve(tile.managedTableId), opacity)
    }

    /**
     * 畫出打出一張牌的範例提示。
     *
     * @param context 本次 GUI 繪製環境。
     * @param assetKey 牌面資源鍵。
     * @param centerX 牌的水平位置。
     * @param tileTop 牌的垂直位置，提示顯示在上方。
     * @return 提示的範圍。
     */
    internal fun renderPreview(context: GuiGraphics, assetKey: String, centerX: Int, tileTop: Int): ScreenRectangle {
        val content = listOf(PopupTile(assetKey, claimed = false))
        val (width, height) = sizeOf(content)
        val area = ScreenRectangle(centerX - width / 2, tileTop - DISTANCE - height, width, height)
        drawAt(context, area.left(), area.top(), content, appearances.resolve(null), opacity = 1f)
        return area
    }

    /**
     * 提示的大小。
     *
     * @param content 由左至右的牌。
     * @return 寬度與高度。
     */
    private fun sizeOf(content: List<PopupTile>): Pair<Int, Int> = content.size * TILE_WIDTH + (content.size - 1) * TILE_GAP + PADDING * 2 to TILE_HEIGHT + markerHeight(content) + PADDING * 2

    /** 牌面上方留給鳴牌標記的高度。沒有鳴取的牌時為 0。 */
    private fun markerHeight(content: List<PopupTile>): Int = if (content.any { it.claimed }) ClaimedTileMarker.height + MARKER_GAP else 0

    /**
     * 在指定的位置畫一個提示。
     *
     * @param context 本次 GUI 繪製環境。
     * @param left 左界。
     * @param top 上界。
     * @param content 由左至右的牌。
     * @param appearance 牌組外觀。
     * @param opacity 不透明度。
     */
    private fun drawAt(context: GuiGraphics, left: Int, top: Int, content: List<PopupTile>, appearance: MinecraftTileSetAppearanceDefinition, opacity: Float) {
        val (width, height) = sizeOf(content)
        context.setColor(1f, 1f, 1f, opacity)
        RenderSystem.enableBlend()
        context.fillBackground(InterfaceBackground.WORLD_TILE_POPUP, left, top, left + width, top + height, BACKGROUND)
        content.forEachIndexed { index, popup ->
            val tileLeft = left + PADDING + index * (TILE_WIDTH + TILE_GAP)
            val tileTop = top + PADDING + markerHeight(content)
            tileFaces.renderGui(
                context = context,
                assetKey = popup.assetKey,
                x = tileLeft,
                y = tileTop,
                width = TILE_WIDTH,
                height = TILE_HEIGHT,
                appearance = appearance,
            )
            if (popup.claimed) {
                ClaimedTileMarker.ROW_WIDTHS.forEachIndexed { row, rowWidth ->
                    val rowLeft = tileLeft + TILE_WIDTH / 2 - rowWidth / 2
                    val rowTop = top + PADDING + row
                    context.fill(rowLeft, rowTop, rowLeft + rowWidth, rowTop + 1, ClaimedTileMarker.COLOR)
                }
            }
        }
        context.setColor(1f, 1f, 1f, 1f)
    }

    private companion object {
        /** 低於這個不透明度時不畫。 */
        const val MINIMUM_OPACITY: Float = 0.05f

        /** 牌面的寬度。 */
        const val TILE_WIDTH: Int = 20

        /** 牌面的高度。 */
        const val TILE_HEIGHT: Int = 28

        /** 相鄰牌面的間距。 */
        const val TILE_GAP: Int = 2

        /** 框內四周的留白。 */
        const val PADDING: Int = 4

        /** 鳴牌標記與牌面的間距。 */
        const val MARKER_GAP: Int = 2

        /** 提示與畫面邊緣的距離。 */
        const val MARGIN: Int = 4

        /** 提示與牌的距離。 */
        const val DISTANCE: Int = 8

        /** 框的背景。 */
        const val BACKGROUND: Int = 0xB8101820.toInt()
    }
}
