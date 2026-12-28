package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.windText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviewRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證成員卡片內容的組成與降級玩家清單。 */
class RoomMemberPresentationTest {
    /** 只登記一個帶牌面範圍的公開指示器。 */
    private val displays = PublicPlayerIndicatorDisplayRegistryImpl().apply {
        register(PublicPlayerIndicatorDisplayDefinition(RANGE_INDICATOR_ID, PublicPlayerIndicatorDisplay(RANGE_TRANSLATION_KEY, tileRange = TILE_RANGE)))
    }

    /** 使用上面登記表建立的成員呈現器。 */
    private val presentation = RoomMemberPresentation(
        indicatorTextResolver = PublicPlayerIndicatorTextResolver(displays),
        indicatorIconResolver = PublicPlayerIndicatorIconResolver(displays, ClientTablePropPreviewRegistry()),
    )

    /** 非莊家的第一列只有自風。 */
    @Test
    fun `starts the rows with the seat wind`() {
        val rows = presentation.infoRows(entry(seatWind = Wind.SOUTH), dealerPlayerId = OTHER_PLAYER_ID)

        assertEquals(PlayerInfoStyle.WIND_COLOR, rows.first().color)
        val content = assertIs<TranslatableContents>(rows.first().text.contents)
        assertEquals(MinecraftMessageKeys.TILE_HONOR_SOUTH, content.key)
    }

    /** 莊家的自風後方帶標記。 */
    @Test
    fun `marks the dealer after the seat wind`() {
        val rows = presentation.infoRows(entry(), dealerPlayerId = PLAYER_ID)

        assertContains(rows.first().text.string, RoomMemberPresentation.DEALER_MARKER)
    }

    /** 分數列使用千分位格式。 */
    @Test
    fun `formats the score with thousands separators`() {
        val rows = presentation.infoRows(entry(score = 25000), dealerPlayerId = null)

        assertEquals("25,000", rows[1].text.string)
        assertEquals(PlayerInfoStyle.SCORE_COLOR, rows[1].color)
    }

    /** 負分同樣套用千分位格式。 */
    @Test
    fun `formats a negative score`() {
        assertEquals("-1,200", formatRoomInteger(-1200))
    }

    /** 沒有指示器時只有自風與分數兩列。 */
    @Test
    fun `builds two rows without indicators`() {
        assertEquals(2, presentation.infoRows(entry(), dealerPlayerId = null).size)
    }

    /** 指示器接在分數之後，依原順序排列。 */
    @Test
    fun `appends every indicator after the score`() {
        val rows = presentation.infoRows(
            player = entry(indicators = listOf(PublicPlayerIndicator("mahjongcraft:riichi"), PublicPlayerIndicator("mahjongcraft:furiten"))),
            dealerPlayerId = null,
        )

        assertEquals(4, rows.size)
        assertEquals("mahjongcraft:riichi", rows[2].text.string)
        assertEquals("mahjongcraft:furiten", rows[3].text.string)
    }

    /** 指示器的牌面範圍跟玩家資訊面板一樣接在文字後面。 */
    @Test
    fun `carries the tile range of an indicator`() {
        val rows = presentation.infoRows(entry(indicators = listOf(PublicPlayerIndicator(RANGE_INDICATOR_ID))), dealerPlayerId = null)

        assertEquals(TILE_RANGE, rows[2].tileRange)
        assertEquals(RANGE_TRANSLATION_KEY, assertIs<TranslatableContents>(rows[2].text.contents).key)
        assertNull(rows[2].icon)
    }

    /** 四個自風各自對應到自己的翻譯 key。 */
    @Test
    fun `maps every seat wind to its own key`() {
        val keys = Wind.entries.map { wind ->
            assertIs<TranslatableContents>(windText(wind).contents).key
        }

        assertEquals(keys.toSet().size, keys.size, "Expected every seat wind to use its own translation key.")
        assertEquals(MinecraftMessageKeys.TILE_HONOR_EAST, keys[Wind.EAST.ordinal])
    }

    /** 降級清單依座位順序保留自風與分數。 */
    @Test
    fun `keeps seat order and scores in the fallback roster`() {
        val entries = roomMemberEntriesFrom(
            players = listOf(snapshot(Wind.EAST, score = 30000), snapshot(Wind.SOUTH, score = 20000)),
            aiPlayerIds = emptySet(),
            resolvePlayerName = { _, _ -> "Player" },
        )

        assertEquals(listOf(0, 1), entries.map { it.seatIndex })
        assertEquals(listOf(Wind.EAST, Wind.SOUTH), entries.map { it.seatWind })
        assertEquals(listOf(30000, 20000), entries.map { it.score })
    }

    /** 真人玩家的名稱交由呼叫端解析，解析不到時保留 null。 */
    @Test
    fun `leaves an unresolved human name null`() {
        val entries = roomMemberEntriesFrom(listOf(snapshot(Wind.EAST)), aiPlayerIds = emptySet(), resolvePlayerName = { _, _ -> null })

        assertNull(entries.single().playerName)
    }

    /** 缺少 AI 名稱時才使用快照順序的備援編號。 */
    @Test
    fun `uses fallback bot names when shared resolver has no name`() {
        val players = listOf(snapshot(Wind.EAST), snapshot(Wind.SOUTH))
        val entries = roomMemberEntriesFrom(
            players = players,
            aiPlayerIds = players.map { it.id }.toSet(),
            resolvePlayerName = { _, isAi ->
                assertEquals(true, isAi)
                null
            },
        )

        assertEquals(2, entries.count { it.isAi })
        assertEquals(2, entries.mapNotNull { it.playerName }.toSet().size, "Expected the two AI players to get different display names.")
    }

    /** 已解析的具名角色與機器人編號不被快照備援名稱覆蓋。 */
    @Test
    fun `fallback roster retains names from the shared resolver`() {
        val players = listOf(snapshot(Wind.EAST), snapshot(Wind.SOUTH))
        val names = mapOf(players[0].id to "Actor", players[1].id to "AI 1")
        val entries = roomMemberEntriesFrom(
            players = players,
            aiPlayerIds = players.map { it.id }.toSet(),
            resolvePlayerName = { id, _ -> names[id] },
        )

        assertEquals(listOf("Actor", "AI 1"), entries.map { it.playerName })
    }

    /** 降級清單不含規則公開指示器。 */
    @Test
    fun `carries no indicators in the fallback roster`() {
        val entries = roomMemberEntriesFrom(listOf(snapshot(Wind.EAST)), aiPlayerIds = emptySet(), resolvePlayerName = { _, _ -> "Player" })

        assertEquals(emptyList(), entries.single().indicators)
    }

    /**
     * 建立測試用的資訊列來源。
     *
     * @param seatWind 玩家自風。
     * @param score 玩家分數。
     * @param indicators 公開指示器清單。
     * @return 使用指定資訊的玩家項目。
     */
    private fun entry(
        seatWind: Wind = Wind.EAST,
        score: Int = 25000,
        indicators: List<PublicPlayerIndicator> = emptyList(),
    ) = MahjongPlayerInfoEntry(
        playerId = PLAYER_ID,
        playerName = "Player",
        isAi = false,
        seatIndex = seatWind.ordinal,
        seatWind = seatWind,
        score = score,
        indicators = indicators,
    )

    /**
     * 建立測試用的玩家快照。
     *
     * @param seatWind 玩家自風。
     * @param score 玩家分數。
     * @return 具有指定自風及分數的玩家快照。
     */
    private fun snapshot(seatWind: Wind, score: Int = 25000) = FakeMahjongPlayerFactory.create(initialSeat = seatWind)
        .copy(score = score)
        .toSnapshot(isVisible = true, revealsClosedKanTiles = false)

    /** 測試共用的玩家識別碼。 */
    private companion object {
        /** 測試用的玩家 ID。 */
        val PLAYER_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 另一位測試用玩家的 ID。 */
        val OTHER_PLAYER_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 帶牌面範圍的指示器識別碼。 */
        const val RANGE_INDICATOR_ID = "mahjongcraft:test_range"

        /** 帶牌面範圍的指示器翻譯 key。 */
        const val RANGE_TRANSLATION_KEY = "mahjongcraft.test.range"

        /** 測試用的牌面範圍。 */
        val TILE_RANGE = TileFaceRange(firstAssetKey = "m1", lastAssetKey = "m9")
    }
}
