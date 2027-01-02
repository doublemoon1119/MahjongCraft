package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.OrderedSubmitNodeCollector
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderType

/**
 * 交給原版收集、等原版畫實體時才畫的內容。
 *
 * 原版把同一個順序中的內容依種類分批繪製，不保留送出的先後。所以每次換了種類或繪製方式就換到下一個順序，
 * 先送出的內容先畫。
 *
 * @property collector 原版的收集器。
 */
internal class DeferredWorldSink(private val collector: SubmitNodeCollector) : WorldSink {
    /** 目前的順序。 */
    private var order = 0

    /** 目前順序中內容的種類。還沒有內容時為 null。 */
    private var kind: Any? = null

    override fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit) {
        collectorFor(layer).submitCustomGeometry(matrices, layer, draw)
    }

    override fun text(matrices: PoseStack, line: WorldText) {
        collectorFor(TEXT).submitText(
            matrices,
            line.x,
            line.y,
            line.text,
            false,
            Font.DisplayMode.NORMAL,
            line.light,
            line.color,
            0,
            line.outlineColor,
        )
    }

    override fun vanilla(submit: (SubmitNodeCollector) -> Unit) {
        // 原版的內容可能同時包含許多種類，前後都換到新的順序。
        order++
        kind = null
        submit(OffsetCollector(collector, order))
        order += VANILLA_ORDERS
    }

    /**
     * 取得指定種類的內容要交給的收集器。
     *
     * @param next 內容的種類。圖形以繪製方式區分。
     * @return 收集器。
     */
    private fun collectorFor(next: Any): OrderedSubmitNodeCollector {
        if (kind != null && kind != next) order++
        kind = next
        return collector.order(order)
    }

    /**
     * 把原版內容自己的順序接在目前的順序之後。
     *
     * @property collector 原版的收集器。
     * @property base 原版內容的第一個順序。
     */
    private class OffsetCollector(
        private val collector: SubmitNodeCollector,
        private val base: Int,
    ) : SubmitNodeCollector,
        OrderedSubmitNodeCollector by collector.order(base) {
        override fun order(order: Int): OrderedSubmitNodeCollector = collector.order(base + order)
    }

    private companion object {
        /** 文字的種類。 */
        val TEXT = Any()

        /** 留給一項原版內容的順序數量。原版的模型最多使用少數幾個。 */
        const val VANILLA_ORDERS = 8
    }
}

/**
 * 交給原版收集自訂圖形。
 *
 * @param matrices 目前的座標轉換。
 * @param layer 繪製方式。
 * @param draw 寫入頂點。
 */
private fun OrderedSubmitNodeCollector.submitCustomGeometry(matrices: PoseStack, layer: RenderType, draw: (PoseStack.Pose, VertexConsumer) -> Unit) {
    submitCustomGeometry(matrices, layer, SubmitNodeCollector.CustomGeometryRenderer(draw))
}
