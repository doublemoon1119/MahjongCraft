package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenes

/**
 * 示範牌桌的局面。左邊的玩家剛打出 [calledTile]，手牌、牌河、牌牆與畫面上的按鈕互相對得上。
 *
 * @property hand 自己的手牌，由左到右。
 * @property calledTile 左邊的玩家剛打出、可以鳴的牌。
 */
internal enum class MouseModeDemoRound(val hand: List<String>, val calledTile: String) {
    /** 只能碰：手上有兩張中。 */
    PUNG(hand = GuideScenes.EXAMPLE_HAND, calledTile = "red_dragon"),

    /** 可以吃、碰、槓：與 [HudPreviewScenario.CALL] 的按鈕相同。 */
    CALL(hand = listOf("m2", "m3", "m4", "p6", "p7", "s3", "s4", "s5", "s5", "s5", "s6", "east", "east"), calledTile = "s5"),
    ;

    /** 各座位牌河中的牌，依座位 index 排列，自己是 0，往右依序增加。副露的那一張已經從牌河拿走。 */
    val rivers: List<List<String>>
        get() = listOf(
            listOf("north", "m9", "p1"),
            listOf("s1", "south", "m1", "p9"),
            listOf("p9", "north", "m8", "s2"),
            listOf("m9", "west", calledTile),
        )

    internal companion object {
        /** 牌牆中翻開的牌，與滑鼠模式本局資訊的範例相同。 */
        const val INDICATOR: String = "p5"

        /** 剛打出牌的座位。 */
        const val DISCARDING_SEAT: Int = 3

        /** 整副牌的張數。 */
        const val TILE_COUNT: Int = GuideScenes.WALL_SIDES * GuideScenes.WALL_STACKS_PER_SIDE * GuideScenes.WALL_LAYERS

        /** 牌牆中已被摸走的張數，與畫面上顯示的剩餘張數相符。 */
        const val DRAWN_TILES: Int = TILE_COUNT - GuideScenes.EXAMPLE_WALL_REMAINING
    }
}
