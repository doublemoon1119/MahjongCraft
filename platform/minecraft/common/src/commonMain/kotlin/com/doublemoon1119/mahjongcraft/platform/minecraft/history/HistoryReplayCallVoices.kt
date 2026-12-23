package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistry

/**
 * 由牌譜交易得出回放某一步時的宣告語音，播放的步驟與對局中相同：
 *
 * - 自己的宣告（自摸、槓、規則擴充的動作等）在宣告的那一步播放。槓在等待搶槓時也在宣告當下播放，裁定成立時不再播。
 * - 回應別人的宣告（例如對捨牌吃、碰、榮和，或搶槓）等到裁定成立的那一步才播放。被蓋掉的宣告不播放。
 * - 多家同時榮和只播放一次。對局中每位和牌者在各自的座位出聲，回放的聲音沒有位置，重複播放只會變大聲。
 * - 規則流程整輪換牌時，每位移出牌的玩家各播放一次，見 [BuiltInGameActionSoundIds.TILE_REPLACEMENT]。
 *
 * @property sounds 規則動作的語音。
 */
class HistoryReplayCallVoices(private val sounds: GameActionSoundPresentationRegistry) {
    /**
     * 往後播到某一步時的宣告語音。
     *
     * @param ruleModuleId 對局的規則模組 ID。
     * @param transactions 這一局從頭開始、依發生順序排列的交易。
     * @param step 播完後的步數。k 是第 k - 1 筆交易完成後。
     * @return 依宣告順序排列的語音。這一步沒有宣告或規則沒有登記語音時為空。
     */
    fun voicesOf(ruleModuleId: String, transactions: List<HistoryReplayTransactionDto>, step: Int): List<HistoryReplayCallVoice> {
        val progress = Progress(ruleModuleId)
        return transactions.takeWhile { it.index < step }.flatMap { transaction ->
            val voices = transaction.facts.flatMap(progress::next)
            if (transaction.index == step - 1) voices else emptyList()
        }
    }

    /**
     * 依序讀過事實，分辨自己的宣告與對別人的回應。
     *
     * @property ruleModuleId 對局的規則模組 ID。
     */
    private inner class Progress(private val ruleModuleId: String) {
        /** 最近行動、其他玩家可能正在回應的玩家座位。沒有時為 null。 */
        private var actingSeat: Int? = null

        /** 等待裁定的回應。 */
        private val responses = mutableListOf<HistoryReplayFactDto.KnownAction>()

        /**
         * 讀下一個事實。
         *
         * @param fact 事實。
         * @return 這個事實要播放的語音。
         */
        fun next(fact: HistoryReplayFactDto): List<HistoryReplayCallVoice> = when (fact) {
            is HistoryReplayFactDto.KnownAction -> action(fact)
            is HistoryReplayFactDto.Reaction -> resolution(fact)
            is HistoryReplayFactDto.TileReplacementRound -> fact.removals.mapNotNull { voice(BuiltInGameActionSoundIds.TILE_REPLACEMENT, it.tiles) }
            else -> emptyList()
        }

        /**
         * 讀一個玩家動作。
         *
         * @param fact 動作。
         * @return 自己的宣告的語音。跳過與等待裁定的回應為空。
         */
        private fun action(fact: HistoryReplayFactDto.KnownAction): List<HistoryReplayCallVoice> {
            if (fact.actionType == HistoryActionTypeKeys.PASS) return emptyList()
            if (actingSeat != null && fact.actorSeat != actingSeat && fact.actionType !in TURN_ACTION_TYPES) {
                responses += fact
                return emptyList()
            }
            actingSeat = fact.actorSeat
            responses.clear()
            return listOfNotNull(voice(fact))
        }

        /**
         * 讀一次裁定結果。裁定結果沒有指出單一玩家時（例如多家同時榮和），宣告同一種動作的玩家都算成立。
         *
         * @param fact 裁定結果。
         * @return 成立的回應的語音。沒有人回應，或成立的是原本的宣告時為空。
         */
        private fun resolution(fact: HistoryReplayFactDto.Reaction): List<HistoryReplayCallVoice> {
            val resolved = responses.filter { it.actionType == fact.actionType && (fact.resolvedActorSeat == null || fact.resolvedActorSeat == it.actorSeat) }
            responses.clear()
            actingSeat = null
            return resolved.mapNotNull(::voice).distinctBy { it.presentation }
        }

        /**
         * 一個動作的語音。
         *
         * @param fact 動作。
         * @return 語音。沒有對應的語音時為 null。
         */
        private fun voice(fact: HistoryReplayFactDto.KnownAction): HistoryReplayCallVoice? = (fact.extensionTypeId ?: SOUND_IDS[fact.actionType])?.let { voice(it, fact.directTiles) }

        /**
         * 一個動作 ID 的語音。
         *
         * @param actionId 動作 ID。
         * @param tiles 宣告直接涉及的牌。
         * @return 語音。規則沒有登記時為 null。
         */
        private fun voice(actionId: String, tiles: List<Int>): HistoryReplayCallVoice? = sounds.find(ruleModuleId, actionId)?.let { HistoryReplayCallVoice(it, tiles) }
    }

    /** 動作種類的對照。 */
    private companion object {
        /** 輪到自己時的動作，不會是對別人的回應。 */
        val TURN_ACTION_TYPES: Set<String> = setOf(HistoryActionTypeKeys.DRAW, HistoryActionTypeKeys.DISCARD, HistoryActionTypeKeys.TSUMO, HistoryActionTypeKeys.EXHAUSTIVE_DRAW)

        /** 核心動作的保存種類對應的語音動作 ID。 */
        val SOUND_IDS: Map<String, String> = mapOf(
            HistoryActionTypeKeys.CHI to BuiltInGameActionSoundIds.CHI,
            HistoryActionTypeKeys.PON to BuiltInGameActionSoundIds.PON,
            HistoryActionTypeKeys.KAN to BuiltInGameActionSoundIds.KAN,
            HistoryActionTypeKeys.RON to BuiltInGameActionSoundIds.RON,
            HistoryActionTypeKeys.TSUMO to BuiltInGameActionSoundIds.TSUMO,
        )
    }
}
