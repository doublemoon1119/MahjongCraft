package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.item

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongTileItem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.serialization.MapCodec
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.special.SpecialModelRenderer
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Vector3f
import org.joml.Vector3fc
import java.util.function.Consumer

/**
 * 依物品保存的牌面繪製麻將牌。
 *
 * 各位置的顯示方式由物品定義指定的基底模型決定，原版套用後才呼叫這裡，所以這裡不再套用。
 */
object MahjongTileSpecialRenderer : SpecialModelRenderer<String> {
    /** 牌的範圍，與固定牌模型的幾何相同，以模型的十六分之一為單位。 */
    private val CORNERS: List<Vector3fc> = listOf(2f, 14f).flatMap { x ->
        listOf(0f, 16f).flatMap { y -> listOf(4f, 12f).map { z -> Vector3f(x, y, z).div(16f) } }
    }

    override fun extractArgument(stack: ItemStack): String = MahjongTileItem.readTileAssetKey(stack)

    override fun submit(
        argument: String?,
        poseStack: PoseStack,
        submitNodeCollector: SubmitNodeCollector,
        lightCoords: Int,
        overlayCoords: Int,
        hasFoil: Boolean,
        outlineColor: Int,
    ) {
        MahjongTileItemRenderer.render(
            assetKey = argument ?: return,
            mode = ItemDisplayContext.NONE,
            matrices = poseStack,
            canvas = WorldCanvas(submitNodeCollector),
            light = lightCoords,
            overlay = overlayCoords,
        )
    }

    override fun getExtents(output: Consumer<Vector3fc>) = CORNERS.forEach(output)

    /** 物品定義中的麻將牌繪製方式，沒有設定。 */
    object Unbaked : SpecialModelRenderer.Unbaked<String> {
        /** 讀取物品定義的方式。 */
        val CODEC: MapCodec<Unbaked> = MapCodec.unit(this)

        override fun bake(context: SpecialModelRenderer.BakingContext): SpecialModelRenderer<String> = MahjongTileSpecialRenderer

        override fun type(): MapCodec<Unbaked> = CODEC
    }
}
