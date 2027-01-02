package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.RoundOutcomeDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandToRun
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.shownText
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/**
 * [buildRoundResultChatMessage]／[buildMatchResultChatMessage] 的單元測試。只涵蓋不需要真正 Minecraft client 執行環境的分支，
 * 真人玩家名稱解析需要 `Minecraft.getInstance()`，留給實機驗證。
 */
class GameEventChatNotifierTest {
    @BeforeTest
    fun bootstrapMinecraft() {
        MinecraftTestBootstrap.ensure()
    }

    /** 以內建登記解析動作訊息的測試 registry。 */
    private val actionVocabularyRegistry = GameActionVocabularyRegistryImpl().apply { BuiltInMinecraftMahjongExtension.registerGameActionVocabulary(this) }

    /** 測試結算用的結果名稱 registry。 */
    private val roundOutcomeDisplayNameRegistry = RoundOutcomeDisplayNameRegistryImpl()

    /** 測試流局原因用的顯示名稱 registry。 */
    private val exhaustiveDrawReasonDisplayNameRegistry = ExhaustiveDrawReasonDisplayNameRegistryImpl()

    /** 每位玩家一行，前後分數與名次原樣使用伺服器的值，依結算後名次排列，分數沒變的玩家也列出。 */
    @Test
    fun `round result lists every player with the server's scores and ranks`() {
        val winner = player(seatIndex = 0, previousScore = 25_000, currentScore = 43_000, previousRank = 1, currentRank = 1)
        val unchanged = player(seatIndex = 1, previousScore = 25_000, currentScore = 25_000, previousRank = 2, currentRank = 2)
        val payerA = player(seatIndex = 2, previousScore = 25_000, currentScore = 19_000, previousRank = 3, currentRank = 4)
        val payerB = player(seatIndex = 3, previousScore = 25_000, currentScore = 19_000, previousRank = 4, currentRank = 3)

        val message = buildMessage(result(BuiltInRoundOutcomeIds.TSUMO, players = listOf(winner, unchanged, payerA, payerB)))

        val lines = message.playerLines()
        assertEquals(listOf(winner, unchanged, payerB, payerA).map { it.playerId.take(4) }, lines.map { it.args[0].toString() })
        assertEquals(listOf("1", "1", "→", "25000", "43000"), lines[0].args.drop(1).map { it.toString() })
        assertEquals(listOf("2", "2", "→", "25000", "25000"), lines[1].args.drop(1).map { it.toString() })
        assertEquals(listOf("4", "3", "↑", "25000", "19000"), lines[2].args.drop(1).map { it.toString() })
        assertEquals(listOf("3", "4", "↓", "25000", "19000"), lines[3].args.drop(1).map { it.toString() })
    }

    /** 本局結束時以本局結束為標題。和牌後本局繼續時改以和牌為標題。 */
    @Test
    fun `a continuing win is titled as a win instead of a round end`() {
        assertEquals(MinecraftMessageKeys.ROUND_RESULT_BROADCAST, buildMessage(result(BuiltInRoundOutcomeIds.TSUMO)).titleKey())
        assertEquals(
            expected = MinecraftMessageKeys.CONTINUING_WIN_RESULT_BROADCAST,
            actual = buildMessage(result(BuiltInRoundOutcomeIds.TSUMO, roundContinues = true)).titleKey(),
        )
    }

    /** 自摸與榮和使用規則的動作名稱。 */
    @Test
    fun `tsumo and ron use the rule's wording`() {
        val tsumoKey = requireNotNull(actionVocabularyRegistry.find(RULE_MODULE_ID, BuiltInGameActionIds.TSUMO)).labelKey
        val ronKey = requireNotNull(actionVocabularyRegistry.find(RULE_MODULE_ID, BuiltInGameActionIds.RON)).labelKey

        assertEquals(tsumoKey, buildMessage(result(BuiltInRoundOutcomeIds.TSUMO)).outcomeKey())
        assertEquals(ronKey, buildMessage(result(BuiltInRoundOutcomeIds.RON)).outcomeKey())
    }

    /** 其他結果依序查特殊結果與流局原因名稱，都沒有登記時流局使用通用流局文字、和牌顯示結果 ID。 */
    @Test
    fun `other outcomes use registered names before falling back by kind`() {
        roundOutcomeDisplayNameRegistry.register(RoundOutcomeDisplayNameDefinition(SPECIAL_OUTCOME_ID, "test.special_outcome"))
        exhaustiveDrawReasonDisplayNameRegistry.register(ExhaustiveDrawReasonDisplayNameDefinition(DRAW_REASON_ID, "test.draw_reason"))

        assertEquals("test.special_outcome", buildMessage(result(SPECIAL_OUTCOME_ID)).outcomeKey())
        assertEquals("test.draw_reason", buildMessage(result(DRAW_REASON_ID, kind = RoundResultKindDto.DRAW)).outcomeKey())
        assertEquals(
            expected = MinecraftMessageKeys.GAME_ACTION_EXHAUSTIVE_DRAW,
            actual = buildMessage(result(UNKNOWN_OUTCOME_ID, kind = RoundResultKindDto.DRAW)).outcomeKey(),
        )
        assertEquals(UNKNOWN_OUTCOME_ID, buildMessage(result(UNKNOWN_OUTCOME_ID)).outcomeArgument().string)
    }

    /**
     * 以測試的名稱解析組出結算訊息，名稱為玩家 ID 的前四碼。
     *
     * @param result 結算 payload。
     * @return 結算聊天訊息。
     */
    private fun buildMessage(result: RoundResultPayloadDto): Component = buildRoundResultChatMessage(
        result = result,
        actionVocabularyRegistry = actionVocabularyRegistry,
        roundOutcomeDisplayNameRegistry = roundOutcomeDisplayNameRegistry,
        exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNameRegistry,
        playerDisplayName = { id, _ -> id.toString().take(4) },
    )

    /**
     * 建立一筆結算結果。沒指定玩家時為兩名分數不變的 AI。
     *
     * @param outcomeId 結算結果識別碼。
     * @param kind 結算種類。
     * @param roundContinues 本局結束後是否繼續下一局。
     * @param players 結算前後分數與名次資料。
     * @return 以隨機對局 ID 建立的結果 payload。
     */
    private fun result(
        outcomeId: String,
        kind: RoundResultKindDto = RoundResultKindDto.WIN,
        roundContinues: Boolean = false,
        players: List<RoundResultPlayerDto> = listOf(
            player(seatIndex = 0, previousScore = 25_000, currentScore = 25_000, previousRank = 1, currentRank = 1),
            player(seatIndex = 1, previousScore = 25_000, currentScore = 25_000, previousRank = 2, currentRank = 2),
        ),
    ) = RoundResultPayloadDto(
        gameId = Uuid.random().toString(),
        ruleModuleId = RULE_MODULE_ID,
        outcomeId = outcomeId,
        kind = kind,
        roundContinues = roundContinues,
        players = players,
    )

    /**
     * 建立一名 AI 玩家的結算前後值。
     *
     * @param seatIndex 座位索引。
     * @param previousScore 結算前分數。
     * @param currentScore 結算後分數。
     * @param previousRank 結算前名次。
     * @param currentRank 結算後名次。
     * @return 含隨機玩家 ID 的結算資料。
     */
    private fun player(
        seatIndex: Int,
        previousScore: Int,
        currentScore: Int,
        previousRank: Int,
        currentRank: Int,
    ) = RoundResultPlayerDto(
        playerId = Uuid.random().toString(),
        seatIndex = seatIndex,
        isAi = true,
        previousScore = previousScore,
        currentScore = currentScore,
        previousRank = previousRank,
        currentRank = currentRank,
    )

    /**
     * 訊息標題的翻譯鍵。
     *
     * @receiver 待讀取標題的訊息。
     * @return 標題的 translation key。非翻譯文字時為 `null`。
     */
    private fun Component.titleKey(): String? = (contents as? TranslatableContents)?.key

    /**
     * 標題中結算結果文字的參數。
     *
     * @receiver 結算訊息。
     * @return 標題第一個參數的文字。
     */
    private fun Component.outcomeArgument(): Component = (contents as TranslatableContents).args[0] as Component

    /**
     * 標題中結算結果文字的翻譯鍵。
     *
     * @receiver 結算訊息。
     * @return 結果文字的 translation key。非翻譯文字時為 `null`。
     */
    private fun Component.outcomeKey(): String? = (outcomeArgument().contents as? TranslatableContents)?.key

    /**
     * hover 詳情中每位玩家的一行。
     *
     * @receiver 結算訊息。
     * @return hover 詳情內的玩家行。
     */
    private fun Component.playerLines(): List<TranslatableContents> = hoverDetails()?.siblings
        .orEmpty()
        .mapNotNull { it.contents as? TranslatableContents }
        .filter { it.key == MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE }

    /**
     * 取得簡短 round-result 訊息的 hover 詳情。
     *
     * @receiver 要搜尋 hover 的文字。
     * @return 直接或巢狀 hover 的內容。未找到時為 `null`。
     */
    private fun Component.hoverDetails(): Component? = style.hoverEvent?.shownText
        ?: siblings.firstNotNullOfOrNull { it.hoverDetails() }

    /** 帶提示與歷史入口的終局訊息，每位玩家一行。 */
    @Test
    fun `test match result contains a stable history click and hint immediately`() {
        val command = "/mahjongcraft_client history chat_entry local-token"
        val message = buildMatchResultChatMessage(
            result = matchResult(matchPlayer(rank = 1, score = 30000), matchPlayer(rank = 2, score = 20000)),
            historyCommand = command,
        ) { id, _ -> id.toString().take(4) }
        val label = message.siblings.last()
        assertEquals(command, label.style.clickEvent?.commandToRun)
        val details = requireNotNull(label.hoverDetails())
        val hintCount = details.descendants().count { (it.contents as? TranslatableContents)?.key == "mahjongcraft.history_screen.open_hint" }
        assertEquals(1, hintCount)
        assertEquals(2, details.siblings.count { (it.contents as? TranslatableContents)?.key == "mahjongcraft.message.ranking_line" })
    }

    /** 沒有歷史入口時不附提示與點擊命令。 */
    @Test
    fun `match result without a history command has no hint`() {
        val message = buildMatchResultChatMessage(result = matchResult(matchPlayer(rank = 1, score = 25000)), historyCommand = null) { _, _ -> "name" }

        assertNull(message.siblings.last().style.clickEvent)
        val details = requireNotNull(message.hoverDetails())
        assertEquals(0, details.descendants().count { (it.contents as? TranslatableContents)?.key == "mahjongcraft.history_screen.open_hint" })
    }

    /**
     * 遞迴列出文字與巢狀說明，不依賴 Minecraft 的實際語系載入。
     *
     * @return 包含目前文字的所有後代節點。
     */
    private fun Component.descendants(): Sequence<Component> = sequence {
        yield(this@descendants)
        siblings.forEach { yieldAll(it.descendants()) }
    }

    /** 名次、分數與是否為 AI 原樣使用伺服器的值，依名次排列，不依封包裡的順序。 */
    @Test
    fun `lists players by the server's rank with the server's scores`() {
        val first = matchPlayer(rank = 1, score = 30000, isAi = true)
        val second = matchPlayer(rank = 2, score = 25000)
        val third = matchPlayer(rank = 3, score = 25000, isAi = true)
        val fourth = matchPlayer(rank = 4, score = 20000)
        val resolved = mutableListOf<Pair<String, Boolean>>()

        val message = buildMatchResultChatMessage(result = matchResult(third, first, fourth, second), historyCommand = null) { id, isAi ->
            resolved += id.toString() to isAi
            id.toString().take(4)
        }

        val details = requireNotNull(message.hoverDetails())
        assertEquals(false, details.string.startsWith("\n"))
        val rankingLines = details.siblings
            .mapNotNull { it.contents as? TranslatableContents }
            .filter { it.key == "mahjongcraft.message.ranking_line" }
        val ordered = listOf(first, second, third, fourth)
        assertEquals(ordered.map { it.rank.toString() }, rankingLines.map { it.args[0].toString() })
        assertEquals(ordered.map { it.playerId.take(4) }, rankingLines.map { it.args[1].toString() })
        assertEquals(ordered.map { it.finalScore.toString() }, rankingLines.map { it.args[2].toString() })
        assertEquals(ordered.map { it.playerId to it.isAi }, resolved)
    }

    /**
     * 建立終局結果。
     *
     * @param players 玩家，順序就是封包裡的順序。
     * @return 終局結果。
     */
    private fun matchResult(vararg players: MatchResultPlayerDto) = MatchResultPayloadDto(gameId = Uuid.random().toString(), players = players.toList())

    /**
     * 建立終局結果中的一位玩家。
     *
     * @param rank 最終名次。
     * @param score 最終分數。
     * @param isAi 是否由 AI 操控。
     * @return 隨機 ID 的玩家。
     */
    private fun matchPlayer(rank: Int, score: Int, isAi: Boolean = false) = MatchResultPlayerDto(playerId = Uuid.random().toString(), isAi = isAi, finalScore = score, rank = rank)

    /** 測試結果識別值。 */
    private companion object {
        /** 測試結算使用的規則模組 ID。 */
        const val RULE_MODULE_ID = "mahjongcraft:riichi"

        /** 測試登記的特殊結果 ID。 */
        const val SPECIAL_OUTCOME_ID = "test:special_outcome"

        /** 測試登記的流局原因 ID。 */
        const val DRAW_REASON_ID = "test:draw_reason"

        /** 沒有登記任何名稱的結果 ID。 */
        const val UNKNOWN_OUTCOME_ID = "test:unknown_outcome"
    }
}
