package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionTimingDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanMinecraftMahjongExtension
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證牌譜回放每一步的宣告語音，時機與對局中相同。 */
class HistoryReplayCallVoicesTest {
    /** 內建規則登記好的宣告語音。 */
    private val callVoices = HistoryReplayCallVoices(
        sounds = GameActionSoundPresentationRegistryImpl().apply {
            RiichiMinecraftMahjongExtension.registerGameActionSounds(this)
            TaiwanMinecraftMahjongExtension.registerGameActionSounds(this)
        },
    )

    /** 立直在打牌那一步播放，自摸在宣告的那一步播放，摸牌與打牌沒有語音。 */
    @Test
    fun `own declarations are voiced when declared`() {
        val voices = riichi(
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0)),
            listOf(extension(RiichiGameAction.Riichi.id, seat = 0), action(HistoryActionTypeKeys.DISCARD, seat = 0)),
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 1)),
            listOf(action(HistoryActionTypeKeys.TSUMO, seat = 1)),
        )

        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.RIICHI), emptyList(), listOf(RiichiGameActionVoiceSoundIds.TSUMO)), voices)
    }

    /** 碰要等其他人都回應、裁定成立的那一步才播放。 */
    @Test
    fun `a response is voiced when it is resolved`() {
        val voices = riichi(
            listOf(action(HistoryActionTypeKeys.DISCARD, seat = 0)),
            listOf(action(HistoryActionTypeKeys.PON, seat = 2)),
            listOf(action(HistoryActionTypeKeys.PASS, seat = 1), resolution(HistoryActionTypeKeys.PON, seat = 2)),
        )

        assertEquals(listOf(emptyList(), emptyList(), listOf(RiichiGameActionVoiceSoundIds.PON)), voices)
    }

    /** 被榮和蓋掉的碰不播放。裁定結果還沒讀到時，碰本身也不播放。 */
    @Test
    fun `an overridden response is not voiced`() {
        val voices = riichi(
            listOf(action(HistoryActionTypeKeys.DISCARD, seat = 0)),
            listOf(action(HistoryActionTypeKeys.PON, seat = 2)),
            listOf(action(HistoryActionTypeKeys.RON, seat = 1), resolution(HistoryActionTypeKeys.RON, seat = 1)),
        )

        assertEquals(listOf(emptyList(), emptyList(), listOf(RiichiGameActionVoiceSoundIds.RON)), voices)
    }

    /** 多家同時榮和只播放一次。 */
    @Test
    fun `a multiple win is voiced once`() {
        val voices = riichi(
            listOf(action(HistoryActionTypeKeys.DISCARD, seat = 0)),
            listOf(action(HistoryActionTypeKeys.RON, seat = 1)),
            listOf(action(HistoryActionTypeKeys.RON, seat = 2), resolution(HistoryActionTypeKeys.RON, seat = null)),
        )

        assertEquals(listOf(emptyList(), emptyList(), listOf(RiichiGameActionVoiceSoundIds.RON)), voices)
    }

    /** 等待搶槓的槓在宣告當下播放，沒被搶時裁定成立不再播，被搶時接著播榮和。 */
    @Test
    fun `a robbable kan is voiced when declared`() {
        val declared = listOf(action(HistoryActionTypeKeys.KAN, seat = 0))
        val kept = riichi(
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0)),
            declared,
            listOf(action(HistoryActionTypeKeys.PASS, seat = 1), resolution(HistoryActionTypeKeys.KAN, seat = 0), action(HistoryActionTypeKeys.DRAW, seat = 0)),
        )
        val robbed = riichi(
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0)),
            declared,
            listOf(action(HistoryActionTypeKeys.RON, seat = 1), resolution(HistoryActionTypeKeys.RON, seat = 1)),
        )

        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.KAN), emptyList()), kept)
        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.KAN), listOf(RiichiGameActionVoiceSoundIds.RON)), robbed)
    }

    /** 明槓成立並補牌後同一家接著暗槓，是自己的宣告。 */
    @Test
    fun `a kan after a resolved open kan is an own declaration`() {
        val voices = riichi(
            listOf(action(HistoryActionTypeKeys.DISCARD, seat = 0)),
            listOf(action(HistoryActionTypeKeys.KAN, seat = 1), resolution(HistoryActionTypeKeys.KAN, seat = 1), action(HistoryActionTypeKeys.DRAW, seat = 1)),
            listOf(action(HistoryActionTypeKeys.KAN, seat = 1)),
        )

        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.KAN), listOf(RiichiGameActionVoiceSoundIds.KAN)), voices)
    }

    /** 拔北在宣告當下播放。沒被搶時不再播放，被搶時接著播放榮和。 */
    @Test
    fun `a robbable north is voiced when declared`() {
        val declared = listOf(extension(RiichiGameAction.PullNorth.id, seat = 0))
        val kept = riichi(
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0)),
            declared,
            listOf(action(HistoryActionTypeKeys.PASS, seat = 1)),
            listOf(action(HistoryActionTypeKeys.PASS, seat = 2), resolution(HistoryActionTypeKeys.EXTENSION, seat = 0), action(HistoryActionTypeKeys.DRAW, seat = 0)),
            ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
        )
        val robbed = riichi(
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0)),
            declared,
            listOf(action(HistoryActionTypeKeys.PASS, seat = 1)),
            listOf(action(HistoryActionTypeKeys.RON, seat = 2), resolution(HistoryActionTypeKeys.RON, seat = 2)),
            ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
        )

        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.PULL_NORTH), emptyList(), emptyList()), kept)
        assertEquals(listOf(emptyList(), listOf(RiichiGameActionVoiceSoundIds.PULL_NORTH), emptyList(), listOf(RiichiGameActionVoiceSoundIds.RON)), robbed)
    }

    /** 摸到花、整輪換牌時每位補花的玩家各播放一次，並帶著各自移出的牌。 */
    @Test
    fun `every flower replacement is voiced with its tiles`() {
        val transactions = transactions(
            listOf(round(0 to listOf(3, 4), 2 to listOf(9))),
            listOf(action(HistoryActionTypeKeys.DRAW, seat = 0), extension(TaiwanGameAction.RevealFlower.id, seat = 0, tiles = listOf(20)), round(0 to listOf(21))),
        )
        val opening = callVoices.voicesOf(TaiwanRuleModuleIds.TAIWAN, transactions, step = 1)
        val drawn = callVoices.voicesOf(TaiwanRuleModuleIds.TAIWAN, transactions, step = 2)

        assertEquals(listOf(listOf(3, 4), listOf(9)), opening.map { it.tiles })
        assertEquals(listOf(listOf(20), listOf(21)), drawn.map { it.tiles })
        assertEquals(setOf(TaiwanGameActionVoiceSoundIds.FLOWER), (opening + drawn).mapTo(mutableSetOf()) { it.presentation.soundId })
    }

    /** 初始牌面、沒有登記語音的規則與動作都不播放。 */
    @Test
    fun `nothing is voiced without a declaration or a registered voice`() {
        val transactions = transactions(listOf(action(HistoryActionTypeKeys.TSUMO, seat = 0), extension("example:unregistered", seat = 0)))

        assertEquals(emptyList(), callVoices.voicesOf(RiichiRuleModuleIds.RIICHI, transactions, step = 0))
        assertEquals(emptyList(), callVoices.voicesOf("example:rule", transactions, step = 1))
        assertEquals(1, callVoices.voicesOf(RiichiRuleModuleIds.RIICHI, transactions, step = 1).size)
    }

    /**
     * 日麻每一步的語音。
     *
     * @param facts 每筆交易的事實。
     * @param ruleModuleId 四人或三人麻將的規則模組 ID。
     * @return 每一步的語音聲音 ID，與交易一一對應。
     */
    private fun riichi(vararg facts: List<HistoryReplayFactDto>, ruleModuleId: String = RiichiRuleModuleIds.RIICHI): List<List<String>> {
        val transactions = transactions(*facts)
        return transactions.map { transaction -> callVoices.voicesOf(ruleModuleId, transactions, transaction.index + 1).map { it.presentation.soundId } }
    }

    /**
     * 依序建立牌譜交易。
     *
     * @param facts 每筆交易的事實。
     * @return 編號從 0 開始的交易。
     */
    private fun transactions(vararg facts: List<HistoryReplayFactDto>): List<HistoryReplayTransactionDto> = facts.mapIndexed { index, transactionFacts ->
        HistoryReplayTransactionDto(index = index, occurredAtEpochMillis = 0, isOpening = false, declaredTileCountAfter = 0, facts = transactionFacts)
    }

    /**
     * 建立一個核心動作。
     *
     * @param actionType 保存格式中的動作種類。
     * @param seat 執行動作的玩家座位。
     * @return 動作事實。
     */
    private fun action(actionType: String, seat: Int): HistoryReplayFactDto = HistoryReplayFactDto.KnownAction(
        typeKey = "known_action",
        actorSeat = seat,
        actionType = actionType,
        directTiles = emptyList(),
        revealedTiles = emptyList(),
        extensionTypeId = null,
    )

    /**
     * 建立一個規則擴充動作。
     *
     * @param extensionTypeId 擴充動作 ID。
     * @param seat 執行動作的玩家座位。
     * @param tiles 直接涉及的牌。
     * @return 動作事實。
     */
    private fun extension(extensionTypeId: String, seat: Int, tiles: List<Int> = emptyList()): HistoryReplayFactDto = HistoryReplayFactDto.KnownAction(
        typeKey = "known_action",
        actorSeat = seat,
        actionType = HistoryActionTypeKeys.EXTENSION,
        directTiles = tiles,
        revealedTiles = emptyList(),
        extensionTypeId = extensionTypeId,
    )

    /**
     * 建立一次裁定結果。
     *
     * @param actionType 成立的動作種類。
     * @param seat 成立動作的玩家座位。沒有單一玩家時為 null。
     * @return 裁定結果事實。
     */
    private fun resolution(actionType: String, seat: Int?): HistoryReplayFactDto = HistoryReplayFactDto.Reaction(typeKey = "reaction", actionType = actionType, resolvedActorSeat = seat)

    /**
     * 建立一輪換牌。
     *
     * @param removals 各玩家座位與移出的牌。
     * @return 換牌事實。
     */
    private fun round(vararg removals: Pair<Int, List<Int>>): HistoryReplayFactDto = HistoryReplayFactDto.TileReplacementRound(
        typeKey = "tile_replacement_round_resolved",
        timing = RuleDecisionTimingDto.ROUND_START,
        round = 1,
        removals = removals.map { (seat, tiles) -> HistoryReplayFactDto.TileReplacementRound.Removal(seat, tiles) },
    )
}
