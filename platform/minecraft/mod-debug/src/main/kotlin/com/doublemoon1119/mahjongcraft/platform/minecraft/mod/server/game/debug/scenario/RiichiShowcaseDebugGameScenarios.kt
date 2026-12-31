package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario

/**
 * 宣傳截圖用的四人日麻 debug 情境：打到中盤、看起來像真的在打牌的桌面。
 *
 * - 呼叫者是莊家，從上家碰了發，手上是一般的進張中的牌，剛摸到下一張牌。
 * - 莊家與下家各打了八張，對家打了七張後立直，上家打了八張、其中一張被莊家碰走，牌河都混合字牌、么九與中張。
 * - 各情境的牌河與副露相同，只差呼叫者剛摸到的牌、之後的牌山與本場數。
 * - 牌河沒有相鄰的四萬與六萬。
 * - 呼叫者手上的五筒是赤牌，其他指定的五都是普通牌，每次載入都相同。
 * - 旁觀用的情境另外指定其他三家的手牌：下家聽三、六、九筒，對家立直聽二、五、八萬，上家還沒聽牌。
 */
object RiichiShowcaseDebugGameScenarios {
    /** 所有宣傳截圖情境。 */
    val all: List<DebugGameScenario> = listOf(
        // 剛摸到西風，還沒有聽牌，拍牌桌全景使用。打出西風後，下家摸切九筒，可以碰，拍選擇動作的畫面使用。
        showcaseScenario(
            id = "mahjongcraft:riichi/debug/showcase_midgame",
            drawnTile = Tile.Honor.West,
            waitingTiles = emptySet(),
            liveWallFront = listOf(NINE_DOT),
        ),
        // 剛摸到二條，自摸二、五條，有役牌發，拍和牌演出使用。
        showcaseScenario(id = "mahjongcraft:riichi/debug/showcase_tsumo", drawnTile = TWO_BAMBOO, waitingTiles = setOf(TWO_BAMBOO, FIVE_BAMBOO)),
        // 與上一個相同，但是一本場。輸家也要付本場的點數，每位玩家都有收付明細，拍結算面板使用。
        showcaseScenario(
            id = "mahjongcraft:riichi/debug/showcase_tsumo_repeat",
            drawnTile = TWO_BAMBOO,
            waitingTiles = setOf(TWO_BAMBOO, FIVE_BAMBOO),
            comboCount = 1,
        ),
        // 與全景情境相同，但是其他三家的手牌也像打到中盤，拍旁觀的畫面使用。
        showcaseScenario(
            id = "mahjongcraft:riichi/debug/showcase_spectate",
            drawnTile = Tile.Honor.West,
            waitingTiles = emptySet(),
            opponentHands = listOf(DOWNSTREAM_HAND, ACROSS_HAND, UPSTREAM_HAND),
        ),
    )

    /**
     * 建立宣傳截圖的牌桌。
     *
     * @param id 完整的 namespaced 情境 ID。
     * @param drawnTile 呼叫者剛摸到的牌。
     * @param waitingTiles 呼叫者的和牌張，不放進王牌區。
     * @param liveWallFront 之後依序摸到的牌。
     * @param comboCount 本場數。
     * @param opponentHands 下家、對家、上家的立牌。沒有指定時以填充牌補齊。
     * @return 情境。
     */
    private fun showcaseScenario(
        id: String,
        drawnTile: Tile,
        waitingTiles: Set<Tile>,
        liveWallFront: List<Tile> = emptyList(),
        comboCount: Int = 0,
        opponentHands: List<List<Tile>> = List(size = 3) { emptyList() },
    ): DebugGameScenario = SeatSetupScenario(
        id = id,
        invoker = SeatSpec(
            standingTiles = SHOWCASE_HAND,
            pons = listOf(ScenarioPon(tile = Tile.Honor.Green, from = RelativeDirection.Left)),
            drawnTile = drawnTile,
            discards = listOf(Tile.Honor.North, ONE_BAMBOO, NINE_CHARACTER, Tile.Honor.South, ONE_DOT, EIGHT_CHARACTER, Tile.Honor.White, SEVEN_BAMBOO),
        ),
        downstream = SeatSpec(
            standingTiles = opponentHands[0],
            discards = listOf(ONE_CHARACTER, Tile.Honor.North, NINE_BAMBOO, Tile.Honor.East, TWO_DOT, EIGHT_CHARACTER, Tile.Honor.Red, SIX_BAMBOO),
        ),
        across = SeatSpec(
            standingTiles = opponentHands[1],
            discards = listOf(Tile.Honor.South, ONE_CHARACTER, Tile.Honor.West, NINE_BAMBOO, FOUR_DOT, SEVEN_BAMBOO, TWO_BAMBOO),
            riichiTile = THREE_DOT,
        ),
        upstream = SeatSpec(
            standingTiles = opponentHands[2],
            discards = listOf(Tile.Honor.North, NINE_CHARACTER, ONE_DOT, Tile.Honor.East, THREE_CHARACTER, SIX_DOT, Tile.Honor.Red),
        ),
        liveWallFront = liveWallFront,
        waitingTiles = waitingTiles,
        comboCount = comboCount,
        redFives = setOf(FIVE_DOT),
    )
}

/** 宣傳情境呼叫者的立牌：二三四萬、五六七筒、九筒對子、三四條，等二、五條。順序與自動理牌相同。 */
private val SHOWCASE_HAND: List<Tile> = listOf(
    Tile.Numeric(Tile.Suit.Character, 2),
    Tile.Numeric(Tile.Suit.Character, 3),
    Tile.Numeric(Tile.Suit.Character, 4),
    Tile.Numeric(Tile.Suit.Dot, 5),
    Tile.Numeric(Tile.Suit.Dot, 6),
    Tile.Numeric(Tile.Suit.Dot, 7),
    Tile.Numeric(Tile.Suit.Dot, 9),
    Tile.Numeric(Tile.Suit.Dot, 9),
    Tile.Numeric(Tile.Suit.Bamboo, 3),
    Tile.Numeric(Tile.Suit.Bamboo, 4),
)

/**
 * 依花色建立手牌。
 *
 * @param characters 萬子的數字。
 * @param dots 筒子的數字。
 * @param bamboos 條子的數字。
 * @param honors 字牌。
 * @return 手牌，順序與自動理牌相同。
 */
private fun handOf(characters: List<Int> = emptyList(), dots: List<Int> = emptyList(), bamboos: List<Int> = emptyList(), honors: List<Tile> = emptyList()): List<Tile> = characters.map { Tile.Numeric(Tile.Suit.Character, it) } + dots.map { Tile.Numeric(Tile.Suit.Dot, it) } + bamboos.map { Tile.Numeric(Tile.Suit.Bamboo, it) } + honors

/** 旁觀情境下家的立牌，等三、六、九筒。 */
private val DOWNSTREAM_HAND: List<Tile> = handOf(characters = listOf(6, 7, 8), dots = listOf(4, 5, 6, 7, 8), bamboos = listOf(2, 3, 4, 5, 5))

/** 旁觀情境對家的立牌，等二、五、八萬。 */
private val ACROSS_HAND: List<Tile> = handOf(characters = listOf(3, 4, 5, 6, 7), dots = listOf(2, 3, 4), bamboos = listOf(5, 6, 7, 8, 8))

/** 旁觀情境上家的立牌，還沒聽牌。 */
private val UPSTREAM_HAND: List<Tile> = handOf(
    characters = listOf(2, 5, 5),
    dots = listOf(8, 8, 8),
    bamboos = listOf(1, 1, 6, 7, 8),
    honors = listOf(Tile.Honor.White, Tile.Honor.White),
)

/** 三萬。 */
private val THREE_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 3)

/** 八萬。 */
private val EIGHT_CHARACTER: Tile = Tile.Numeric(Tile.Suit.Character, 8)

/** 一筒。 */
private val ONE_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 1)

/** 五筒。 */
private val FIVE_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 5)

/** 二筒。 */
private val TWO_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 2)

/** 三筒。 */
private val THREE_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 3)

/** 四筒。 */
private val FOUR_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 4)

/** 六筒。 */
private val SIX_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 6)

/** 九筒。 */
private val NINE_DOT: Tile = Tile.Numeric(Tile.Suit.Dot, 9)

/** 一條。 */
private val ONE_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 1)

/** 二條。 */
private val TWO_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 2)

/** 五條。 */
private val FIVE_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 5)

/** 六條。 */
private val SIX_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 6)

/** 七條。 */
private val SEVEN_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 7)
