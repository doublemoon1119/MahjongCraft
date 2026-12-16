package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep

/** 麻將牌相對於所在表面的三種呈現與碰撞姿態。 */
enum class MahjongTilePose {
    /** 牌底接觸表面，牌面接近垂直。 */
    STANDING,

    /** 牌平放且牌面朝上。 */
    FACE_UP,

    /** 牌平放且牌背朝上。 */
    FACE_DOWN,
    ;

    /**
     * 取得固定循環順序中的下一個姿態。
     *
     * @return 姿態列舉中緊接在目前值之後的姿態，並在末項後回到首項。
     */
    fun next(): MahjongTilePose = entries[(ordinal + 1) % entries.size]

    /**
     * 轉成以局部 X 軸為基準的 renderer 旋轉角度。牌牆生成掉落動畫（
     * `EntityMahjongTileWallPresenter.present`）也需要這個值當作 [AnimationStep.PlayMotion]
     * 的起訖姿態旋轉角，因此定義在姿態本身而不是 renderer 專屬檔案，讓 server 端呼叫端不需要依賴
     * client 端渲染檔案。
     */
    val rotationDegrees: Float
        get() = when (this) {
            STANDING -> 0.0f
            FACE_UP -> 90.0f
            FACE_DOWN -> -90.0f
        }

    companion object {
        /**
         * 從同步或持久化名稱安全還原姿態，非法值回退為 [STANDING]。
         *
         * @param name 同步或持久化的姿態名稱。可為 `null`。
         * @return 對應的姿態。名稱無效或為 `null` 時回傳 [STANDING]。
         */
        fun fromNameOrDefault(name: String?): MahjongTilePose = entries.firstOrNull { it.name == name } ?: STANDING
    }
}
