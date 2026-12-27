package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneWall
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoPreview

/**
 * 示範牌桌的局面。左邊的玩家剛打出 [calledTile]，手牌、牌河、牌牆與畫面上的按鈕互相對得上。
 *
 * @property hand 自己的手牌，由左到右。
 * @property calledTile 左邊的玩家剛打出、可以鳴的牌。
 */
internal enum class MouseModeDemoRound(val hand: List<String>, val calledTile: String) {
    /** 只能碰：手上有兩張中，還沒聽牌，所以不會同時出現和牌的按鈕。 */
    PUNG(hand = listOf("m2", "m3", "m4", "p5", "p6", "p7", "s3", "s4", "s8", "east", "east", "red_dragon", "red_dragon"), calledTile = "red_dragon"),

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
        /** 剛打出牌的座位。 */
        const val DISCARDING_SEAT: Int = 3

        /** 擲出的點數，從左邊的牌牆右端數來 8 墩之後開門。 */
        val DICE_POINTS: List<Int> = listOf(3, 5)

        /** 整副牌的張數。 */
        const val TILE_COUNT: Int = GuideSceneWall.SIDES * GuideSceneWall.STACKS_PER_SIDE * GuideSceneWall.LAYERS

        /** 王牌的張數，不會被正常摸走，也不算在畫面顯示的剩餘張數內。 */
        const val DEAD_WALL_TILES: Int = 14

        /** 牌牆中已被摸走的張數，與畫面上顯示的剩餘張數相符。 */
        const val DRAWN_TILES: Int = TILE_COUNT - DEAD_WALL_TILES - MouseModeInfoPreview.WALL_REMAINING

        /** 牌牆目前的狀態。 */
        val WALL: GuideSceneWall = GuideSceneWall(
            drawnTiles = DRAWN_TILES,
            openingSide = 1,
            openingStack = DICE_POINTS.sum(),
            reservedStacks = DEAD_WALL_TILES / GuideSceneWall.LAYERS,
            indicatorFace = MouseModeInfoPreview.INDICATOR,
        )
    }
}
