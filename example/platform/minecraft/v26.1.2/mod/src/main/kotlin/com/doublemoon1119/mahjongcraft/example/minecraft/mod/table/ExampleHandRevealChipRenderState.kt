package com.doublemoon1119.mahjongcraft.example.minecraft.mod.table

import net.minecraft.client.renderer.block.BlockModelRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState

/** 一枚籌碼在這一幀要畫的內容。 */
class ExampleHandRevealChipRenderState : EntityRenderState() {
    /** 水平朝向。 */
    var yaw: Float = 0f

    /** 籌碼使用的方塊模型。 */
    val block: BlockModelRenderState = BlockModelRenderState()
}
