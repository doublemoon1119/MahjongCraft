package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ShaderShadowPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.withIdentityModelView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.withModelView
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import org.joml.Matrix3f
import org.joml.Matrix4f

/**
 * 世界中的面板等整個世界畫完才畫（[ClientEvents.onWorldRenderFinished]），依離鏡頭的距離由遠到近繪製。
 *
 * - 面板與牌、玩家同在實體階段畫時，原版不依遠近排序實體，面板後方較晚畫的實體會被擋住。
 *   延到最後畫，面板的半透明底色就能透出後方的一切。
 * - 開了光影時，光影模組畫完世界後才補上陰影與後製。面板等這些都完成才畫，不會被玩家或方塊的影子蓋到，外觀與沒開光影時相同。
 * - 光影的陰影那一輪不畫面板，面板不在桌面投下影子。
 * - 平放在桌上的局況面板不經過這裡，由 `TableStatusPanelPass` 在實體之前畫。
 * - 不在世界繪製期間時（例如牌譜回放的畫面場景）照常立刻畫。
 */
internal object WorldPanelDeferral {
    /** 這一幀收集的面板。 */
    private val queue = WorldPanelQueue()

    /**
     * 登記世界繪製的開始與畫完。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart { queue.beginFrame() }
        events.onWorldRenderFinished { drawPending() }
    }

    /**
     * 畫一個面板：世界繪製期間記下目前的座標轉換，等世界畫完再畫。其他時候立刻畫。
     *
     * @param matrices 面板位置的座標轉換。
     * @param consumers 立刻畫時使用的繪製緩衝來源。
     * @param panel 以指定的座標轉換與繪製緩衝畫出整個面板。
     */
    fun draw(matrices: PoseStack, consumers: MultiBufferSource, panel: (PoseStack, MultiBufferSource) -> Unit) {
        if (ShaderShadowPass.active()) return
        val entry = matrices.last()
        val (position, normal) = cameraSpaceTransform(RenderSystem.getModelViewMatrix(), entry.pose(), entry.normal())
        val queued = queue.submit(distanceSquared(position)) {
            val stack = PoseStack()
            stack.last().pose().set(position)
            stack.last().normal().set(normal)
            val immediate = Minecraft.getInstance().renderBuffers().bufferSource()
            panel(stack, immediate)
            immediate.endBatch()
        }
        if (!queued) panel(matrices, consumers)
    }

    /**
     * 畫一個半透明的人物：世界繪製期間記下目前的座標轉換，等世界畫完再畫，人物後方較晚畫的實體才不會被擋掉。其他時候立刻畫。
     *
     * 與面板不同，畫的時候還原當時的模型檢視矩陣，明暗才會與不透明時相同。光影的陰影那一輪不畫。
     *
     * @param matrices 人物位置的座標轉換。
     * @param consumers 立刻畫時使用的繪製緩衝來源。
     * @param figure 以指定的座標轉換與繪製緩衝畫出人物。
     */
    fun drawFigure(matrices: PoseStack, consumers: MultiBufferSource, figure: (PoseStack, MultiBufferSource) -> Unit) {
        if (ShaderShadowPass.active()) return
        val modelView = Matrix4f(RenderSystem.getModelViewMatrix())
        val stack = PoseStack()
        stack.last().pose().set(matrices.last().pose())
        stack.last().normal().set(matrices.last().normal())
        val (position, _) = cameraSpaceTransform(modelView, matrices.last().pose(), matrices.last().normal())
        val queued = queue.submit(distanceSquared(position)) {
            withModelView(modelView) {
                val immediate = Minecraft.getInstance().renderBuffers().bufferSource()
                figure(stack, immediate)
                immediate.endBatch()
            }
        }
        if (!queued) figure(matrices, consumers)
    }

    /**
     * 一個位置離鏡頭距離的平方。
     *
     * @param position 以鏡頭為原點的座標轉換。
     * @return 距離的平方。
     */
    private fun distanceSquared(position: Matrix4f): Double = position.m30().toDouble().let { it * it } +
        position.m31().toDouble().let { it * it } +
        position.m32().toDouble().let { it * it }

    /**
     * 等世界畫完再畫一個固定在鏡頭前面的面板。座標的原點在鏡頭，X 往右、Y 往上、Z 往鏡頭後方。
     *
     * 只能在世界繪製開始之後、畫完之前呼叫，其他時候不畫。
     *
     * @param distance 面板算是離鏡頭多遠，決定與其他面板的先後。
     * @param panel 以指定的座標轉換與繪製緩衝畫出整個面板。
     */
    fun drawBeforeCamera(distance: Double, panel: (PoseStack, MultiBufferSource) -> Unit) {
        queue.submit(distance * distance) {
            val immediate = Minecraft.getInstance().renderBuffers().bufferSource()
            panel(PoseStack(), immediate)
            immediate.endBatch()
        }
    }

    /**
     * 以鏡頭為原點、鏡頭轉向為座標軸的座標轉換。
     *
     * - 鏡頭的轉向依 Minecraft 版本，放在實體的座標轉換，或繪製狀態的模型檢視矩陣。
     * - 兩者相乘後，不論哪一種都得到完整的轉換。
     *
     * @param modelView 繪製狀態目前的模型檢視矩陣。
     * @param pose 面板位置的座標轉換。
     * @param normal 面板位置的法向量轉換。
     * @return 新的座標轉換與法向量轉換。不改動傳入的矩陣。
     */
    internal fun cameraSpaceTransform(modelView: Matrix4f, pose: Matrix4f, normal: Matrix3f): Pair<Matrix4f, Matrix3f> = Matrix4f(modelView).mul(pose) to Matrix3f().set(modelView).mul(normal)

    /**
     * 畫出這一幀收集的面板。
     *
     * 記下的座標轉換已經包含鏡頭的轉向（[cameraSpaceTransform]），所以畫的期間把繪製狀態的模型檢視矩陣設為單位矩陣。
     */
    private fun drawPending() {
        val panels = queue.drain()
        if (panels.isEmpty()) return
        withIdentityModelView { panels.forEach { it() } }
    }
}
