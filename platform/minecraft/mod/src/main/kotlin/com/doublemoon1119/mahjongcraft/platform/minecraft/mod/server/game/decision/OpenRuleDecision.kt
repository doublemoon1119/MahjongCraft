package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionQuestion
import kotlin.uuid.Uuid

/**
 * 從同一次讀到的對局解析出、規則目前等玩家回答的選擇。
 *
 * @property decision 選擇所屬的決策。
 * @property windowId 提交時要指定的規則選擇視窗。
 * @property stepId 選擇步驟的完整 ID。
 * @property input 規則要求的輸入。
 * @property options 可以選的選項。不是選項類的輸入時為空。
 * @property tiles 可以選的手牌，依手牌的順序排列。不是選牌類的輸入時為空。
 */
internal data class OpenRuleDecision(
    val decision: PlayerDecisionIdentity,
    val windowId: Uuid,
    val stepId: String,
    val input: RuleDecisionInputSpec,
    val options: List<RuleDecisionOption>,
    val tiles: List<HandTileCandidate>,
) {
    /** 是否可以輸入確認文字：只需要確認，或可以一張牌都不選。 */
    val acceptsConfirm: Boolean
        get() = input is RuleDecisionInputSpec.Confirmation || (input is RuleDecisionInputSpec.TileSelection && input.minCount == 0)

    /**
     * 轉成手牌查詢顯示的選擇。
     *
     * @return 選擇的步驟、選項或可選的牌。
     */
    fun toQuestion(): RuleDecisionQuestion = when (input) {
        RuleDecisionInputSpec.Confirmation -> RuleDecisionQuestion.Confirmation(stepId)
        is RuleDecisionInputSpec.SingleChoice -> RuleDecisionQuestion.Choice(stepId = stepId, options = options)
        is RuleDecisionInputSpec.TileSelection -> RuleDecisionQuestion.TileSelection(
            stepId = stepId,
            tiles = tiles.map { it.tile },
            minCount = input.minCount,
            maxCount = input.maxCount,
        )
    }

    /**
     * 將指令輸入的文字轉成提交內容。輸入不符合這次的選擇時只說明原因。
     *
     * - 選項可以輸入補全列出的簡短文字，也可以輸入完整 ID。
     * - 可以一張牌都不選時，輸入確認文字代表不選。
     * - 選牌時先檢查每一張牌，再檢查張數與組別。
     *
     * @param tokens 指令輸入的文字，以空白分開。
     * @return 可以提交的內容，或不符合的原因。
     */
    fun parse(tokens: List<String>): RuleDecisionInput = when (input) {
        RuleDecisionInputSpec.Confirmation -> if (tokens == listOf(RuleDecisionQuestion.Confirmation.TOKEN)) {
            RuleDecisionInput.Valid(RuleDecisionSubmission.Confirmed)
        } else {
            RuleDecisionInput.Invalid(RuleDecisionInputProblem.ConfirmationOnly)
        }
        is RuleDecisionInputSpec.SingleChoice -> parseChoice(tokens)
        is RuleDecisionInputSpec.TileSelection -> parseTiles(input, tokens)
    }

    /**
     * 解析選項。
     *
     * @param tokens 指令輸入的文字。
     * @return 可以提交的選項，或不符合的原因。
     */
    private fun parseChoice(tokens: List<String>): RuleDecisionInput {
        val token = tokens.singleOrNull() ?: return RuleDecisionInput.Invalid(RuleDecisionInputProblem.SingleOptionOnly)
        val option = options.firstOrNull { it.token == token || it.optionId == token }
            ?: return RuleDecisionInput.Invalid(RuleDecisionInputProblem.UnknownOption(token))
        return RuleDecisionInput.Valid(RuleDecisionSubmission.Choice(option.optionId))
    }

    /**
     * 解析選牌。
     *
     * @param spec 選牌的要求。
     * @param tokens 指令輸入的文字。
     * @return 可以提交的牌，或不符合的原因。
     */
    private fun parseTiles(spec: RuleDecisionInputSpec.TileSelection, tokens: List<String>): RuleDecisionInput {
        if (acceptsConfirm && tokens == listOf(RuleDecisionQuestion.Confirmation.TOKEN)) return RuleDecisionInput.Valid(RuleDecisionSubmission.Tiles(emptySet()))
        val selected = mutableSetOf<Uuid>()
        tokens.forEach { token ->
            val tile = tiles.firstOrNull { it.token == token }
                ?: return RuleDecisionInput.Invalid(RuleDecisionInputProblem.TileNotSelectable(token))
            if (!selected.add(tile.tileId)) return RuleDecisionInput.Invalid(RuleDecisionInputProblem.RepeatedTile(token))
        }
        if (selected.size !in spec.minCount..spec.maxCount) {
            return RuleDecisionInput.Invalid(
                problem = RuleDecisionInputProblem.WrongTileCount(minCount = spec.minCount, maxCount = spec.maxCount, selectedCount = selected.size),
            )
        }
        if (selected.mapTo(mutableSetOf()) { spec.groupByTileId[it] }.size > 1) {
            return RuleDecisionInput.Invalid(RuleDecisionInputProblem.MixedGroups)
        }
        return RuleDecisionInput.Valid(RuleDecisionSubmission.Tiles(selected))
    }

    /**
     * 列出選牌時接在 [selectedTokens] 之後還能選的牌。已經選滿時為空，選了一張之後只列出同一組的牌。
     * 已經輸入的牌不能選、重複或不同組時也為空，因為接下去一定會被拒絕。
     *
     * @param selectedTokens 已經輸入完的文字。
     * @return 還能選的牌。不是選牌類的輸入時為空。
     */
    fun nextTiles(selectedTokens: List<String>): List<HandTileCandidate> {
        val spec = input as? RuleDecisionInputSpec.TileSelection ?: return emptyList()
        if (selectedTokens.size >= spec.maxCount) return emptyList()
        val selected = tiles.filter { it.token in selectedTokens }
        val groups = selected.mapTo(mutableSetOf()) { spec.groupByTileId[it.tileId] }
        if (selected.size != selectedTokens.size || groups.size > 1) return emptyList()
        return tiles.filter { it.token !in selectedTokens && (groups.isEmpty() || spec.groupByTileId[it.tileId] in groups) }
    }
}

/**
 * 替規則選擇的選項取簡短的文字：完整 ID 最後一段。最後一段與其他選項相同時使用完整 ID。
 *
 * @param optionIds 選項的完整 ID，依規則列出的順序排列。
 * @return 依相同順序排列的選項。
 */
internal fun ruleDecisionOptions(optionIds: List<String>): List<RuleDecisionOption> {
    fun shortToken(optionId: String): String = optionId.substringAfterLast(':').substringAfterLast('/')
    val counts = optionIds.groupingBy(::shortToken).eachCount()
    return optionIds.map { optionId ->
        val short = shortToken(optionId)
        RuleDecisionOption(token = if (counts[short] == 1) short else optionId, optionId = optionId)
    }
}
