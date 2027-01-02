package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.VertexConsumer

/**
 * 先記下頂點，之後再寫進真正的緩衝。
 *
 * 模型各部位的角度是共用的，等到真正繪製時可能已經改變，所以在送出當下先算好頂點。
 */
internal class RecordedVertices : VertexConsumer {
    /** 各頂點依序排列的資料，每個頂點佔 [STRIDE] 個。小數以位元內容存放。 */
    private var data = IntArray(INITIAL_VERTICES * STRIDE)

    /** 頂點的數量。 */
    var count = 0
        private set

    override fun addVertex(x: Float, y: Float, z: Float): VertexConsumer = apply {
        if ((count + 1) * STRIDE > data.size) data = data.copyOf(data.size * 2)
        count++
        write(X, x)
        write(Y, y)
        write(Z, z)
        write(COLOR, WHITE)
    }

    override fun setColor(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer = setColor((alpha shl 24) or (red shl 16) or (green shl 8) or blue)

    override fun setColor(color: Int): VertexConsumer = apply { write(COLOR, color) }

    override fun setUv(u: Float, v: Float): VertexConsumer = apply {
        write(U, u)
        write(V, v)
    }

    override fun setUv1(u: Int, v: Int): VertexConsumer = apply { write(OVERLAY, pack(u, v)) }

    override fun setUv2(u: Int, v: Int): VertexConsumer = apply { write(LIGHT, pack(u, v)) }

    override fun setNormal(x: Float, y: Float, z: Float): VertexConsumer = apply {
        write(NORMAL_X, x)
        write(NORMAL_Y, y)
        write(NORMAL_Z, z)
    }

    override fun setLineWidth(width: Float): VertexConsumer = apply { write(LINE_WIDTH, width) }

    /**
     * 依序寫進另一個緩衝。緩衝的頂點格式沒有的資料由緩衝自行略過。
     *
     * @param consumer 要寫入的緩衝。
     */
    fun replay(consumer: VertexConsumer) {
        repeat(count) { vertex ->
            consumer.addVertex(float(vertex, X), float(vertex, Y), float(vertex, Z))
                .setColor(int(vertex, COLOR))
                .setUv(float(vertex, U), float(vertex, V))
                .setOverlay(int(vertex, OVERLAY))
                .setLight(int(vertex, LIGHT))
                .setNormal(float(vertex, NORMAL_X), float(vertex, NORMAL_Y), float(vertex, NORMAL_Z))
                .setLineWidth(float(vertex, LINE_WIDTH))
        }
    }

    /**
     * 依序取得各頂點的平面位置。
     *
     * @param read 以 x、y 呼叫。
     */
    fun forEachPosition(read: (Float, Float) -> Unit) = repeat(count) { read(float(it, X), float(it, Y)) }

    /** 寫入目前頂點的一項整數資料。 */
    private fun write(field: Int, value: Int) {
        data[(count - 1) * STRIDE + field] = value
    }

    /** 寫入目前頂點的一項小數資料。 */
    private fun write(field: Int, value: Float) = write(field, value.toRawBits())

    /** 讀取一個頂點的一項整數資料。 */
    private fun int(vertex: Int, field: Int): Int = data[vertex * STRIDE + field]

    /** 讀取一個頂點的一項小數資料。 */
    private fun float(vertex: Int, field: Int): Float = Float.fromBits(int(vertex, field))

    /** 把兩個 16 位元的座標合成一個整數，排列與原版的光照值相同。 */
    private fun pack(u: Int, v: Int): Int = (u and SHORT_MASK) or (v shl 16)

    private companion object {
        /** 一開始能放多少頂點。 */
        const val INITIAL_VERTICES = 64

        /** 每個頂點的資料數量。 */
        const val STRIDE = 12

        /** 不改變貼圖顏色的白色。 */
        const val WHITE = -1

        /** 16 位元座標的遮罩。 */
        const val SHORT_MASK = 0xFFFF

        /** 各項資料在頂點中的位置。 */
        const val X = 0
        const val Y = 1
        const val Z = 2
        const val COLOR = 3
        const val U = 4
        const val V = 5
        const val OVERLAY = 6
        const val LIGHT = 7
        const val NORMAL_X = 8
        const val NORMAL_Y = 9
        const val NORMAL_Z = 10
        const val LINE_WIDTH = 11
    }
}
