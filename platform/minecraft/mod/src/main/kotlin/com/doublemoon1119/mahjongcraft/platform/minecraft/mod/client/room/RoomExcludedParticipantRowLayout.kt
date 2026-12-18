package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout

/**
 * 已排除玩家清單中一列的垂直位置：左邊是頭像，右邊是名稱與 UUID 兩行，兩行合起來以頭像的中線置中。
 */
internal object RoomExcludedParticipantRowLayout {
    /** 相鄰兩列上界之間的距離。頭像與角落按鈕不與下一列重疊。 */
    const val ROW_HEIGHT: Int = 40

    /** 頭像邊長。 */
    const val FACE_SIZE: Int = 24

    /** 頭像相對列上界的位置。 */
    private const val FACE_TOP: Int = 6

    /** UUID 那一行相對名稱的位置。 */
    private const val UUID_LINE_OFFSET: Int = 14

    /** 名稱與 UUID 兩行看得見的總高度。 */
    const val TEXT_BLOCK_HEIGHT: Int = UUID_LINE_OFFSET + FormScreenLayout.VISIBLE_TEXT_HEIGHT

    /**
     * 頭像的上界。
     *
     * @param rowTop 列的上界。
     * @return 頭像的上界。
     */
    fun faceTop(rowTop: Int): Int = rowTop + FACE_TOP

    /**
     * 名稱那一行的上界。
     *
     * @param rowTop 列的上界。
     * @return 名稱的上界。
     */
    fun nameTop(rowTop: Int): Int = faceTop(rowTop) + (FACE_SIZE - TEXT_BLOCK_HEIGHT) / 2

    /**
     * UUID 那一行的上界。
     *
     * @param rowTop 列的上界。
     * @return UUID 的上界。
     */
    fun uuidTop(rowTop: Int): Int = nameTop(rowTop) + UUID_LINE_OFFSET
}
