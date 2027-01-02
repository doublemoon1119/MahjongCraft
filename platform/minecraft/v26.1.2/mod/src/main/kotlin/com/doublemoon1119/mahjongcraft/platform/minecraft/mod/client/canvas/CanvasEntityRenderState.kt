package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.world.entity.Entity

/** [CanvasEntityRenderer] 這一幀要畫的實體。 */
class CanvasEntityRenderState<T : Entity> : EntityRenderState() {
    /** 實體。還沒取出資料時為 null。 */
    var entity: T? = null

    /** 這一幀在遊戲刻中的進度。 */
    var tickDelta: Float = 0f

    /** 實體的朝向。 */
    var yaw: Float = 0f
}
