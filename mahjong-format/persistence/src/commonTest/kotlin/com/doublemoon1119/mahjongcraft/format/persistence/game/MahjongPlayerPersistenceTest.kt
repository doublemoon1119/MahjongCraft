package com.doublemoon1119.mahjongcraft.format.persistence.game
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PlainDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.isRiichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPaoHand
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPaoLiability
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanReadyKind
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid
/** 驗證玩家完整權威狀態的 encoded persistence round-trip。 */
class MahjongPlayerPersistenceTest {
    /** persistence 測試使用的 JSON 編解碼器。 */
    private val json = Json

    /** 內建牌河的 persistence registry。 */
    private val discardPileRegistry = bundledPersistenceRegistries().discardPiles

    /** 內建流局原因的 persistence registry。 */
    private val exhaustiveDrawReasonRegistry = bundledPersistenceRegistries().exhaustiveDrawReasons

    /** 內建擴充動作的 persistence registry。 */
    private val extensionGameActionRegistry = bundledPersistenceRegistries().extensionGameActions

    /** 驗證日麻玩家的隱藏狀態、牌河與動作歷史皆能完整還原。 */
    @Test
    fun `riichi player round-trips with all authoritative state`() {
        val standingTile = redFive(Tile.Suit.Character)
        val lastDrawn = identified(Tile.Honor.Red)
        val riichiTile = identified(Tile.Numeric(Tile.Suit.Dot, 3))
        val takenDiscard = identified(Tile.Numeric(Tile.Suit.Bamboo, 7))
        val discardPile = RiichiDiscardPile()
            .discard(DiscardEntry(tile = riichiTile, components = RiichiDiscardComponents.declaration()))
            .discard(DiscardEntry(tile = takenDiscard, isTaken = true))
        val player = MahjongPlayer(
            id = Uuid.random(),
            initialSeatIndex = Wind.WEST.ordinal,
            hand = Hand(tiles = listOf(standingTile), lastDrawn = lastDrawn),
            discardPile = discardPile,
            components = ComponentSet.EMPTY.with(RiichiPlayerComponents.PAO_LIABILITY, RiichiPaoLiability(RiichiPaoYaku.Daisangen, RelativeDirection.Left)).with(RiichiPlayerComponents.PERMANENT_FURITEN, Unit).merge(
                higher = riichiDeclarationComponents(
                    declarationTile = riichiTile,
                    isIppatsu = true,
                ),
            ),
            score = 31_200,
            seatWind = Wind.SOUTH,
            passedTilesInRound = setOf(Tile.Honor.White, Tile.Numeric(Tile.Suit.Dot, 5)),
            actionHistory = listOf(
                RIICHI_GAME_ACTION,
                GameAction.Discard(riichiTile.id),
                GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal),
            ),
        )

        val restored = encodedRoundTrip(player)

        assertPlayerCommonState(player, restored)
        assertEquals(player.components, restored.components)
        val restoredEntries = assertIs<RiichiDiscardPile>(restored.discardPile).entries
        assertEquals(listOf(riichiTile, takenDiscard), restoredEntries.map { it.tile })
        assertEquals(listOf(true, false), restoredEntries.map { it.isRiichiDeclaration })
        assertEquals(listOf(false, true), restoredEntries.map { it.isTaken })
    }

    /** 驗證沒有規則組件的台麻玩家仍能完整還原。 */
    @Suppress("DEPRECATION")
    @Test
    fun `taiwan player round-trips without rule components`() {
        val discard = identified(Tile.Extension(TaiwanTileTypes.PLUM))
        val player = MahjongPlayer(
            id = Uuid.random(),
            initialSeatIndex = Wind.EAST.ordinal,
            seatWind = Wind.EAST,
            discardPile = TaiwanDiscardPile().discard(DiscardPile.DiscardEntry(discard, isTaken = true)),
            score = 16,
        )

        val restored = encodedRoundTrip(player)

        assertPlayerCommonState(player, restored)
        assertEquals(ComponentSet.EMPTY, restored.components)
        val restoredEntry = assertIs<TaiwanDiscardPile>(restored.discardPile).entries.single()
        assertEquals(discard, restoredEntry.tile)
        assertEquals(true, restoredEntry.isTaken)
    }

    /** 驗證使用共用牌河的玩家能完整還原，包括被取走的捨牌。 */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `player with a plain discard pile round-trips`() {
        val discard = identified(Tile.Extension(TaiwanTileTypes.PLUM))
        val player = MahjongPlayer(
            id = Uuid.random(),
            initialSeatIndex = Wind.EAST.ordinal,
            seatWind = Wind.EAST,
            discardPile = PlainDiscardPile().discard(DiscardPile.DiscardEntry(discard, isTaken = true)),
            score = 16,
        )

        val restored = encodedRoundTrip(player)

        assertPlayerCommonState(player, restored)
        assertEquals(ComponentSet.EMPTY, restored.components)
        val restoredEntry = assertIs<PlainDiscardPile>(restored.discardPile).entries.single()
        assertEquals(discard, restoredEntry.tile)
        assertEquals(true, restoredEntry.isTaken)
    }

    /** 驗證台麻玩家的宣告聽牌、過水與包牌責任都能完整還原。 */
    @Test
    fun `taiwan player round-trips with rule components`() {
        val player = MahjongPlayer(
            id = Uuid.random(),
            initialSeatIndex = Wind.SOUTH.ordinal,
            seatWind = Wind.SOUTH,
            discardPile = PlainDiscardPile(),
            components = ComponentSet.EMPTY
                .with(TaiwanPlayerComponents.READY_DECLARATION, TaiwanReadyKind.EARTHLY)
                .with(TaiwanPlayerComponents.PASSED_WIN, Unit)
                .with(TaiwanPlayerComponents.PAO_LIABILITY, TaiwanPaoLiability(TaiwanPaoHand.BIG_WINDS, RelativeDirection.Across)),
            score = 0,
        )

        val restored = encodedRoundTrip(player)

        assertPlayerCommonState(player, restored)
        assertEquals(player.components, restored.components)
    }

    /**
     * 將玩家編碼成 JSON 後解碼並還原成領域模型。
     *
     * @param player 要進行存檔往返驗證的玩家狀態。
     * @return 經 JSON 編解碼還原的玩家狀態。
     */
    private fun encodedRoundTrip(player: MahjongPlayer): MahjongPlayer {
        val encoded = json.encodeToString(
            serializer = MahjongPlayerPersistenceDto.serializer(),
            value = player.toPersistenceDto(
                discardPileRegistry = discardPileRegistry,
                exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
                extensionGameActionRegistry = extensionGameActionRegistry,
                componentRegistry = bundledPersistenceRegistries().components,
            ),
        )
        return json.decodeFromString(MahjongPlayerPersistenceDto.serializer(), encoded).toDomain(
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
        )
    }

    /**
     * 比對不依賴牌河具體實作的玩家權威狀態。
     *
     * @param expected 原始玩家狀態。
     * @param actual 存檔往返後的玩家狀態。
     */
    private fun assertPlayerCommonState(expected: MahjongPlayer, actual: MahjongPlayer) {
        assertEquals(expected.id, actual.id)
        assertEquals(expected.initialSeatIndex, actual.initialSeatIndex)
        assertEquals(expected.hand, actual.hand)
        assertEquals(expected.score, actual.score)
        assertEquals(expected.seatWind, actual.seatWind)
        assertEquals(expected.passedTilesInRound, actual.passedTilesInRound)
        assertEquals(expected.actionHistory, actual.actionHistory)
    }

    /**
     * 為指定牌種建立具有隨機識別碼的測試牌。
     *
     * @param tile 測試牌的牌種。
     * @return 帶有獨立 UUID 的測試牌。
     */
    private fun identified(tile: Tile): IdentifiedTile = IdentifiedTile(Uuid.random(), tile)
}

/**
 * 建立帶赤寶牌特性與赤五外觀的牌張。
 *
 * @param suit 赤五的花色。
 * @return 新的赤五牌張。
 */
private fun redFive(suit: Tile.Suit): IdentifiedTile = RiichiTileValues.redFive(suit).let { IdentifiedTile(Uuid.random(), it.tile, it.components) }
