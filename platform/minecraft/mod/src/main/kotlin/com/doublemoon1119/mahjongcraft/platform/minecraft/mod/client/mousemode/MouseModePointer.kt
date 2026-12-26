package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorX
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorY
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/**
 * 找出滑鼠模式中游標指著牌桌上的什麼。
 *
 * @property camera 滑鼠模式的鏡頭。
 * @property handLayout 手牌實際顯示的位置。
 * @property wall 藏起來的牌牆不會被指到。
 */
class MouseModePointer(
    private val camera: MouseModeCamera,
    private val handLayout: ClientHandTileLayoutController,
    private val wall: MouseModeWall,
) {
    /**
     * 游標從鏡頭往牌桌延伸的線。
     *
     * @property start 鏡頭的位置。
     * @property end 線的另一端。
     */
    private data class Ray(val start: Vec3, val end: Vec3)

    /**
     * 游標指著的東西。只找牌與選牌的確認面板，玩家、麻將機器人與方塊不算。
     *
     * @param client 用戶端。
     * @return 指著的實體。沒有指著東西，或指著畫面上的按鈕時，為沒有命中的結果。
     */
    fun pick(client: Minecraft): HitResult {
        val screen = client.screen
        val level = client.level
        val player = client.player
        val ray = ray(client)
        if (screen !is TableOperationScreen || level == null || player == null || ray == null || !screen.pointsAtTable(client.guiCursorX, client.guiCursorY)) {
            return nothing(client)
        }
        val visibleDistance = visibleDistance(client, ray)
        return level.entitiesForRendering()
            .filter { it.isPickable }
            .mapNotNull { entity ->
                when (entity) {
                    is MahjongTileEntity -> if (wall.hides(entity)) null else handLayout.hitPoint(entity, ray.start, ray.end)
                    is MahjongTileSelectionConfirmEntity -> entity.boundingBox.clip(ray.start, ray.end).orElse(null)
                    else -> null
                }?.let { EntityHitResult(entity, it) }
            }
            .filter { it.location.distanceTo(ray.start) < visibleDistance }
            .minByOrNull { it.location.distanceToSqr(ray.start) } ?: miss(ray.end)
    }

    /**
     * 沒有指著任何東西的結果。
     *
     * @param client 用戶端。
     * @return 沒有命中的結果。
     */
    fun nothing(client: Minecraft): HitResult = miss(client.player?.position() ?: Vec3.ZERO)

    /**
     * 游標指著桌面上的哪個位置。
     *
     * @param client 用戶端。
     * @param tabletopY 桌面的世界 Y 座標。
     * @return 桌面上的位置。沒有指著桌面的高度，或有方塊擋在前面時為 null。
     */
    fun tabletopPoint(client: Minecraft, tabletopY: Double): Vec3? {
        val ray = ray(client) ?: return null
        val offset = ray.end.subtract(ray.start)
        val progress = (tabletopY - ray.start.y) / offset.y
        if (progress !in 0.0..1.0) return null
        val point = ray.start.add(offset.scale(progress))
        // 桌子自己的表面就在這個高度，留一點距離才不會把它當成擋住。
        return point.takeIf { it.distanceTo(ray.start) < visibleDistance(client, ray) + TABLETOP_TOLERANCE }
    }

    /**
     * 從鏡頭看出去，到第一個方塊為止的距離。
     *
     * @param client 用戶端。
     * @param ray 游標從鏡頭往牌桌延伸的線。
     * @return 距離。沒有方塊時為無限大。
     */
    private fun visibleDistance(client: Minecraft, ray: Ray): Double {
        val player = client.player ?: return Double.POSITIVE_INFINITY
        val block = player.level().clip(ClipContext(ray.start, ray.end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
        return if (block.type == HitResult.Type.MISS) Double.POSITIVE_INFINITY else block.location.distanceTo(ray.start)
    }

    /**
     * 游標從鏡頭看出去的方向。
     *
     * @param client 用戶端。
     * @return 單位長度的方向。鏡頭在玩家的視角時為 null。
     */
    fun direction(client: Minecraft): Vec3? = ray(client)?.let { it.end.subtract(it.start).normalize() }

    /**
     * 游標從鏡頭往牌桌延伸的線。
     *
     * @param client 用戶端。
     * @return 線。鏡頭在玩家的視角時為 null。
     */
    private fun ray(client: Minecraft): Ray? {
        val shot = camera.current ?: return null
        val window = client.window
        val direction = shot.directionThrough(
            right = client.guiCursorX / window.guiScaledWidth * 2 - 1,
            up = 1 - client.guiCursorY / window.guiScaledHeight * 2,
            aspect = window.width.toDouble() / window.height.coerceAtLeast(1),
        )
        val start = Vec3(shot.pose.x, shot.pose.y, shot.pose.z)
        return Ray(start = start, end = start.add(Vec3(direction.x, direction.y, direction.z).scale(REACH)))
    }

    /**
     * 沒有命中任何東西的結果。
     *
     * @param position 線的終點。
     * @return 選取結果。
     */
    private fun miss(position: Vec3): HitResult = BlockHitResult.miss(position, Direction.UP, BlockPos.containing(position))

    private companion object {
        /** 線的長度，足夠從鏡頭到桌子的另一側。是否真的摸得到由伺服器依玩家的位置判斷。 */
        const val REACH: Double = 16.0

        /** 方塊只比桌面近這麼多時，算是桌子自己。 */
        const val TABLETOP_TOLERANCE: Double = 0.2
    }
}
