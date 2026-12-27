package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.DealtWallTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TILE_BACK_PREVIEW_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import net.minecraft.client.Minecraft
import kotlin.uuid.Uuid

/**
 * 滑鼠模式中的牌牆：依個人設定藏起來，以及找出其中翻開的牌。
 *
 * 只影響自己看到的畫面。
 *
 * @property stateStore 查詢牌牆與各家的手牌。
 * @property configStore 是否顯示牌牆的個人設定。
 * @property tileAssets 找出牌面的資源鍵。
 */
class MouseModeWall(
    private val stateStore: ClientMahjongStateStore,
    private val configStore: MahjongClientConfigStore,
    private val tileAssets: MinecraftTileAssetRegistry,
) {
    /** 發完牌之後要藏起來的牌牆。 */
    private val tracker = DealtWallTracker()

    /** 正在看的牌桌。還沒看過時為 null。 */
    private var tableId: Uuid? = null

    /**
     * 更新到目前的牌牆。對局結束後桌況已經移除，維持最後的樣子。
     *
     * @param client 用戶端。
     * @param tableId 正在看的牌桌。
     */
    fun update(client: Minecraft, tableId: Uuid) {
        if (tableId != this.tableId) tracker.clear()
        this.tableId = tableId
        val snapshot = stateStore.gameSnapshot(tableId) ?: return
        val dealtIds = tilesOf(client, tableId).filter { !it.isInvisible && !it.animating && it.tilePose != MahjongTilePose.FACE_DOWN }.mapNotNull { it.logicalTileId }.toSet()
        tracker.update(
            wallIds = snapshot.tileWall.tiles.map { it.id }.toSet(),
            handsDealt = snapshot.players.all { player -> dealtIds.containsAll(player.hand.standingTiles.map { it.id }) },
        )
    }

    /**
     * 一張牌是否屬於藏起來的牌牆。
     *
     * @param tile 牌。
     * @return 藏起來時為 true。
     */
    fun hides(tile: MahjongTileEntity): Boolean = !configStore.current.mouseMode.wallEnabled && tile.managedTableId != null && tile.managedTableId == tableId && tile.logicalTileId in tracker.hiddenIds

    /**
     * 牌牆中翻開的牌，例如日麻的寶牌指示牌。牌在桌上翻面完成之後才包含在內，不論牌牆是否藏起來。
     *
     * @param client 用戶端。
     * @param tableId 牌桌識別碼。
     * @return 依規則排列的牌面。沒有翻開的牌時為空清單。
     */
    fun faceUpTiles(client: Minecraft, tableId: Uuid): List<TileFaceView> {
        val snapshot = stateStore.gameSnapshot(tableId) ?: return emptyList()
        val faceUpIds = snapshot.tilePoseStates.filter { it.pose == TilePose.FACE_UP }.map { it.tileId }.toSet()
        val indicators = snapshot.tileWall.tiles.filter { it.id in faceUpIds }
        if (indicators.isEmpty()) return emptyList()
        val shownIds = tilesOf(client, tableId).filter { !it.isInvisible && showsFace(it.tilePose, it.animating, it.animationStartPoseRotationDegrees) }.map { it.logicalTileId }.toSet()
        return indicators.filter { it.id in shownIds }.mapNotNull { it.face }
    }

    /**
     * 牌牆中翻開與之後可能翻開的牌，還沒翻開的以牌背表示。
     *
     * @param client 用戶端。
     * @param tableId 牌桌識別碼。
     * @param maximum 最多會翻開幾張，包含已經翻開的。
     * @return 翻開的牌在前、牌背在後的牌面資源鍵。沒有這張牌桌的桌況時為空清單。
     */
    fun indicatorAssetKeys(client: Minecraft, tableId: Uuid, maximum: Int): List<String> {
        if (stateStore.gameSnapshot(tableId) == null) return emptyList()
        return withFaceDown(faceUpTiles(client, tableId).map { it.toAssetKey(tileAssets) }, maximum)
    }

    /** 屬於一張牌桌的牌。 */
    private fun tilesOf(client: Minecraft, tableId: Uuid): List<MahjongTileEntity> = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>()?.filter { it.managedTableId == tableId }.orEmpty()

    internal companion object {
        /** 以牌背補上時最多列出幾張，正好兩列。 */
        const val MAXIMUM_SLOTS: Int = 16

        /**
         * 桌上的牌是否已經翻面完成。翻面動畫一開始姿態就是牌面朝上，但要到動畫結束才看得到牌面。
         *
         * @param pose 牌的姿態。
         * @param animating 是否正在播放位移或旋轉動畫。
         * @param startPoseDegrees 目前動畫開始時的姿態角度。
         * @return 牌面已經朝上時為 true。
         */
        fun showsFace(pose: MahjongTilePose, animating: Boolean, startPoseDegrees: Float): Boolean = pose == MahjongTilePose.FACE_UP && !(animating && startPoseDegrees == MahjongTilePose.FACE_DOWN.rotationDegrees)

        /**
         * 以牌背補到指定的張數，最多補到 [MAXIMUM_SLOTS] 張，避免規則提供的數字太大時蓋住畫面。
         *
         * @param faceUp 翻開的牌的牌面資源鍵。
         * @param maximum 最多會翻開幾張，包含已經翻開的。
         * @return 翻開的牌在前、牌背在後的牌面資源鍵。翻開的牌已經有 [maximum] 張以上時沒有牌背。
         */
        fun withFaceDown(faceUp: List<String>, maximum: Int): List<String> = faceUp + List((minOf(maximum, MAXIMUM_SLOTS) - faceUp.size).coerceAtLeast(0)) { TILE_BACK_PREVIEW_ASSET_KEY }
    }
}
