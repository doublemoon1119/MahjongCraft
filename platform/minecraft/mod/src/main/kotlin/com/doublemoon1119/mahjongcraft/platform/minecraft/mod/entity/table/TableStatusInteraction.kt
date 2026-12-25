package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/** 判斷右鍵桌子時是不是點在桌面局況面板上。 */
internal object TableStatusInteraction {
    /** 面板的一半寬度。 */
    private const val HALF_WIDTH: Double = 0.285

    /** 點擊位置與桌面高度允許的誤差。 */
    private const val HEIGHT_TOLERANCE: Double = 0.01

    /** 用戶端點到面板時的處理。只在用戶端設定。 */
    @Volatile
    var onClientClick: (MahjongTableStatusEntity) -> Unit = {}

    /**
     * 處理一次右鍵桌子。點在面板上時，用戶端交給 [onClientClick]，伺服器不做任何事。
     *
     * @param world 桌子所在的世界。
     * @param controllerPos 桌子的控制方塊位置。
     * @param hit 點擊的世界座標。
     * @return 是否點在面板上。
     */
    fun click(world: Level, controllerPos: BlockPos, hit: Vec3): Boolean {
        val panel = panelAt(world, controllerPos, hit) ?: return false
        if (world.isClientSide) onClientClick(panel)
        return true
    }

    /**
     * 找出點到的面板。
     *
     * @param world 桌子所在的世界。
     * @param controllerPos 桌子的控制方塊位置。
     * @param hit 點擊的世界座標。
     * @return 點到的面板。沒有對局或點在面板外時為 null。
     */
    private fun panelAt(world: Level, controllerPos: BlockPos, hit: Vec3): MahjongTableStatusEntity? = world
        .getEntitiesOfClass(MahjongTableStatusEntity::class.java, AABB(controllerPos.above()).inflate(HEIGHT_TOLERANCE))
        .firstOrNull { panel ->
            abs(hit.x - panel.x) <= HALF_WIDTH && abs(hit.z - panel.z) <= HALF_WIDTH && abs(hit.y - panel.y) <= HEIGHT_TOLERANCE
        }
}
