package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory

/**
 * 將文字牌例轉為牌面。
 *
 * 數牌寫成點數加花色，例如 `123m`。m、p、s 分別是萬、筒、條。字牌依序以 E、S、W、N、C、F、B 表示東南西北中發白。
 *
 * @param text 牌例，空白可省略。
 * @return 依書寫順序排列的牌面。
 */
internal fun tilesOf(text: String): List<Tile> {
    val pendingValues = mutableListOf<Int>()
    return buildList {
        text.filterNot { it == ' ' }.forEach { symbol ->
            when {
                symbol.isDigit() -> pendingValues += symbol.digitToInt()
                symbol in SUITS -> {
                    pendingValues.forEach { add(Tile.Numeric(SUITS.getValue(symbol), it)) }
                    pendingValues.clear()
                }
                else -> add(HONORS.getValue(symbol))
            }
        }
        check(pendingValues.isEmpty()) { "Numbers without a suit in '$text'" }
    }
}

/**
 * 建立計番輸入。預設為東圈、南家，和別人打出的牌。
 *
 * @param standing 不含和牌張的手牌。
 * @param winning 和牌張。
 * @param melds 副露，每副以種類開頭，例如 `chi 123m`、`pon EEE`、`kan 2222p`（明槓）、`ankan CCCC`（暗槓）。
 * @param isTsumo 是否自摸。
 * @param flowers 已補出的花牌。
 * @param situation 和牌情境。
 * @return 計番輸入。
 */
internal fun handOf(
    standing: String,
    winning: String,
    melds: List<String> = emptyList(),
    isTsumo: Boolean = false,
    flowers: List<Tile> = emptyList(),
    situation: GuobiaoWinSituation = GuobiaoWinSituation(),
): GuobiaoHandValueContext = GuobiaoHandValueContext(
    hand = FakeHandFactory.create(tiles = tilesOf(standing), melds = melds.map(::meldOf)),
    winningTileValue = TileValue(tilesOf(winning).single()),
    isTsumo = isTsumo,
    roundWind = Wind.EAST,
    seatWind = Wind.SOUTH,
    flowers = flowers,
    situation = situation,
)

/**
 * 取得成立的番種，重複成立時重複列出。
 *
 * @return 依番種宣告順序排列的番種。
 */
internal fun GuobiaoHandValueResult.fanTypes(): List<GuobiaoFanType> = fanResults.flatMap { result -> List(result.count) { result.type } }

/**
 * 建立一副副露。
 *
 * @param text 種類與牌面。
 * @return 來源合法的副露。
 */
internal fun meldOf(text: String): Meld {
    val (kind, faces) = text.split(' ')
    val tiles = tilesOf(faces).map { FakeIdentifiedTileFactory.create(it) }
    val type = when (kind) {
        "chi" -> MeldType.Chi
        "pon" -> MeldType.Pon
        "kan" -> MeldType.OpenKan
        "addedkan" -> MeldType.AddedKan
        "ankan" -> MeldType.ClosedKan
        else -> error("Unknown meld kind '$kind'")
    }
    val isClosed = type == MeldType.ClosedKan
    return Meld(
        type = type,
        tiles = tiles,
        sourceTile = if (isClosed) null else tiles.last(),
        sourceDirection = if (isClosed) RelativeDirection.Self else RelativeDirection.Left,
        publiclyRevealedTileIds = if (isClosed) emptySet() else tiles.map { it.id }.toSet(),
        faceDownTileIds = emptySet(),
    )
}

/** 花色代號。 */
private val SUITS: Map<Char, Tile.Suit> = mapOf('m' to Tile.Suit.Character, 'p' to Tile.Suit.Dot, 's' to Tile.Suit.Bamboo)

/** 字牌代號。 */
private val HONORS: Map<Char, Tile> = mapOf(
    'E' to Tile.Honor.East,
    'S' to Tile.Honor.South,
    'W' to Tile.Honor.West,
    'N' to Tile.Honor.North,
    'C' to Tile.Honor.Red,
    'F' to Tile.Honor.Green,
    'B' to Tile.Honor.White,
)
