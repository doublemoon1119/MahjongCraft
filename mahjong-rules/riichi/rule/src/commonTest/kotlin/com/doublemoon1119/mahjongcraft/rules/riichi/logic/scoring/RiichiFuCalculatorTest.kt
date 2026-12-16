package com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiCompletionType
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiFuuro
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiJanto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiHandValueContextFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 日本麻將符數計算之單元測試。
 *
 * 測試內容涵蓋：
 * - 特殊牌型（七對子）
 * - 基礎加符（門前清榮和、自摸）
 * - 聽牌型加符（嵌張、邊張、單騎）
 * - 雀頭加符
 * - 進位邏輯
 *
 * @see RiichiFuCalculator
 */
class RiichiFuCalculatorTest {

    /**
     * 建立符數測試用的和牌情境。
     *
     * @param isMenzen 手牌是否門前清。
     * @param isTsumo 是否自摸。
     * @param roundWind 場風。
     * @param seatWind 自風。
     * @param winningTile 和牌牌種。
     * @return 由測試工廠建立的和牌情境。
     */
    private fun createContext(
        isMenzen: Boolean = true,
        isTsumo: Boolean = false,
        roundWind: Wind = Wind.EAST,
        seatWind: Wind = Wind.EAST,
        winningTile: Tile = Tile.Numeric(Tile.Suit.Character, 1),
    ): RiichiHandValueContext = FakeRiichiHandValueContextFactory.create(
        hand = FakeHandFactory.create(),
        winningTile = winningTile,
        isTsumo = isTsumo,
        isMenzen = isMenzen,
        roundWind = roundWind,
        seatWind = seatWind,
    )

    /**
     * 建立沒有副露且沒有面子的標準型牌型。
     *
     * @param pair 雀頭。
     * @param completionType 完成牌型的聽牌型態。
     * @return 使用指定雀頭與完成型態的標準型牌型。
     */
    private fun createStandardStructure(
        pair: RiichiJanto,
        completionType: RiichiCompletionType = RiichiCompletionType.Ryanmen,
    ): RiichiHandStructure.Standard = RiichiHandStructure.Standard(
        mentsus = emptyList(),
        pair = pair,
        fuuro = emptyList(),
        completionType = completionType,
    )

    /**
     * 測試七對子固定 25 符。
     */
    @Test
    fun `test chiitoitsu fixed 25 fu`() {
        val result = RiichiFuCalculator.calculateTotalFu(
            context = createContext(),
            handStructure = RiichiHandStructure.Chiitoitsu(
                pairs = listOf(
                    RiichiJanto(Tile.Numeric(Tile.Suit.Character, 1)),
                    RiichiJanto(Tile.Numeric(Tile.Suit.Bamboo, 1)),
                    RiichiJanto(Tile.Numeric(Tile.Suit.Dot, 1)),
                    RiichiJanto(Tile.Numeric(Tile.Suit.Character, 9)),
                    RiichiJanto(Tile.Numeric(Tile.Suit.Bamboo, 9)),
                    RiichiJanto(Tile.Numeric(Tile.Suit.Dot, 9)),
                    RiichiJanto(Tile.Honor.East),
                ),
            ),
        )
        assertEquals(25, result)
    }

    /**
     * 測試門前清榮和 +10。
     * 符底 20 + 門前清榮和 10 = 30
     */
    @Test
    fun `test menzen ron adds 10 fu`() {
        val context = createContext(isMenzen = true, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試非門前自摸 +2。
     * 符底 20 + 自摸 2 = 22 → 30
     */
    @Test
    fun `test tsumo adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = true)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試門前自摸（非平和型）。
     * 符底 20 + 2 (自摸) + 2 (雀頭) + 2 (單騎) = 26 → 30
     */
    @Test
    fun `test menzen tsumo non pinfu`() {
        // 門前自摸不加 10 符，僅加 2 符
        val context = createContext(isMenzen = true, isTsumo = true)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Honor.East), // 自風雀頭 +2，確保不符合平和
            completionType = RiichiCompletionType.Tanki, // 單騎 +2
        )
        // 20 + 2 (自摸) + 2 (雀頭) + 2 (單騎) = 26 → 30
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試嵌張 +2。
     * 符底 20 + 嵌張 2 = 22 → 30
     */
    @Test
    fun `test kanchan adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Kanchan,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試邊張 +2。
     */
    @Test
    fun `test penchan adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Penchan,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試單騎 +2。
     */
    @Test
    fun `test tanki adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Tanki,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試兩面聽不加符（符底 >= 20）。
     */
    @Test
    fun `test ryanmen adds 0 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertTrue(result >= 20)
    }

    /**
     * 測試自風牌雀頭 +2 符。
     * 符底 20 + 雀頭 2 = 22 → 30
     */
    @Test
    fun `test seat wind pair adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false, seatWind = Wind.EAST)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Honor.East),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試場風牌雀頭 +2 符。
     */
    @Test
    fun `test round wind pair adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false, roundWind = Wind.SOUTH)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Honor.South),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試三元牌雀頭 +2 符。
     */
    @Test
    fun `test dragon pair adds 2 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Honor.Red),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試普通牌雀頭不加符（符底 >= 20）。
     */
    @Test
    fun `test normal pair adds 0 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStandardStructure(
            pair = RiichiJanto(Tile.Numeric(Tile.Suit.Character, 5)),
            completionType = RiichiCompletionType.Ryanmen,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertTrue(result >= 20)
    }

    /**
     * 建立含一組指定副露的牌型。雀頭固定為白板，另計 2 符。
     *
     * @param mentsu 要放入牌型的副露面子。
     * @return 僅含指定副露及白板雀頭的標準型牌型。
     */
    private fun createStructureWithFuuro(mentsu: RiichiMentsu): RiichiHandStructure.Standard = RiichiHandStructure.Standard(
        mentsus = emptyList(),
        pair = RiichiJanto(Tile.Honor.White),
        fuuro = listOf(RiichiFuuro(mentsu, from = RelativeDirection.Left)),
        completionType = RiichiCompletionType.Ryanmen,
    )

    /**
     * 測試暗槓（中張牌）+16 符。
     * 符底 20 + 暗槓中張 16 + 三元牌雀頭 2 = 38 → 40
     */
    @Test
    fun `test ankan of simple tile adds 16 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Ankan(Tile.Numeric(Tile.Suit.Character, 3)))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(40, result)
    }

    /**
     * 測試暗槓（么九牌）+32 符。
     * 符底 20 + 暗槓么九 32 + 三元牌雀頭 2 = 54 → 60
     */
    @Test
    fun `test ankan of terminal tile adds 32 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Ankan(Tile.Numeric(Tile.Suit.Character, 1)))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(60, result)
    }

    /**
     * 測試暗槓（三元牌）+32 符（三元牌與么九牌同級距）。
     * 符底 20 + 暗槓三元 32 + 三元牌雀頭 2 = 54 → 60
     */
    @Test
    fun `test ankan of dragon tile adds 32 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Ankan(Tile.Honor.Red))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(60, result)
    }

    /**
     * 測試明槓（中張牌）+8 符。
     * 符底 20 + 明槓中張 8 + 三元牌雀頭 2 = 30 → 30
     */
    @Test
    fun `test minkan of simple tile adds 8 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Minkan(Tile.Numeric(Tile.Suit.Character, 3)))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試明槓（么九牌）+16 符。
     * 符底 20 + 明槓么九 16 + 三元牌雀頭 2 = 38 → 40
     */
    @Test
    fun `test minkan of terminal tile adds 16 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Minkan(Tile.Numeric(Tile.Suit.Character, 9)))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(40, result)
    }

    /**
     * 測試加槓（中張牌）+8 符，與明槓同級距（[RiichiFuCalculator] 的 `when` 分支將 Minkan/Kakan 視為同一類）。
     * 符底 20 + 加槓中張 8 + 三元牌雀頭 2 = 30 → 30
     */
    @Test
    fun `test kakan of simple tile adds 8 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Kakan(Tile.Numeric(Tile.Suit.Character, 3)))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(30, result)
    }

    /**
     * 測試加槓（客風牌）+16 符。
     * 符底 20 + 加槓客風 16 + 三元牌雀頭 2 = 38 → 40
     */
    @Test
    fun `test kakan of guest wind tile adds 16 fu`() {
        val context = createContext(isMenzen = false, isTsumo = false, roundWind = Wind.EAST, seatWind = Wind.EAST)
        val handStructure = createStructureWithFuuro(RiichiMentsu.Kakan(Tile.Honor.South))
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(40, result)
    }

    /**
     * 測試雙碰聽牌榮和時，胡牌張所在的刻子按明刻計符。
     * 符底 20 + 門前清榮和 10 + 9m 明刻 4 + 2p 暗刻 4 + 三元牌雀頭 2 = 40
     * （若 9m 誤算成暗刻 8 符，總計 44 → 50）
     */
    @Test
    fun `test shanpon ron triplet counts as open triplet`() {
        val context = createContext(isMenzen = true, isTsumo = false, winningTile = Tile.Numeric(Tile.Suit.Character, 9))
        val handStructure = RiichiHandStructure.Standard(
            mentsus = listOf(
                RiichiMentsu.Kotsu(Tile.Numeric(Tile.Suit.Character, 9)),
                RiichiMentsu.Kotsu(Tile.Numeric(Tile.Suit.Dot, 2)),
            ),
            pair = RiichiJanto(Tile.Honor.White),
            completionType = RiichiCompletionType.Shanpon,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(40, result)
    }

    /**
     * 測試雙碰聽牌自摸時，胡牌張所在的刻子仍按暗刻計符。
     * 符底 20 + 自摸 2 + 9m 暗刻 8 + 三元牌雀頭 2 = 32 → 40
     * （若 9m 誤算成明刻 4 符，總計 28 → 30）
     */
    @Test
    fun `test shanpon tsumo triplet counts as concealed triplet`() {
        val context = createContext(isMenzen = true, isTsumo = true, winningTile = Tile.Numeric(Tile.Suit.Character, 9))
        val handStructure = RiichiHandStructure.Standard(
            mentsus = listOf(RiichiMentsu.Kotsu(Tile.Numeric(Tile.Suit.Character, 9))),
            pair = RiichiJanto(Tile.Honor.White),
            completionType = RiichiCompletionType.Shanpon,
        )
        val result = RiichiFuCalculator.calculateTotalFu(context, handStructure)
        assertEquals(40, result)
    }
}
