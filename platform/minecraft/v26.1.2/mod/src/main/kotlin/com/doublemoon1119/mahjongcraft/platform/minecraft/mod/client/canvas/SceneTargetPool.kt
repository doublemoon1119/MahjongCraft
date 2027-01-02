package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

/**
 * 重複使用的 [SceneTarget]。
 *
 * 介面先記下要畫的圖片，整個畫面收集完才真正畫出，所以同一幀的場景不能共用同一張圖片。連續幾幀沒有用到的圖片會釋放。
 * 調整視窗或預覽的大小時每一幀的尺寸都不同，留得太久會同時佔用許多張大圖片的顯示記憶體。
 */
internal object SceneTargetPool {
    /** 現有的圖片。 */
    private val entries = mutableListOf<Entry>()

    /** 目前是第幾幀。 */
    private var frame = 0L

    /** 開始新的一幀。上一幀用過的圖片可以再次使用。 */
    @JvmStatic
    fun beginFrame() {
        frame++
        entries.removeAll { entry -> (frame - entry.lastUsed > UNUSED_FRAMES).also { if (it) entry.target.close() } }
    }

    /**
     * 取得這一幀還沒有用過、已經清空的圖片。
     *
     * @param width 寬度，以像素計。
     * @param height 高度，以像素計。
     * @return 圖片。下一幀開始之前不會再給其他場景使用。
     */
    fun acquire(width: Int, height: Int): SceneTarget {
        val entry = entries.firstOrNull { it.lastUsed != frame && it.target.width == width && it.target.height == height }
            ?: Entry(SceneTarget(width, height)).also(entries::add)
        entry.lastUsed = frame
        entry.target.clear()
        return entry.target
    }

    /**
     * 一張圖片與最近使用的時間。
     *
     * @property target 圖片。
     */
    private class Entry(val target: SceneTarget) {
        /** 最近在第幾幀使用。 */
        var lastUsed = 0L
    }

    /** 連續多少幀沒有用到就釋放。 */
    private const val UNUSED_FRAMES = 2L
}
