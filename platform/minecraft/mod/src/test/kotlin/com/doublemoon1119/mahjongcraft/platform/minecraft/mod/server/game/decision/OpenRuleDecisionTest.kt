package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 指令輸入的文字對照規則目前的選擇，只有符合的內容才能提交。 */
class OpenRuleDecisionTest {
    /** 選項使用完整 ID 的最後一段，最後一段相同的選項使用完整 ID。 */
    @Test
    fun `options use the last segment unless it is shared`() {
        val options = ruleDecisionOptions(listOf("test:suit/man", "test:suit/pin", "other:pin", "test:sou"))

        assertEquals(listOf("man", "test:suit/pin", "other:pin", "sou"), options.map { it.token })
        assertEquals(listOf("test:suit/man", "test:suit/pin", "other:pin", "test:sou"), options.map { it.optionId })
    }

    /** 確認類只接受確認文字。 */
    @Test
    fun `a confirmation only accepts the confirm word`() {
        val open = open(RuleDecisionInputSpec.Confirmation)

        assertEquals(RuleDecisionInput.Valid(RuleDecisionSubmission.Confirmed), open.parse(listOf(RuleDecisionQuestion.Confirmation.TOKEN)))
        listOf(emptyList(), listOf("man"), listOf("confirm", "confirm")).forEach { tokens ->
            assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.ConfirmationOnly), open.parse(tokens), "$tokens")
        }
    }

    /** 選項類接受一個簡短文字或完整 ID，其他情況說明原因。 */
    @Test
    fun `a choice accepts one listed option`() {
        val open = open(RuleDecisionInputSpec.SingleChoice(listOf("test:man", "test:pin")))

        listOf("pin", "test:pin").forEach { assertEquals(RuleDecisionInput.Valid(RuleDecisionSubmission.Choice("test:pin")), open.parse(listOf(it))) }
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.UnknownOption("sou")), open.parse(listOf("sou")))
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.SingleOptionOnly), open.parse(listOf("man", "pin")))
    }

    /** 選牌類的張數、重複、不能選與不同組的輸入各有原因，符合時提交指定的那幾張。 */
    @Test
    fun `a tile selection reports why it cannot be submitted`() {
        val open = tileSelection()

        assertEquals(RuleDecisionInput.Valid(RuleDecisionSubmission.Tiles(setOf(MAN_1, MAN_1_AGAIN))), open.parse(listOf("1m", "1m_2")))
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.TileNotSelectable("9s")), open.parse(listOf("1m", "9s")))
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.RepeatedTile("1m")), open.parse(listOf("1m", "1m")))
        assertEquals(
            expected = RuleDecisionInput.Invalid(RuleDecisionInputProblem.WrongTileCount(minCount = 2, maxCount = 2, selectedCount = 1)),
            actual = open.parse(listOf("1m")),
        )
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.MixedGroups), open.parse(listOf("1m", "1p")))
    }

    /** 補全只列出還沒選、與已選的牌同一組的牌，選滿後不再列出。 */
    @Test
    fun `the next tiles follow the tiles already typed`() {
        val open = tileSelection()

        assertEquals(listOf("1m", "1m_2", "1p"), open.nextTiles(emptyList()).map { it.token })
        assertEquals(listOf("1m_2"), open.nextTiles(listOf("1m")).map { it.token })
        assertTrue(open.nextTiles(listOf("1m", "1m_2")).isEmpty())
        listOf("9s", "1p").forEach { wrong -> assertTrue(tileSelection(maxCount = 3).nextTiles(listOf("1m", wrong)).isEmpty(), wrong) }
        assertTrue(tileSelection(maxCount = 3).nextTiles(listOf("1m", "1m")).isEmpty())
        assertTrue(open(RuleDecisionInputSpec.Confirmation).nextTiles(emptyList()).isEmpty())
    }

    /** 可以一張都不選時，輸入確認文字代表不選；至少要選一張時不接受。 */
    @Test
    fun `confirm selects no tiles only when that is allowed`() {
        val confirm = listOf(RuleDecisionQuestion.Confirmation.TOKEN)

        assertEquals(RuleDecisionInput.Valid(RuleDecisionSubmission.Tiles(emptySet())), tileSelection(minCount = 0).parse(confirm))
        assertEquals(RuleDecisionInput.Invalid(RuleDecisionInputProblem.TileNotSelectable("confirm")), tileSelection().parse(confirm))
    }

    /**
     * 從兩張一萬與一張一筒中選同花色的牌。
     *
     * @param minCount 最少要選的張數。
     * @param maxCount 最多能選的張數。
     * @return 等待中的選擇。
     */
    private fun tileSelection(minCount: Int = 2, maxCount: Int = 2): OpenRuleDecision = open(
        input = RuleDecisionInputSpec.TileSelection(
            eligibleTileIds = setOf(MAN_1, MAN_1_AGAIN, PIN_1),
            minCount = minCount,
            maxCount = maxCount,
            groupByTileId = mapOf(MAN_1 to "man", MAN_1_AGAIN to "man", PIN_1 to "pin"),
        ),
    )

    /**
     * 建立要求 [input] 的選擇。
     *
     * @param input 規則要求的輸入。
     * @return 等待中的選擇。
     */
    private fun open(input: RuleDecisionInputSpec): OpenRuleDecision = OpenRuleDecision(
        decision = WorldRuntimeTestSupport.allocate(PlayerDecisionIdentity::class.java),
        windowId = MAN_1,
        stepId = "test:pick",
        input = input,
        options = ruleDecisionOptions((input as? RuleDecisionInputSpec.SingleChoice)?.optionIds.orEmpty()),
        tiles = if (input is RuleDecisionInputSpec.TileSelection) {
            listOf(
                HandTileCandidate(MAN_1, "1m", WorldRuntimeTestSupport.allocate(TileFaceView::class.java)),
                HandTileCandidate(MAN_1_AGAIN, "1m_2", WorldRuntimeTestSupport.allocate(TileFaceView::class.java)),
                HandTileCandidate(PIN_1, "1p", WorldRuntimeTestSupport.allocate(TileFaceView::class.java)),
            )
        } else {
            emptyList()
        },
    )

    /** 測試使用的牌。 */
    private companion object {
        /** 一萬。 */
        val MAN_1 = Uuid.fromLongs(0, 1)

        /** 另一張一萬。 */
        val MAN_1_AGAIN = Uuid.fromLongs(0, 2)

        /** 一筒。 */
        val PIN_1 = Uuid.fromLongs(0, 3)
    }
}
