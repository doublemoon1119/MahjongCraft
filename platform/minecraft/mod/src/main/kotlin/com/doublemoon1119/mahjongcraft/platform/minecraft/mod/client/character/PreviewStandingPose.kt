package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import net.minecraft.world.entity.Entity

/**
 * 讓房間卡片上的人物一律以站姿畫出，例如坐在牌桌座位上的玩家在卡片上仍是站著的。
 *
 * - 只在 [render] 的工作期間、只對指定的實體生效；世界中的畫面與其他實體不受影響。
 * - 生效時原版通用的姿勢訊號都回報為站著：姿勢為站立（不蹲下、不游泳、不躺下），不坐在其他實體上，不滑翔，
 *   不在游泳動作中，不在激流旋轉中。原版與大多數模組的繪製器依這些訊號決定姿勢。
 * - 生效時頭上不畫名字，卡片下方已經有名稱；計分板隊伍設定為一律顯示名字時也一樣。
 * - 模組自訂的姿勢資料不在此列，例如生物自己的坐下開關；需要時由角色提供者的獨立預覽模型自行決定姿勢。
 */
object PreviewStandingPose {
    /** 目前以站姿畫出的實體。沒有生效時為 null。 */
    private var target: Entity? = null

    /**
     * 實體目前是否應以站姿畫出。
     *
     * @param entity 要判斷的實體。
     * @return 正在 [render] 期間畫出這個實體時為 true。
     */
    @JvmStatic
    fun isActive(entity: Any): Boolean = target === entity

    /**
     * 以站姿執行一次實體繪製。
     *
     * @param entity 要以站姿畫出的實體。
     * @param draw 繪製工作。
     */
    fun render(entity: Entity, draw: () -> Unit) {
        val previous = target
        target = entity
        try {
            draw()
        } finally {
            target = previous
        }
    }
}
