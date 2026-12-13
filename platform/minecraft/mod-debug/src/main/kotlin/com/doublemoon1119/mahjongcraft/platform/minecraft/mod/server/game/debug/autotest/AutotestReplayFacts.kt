@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.persistence.format.game.RoundCompletionClassificationPersistenceDto
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.DecodedReplayTransaction
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayRoundVisitor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.uuid.Uuid

/**
 * 一場封存牌譜中的事實，供自動測試判定這一場怎麼進行與結束。
 *
 * 交易座標是整理後牌譜中交易從 0 起的全場索引，與 [AutotestReplayNormalizer] 寫出的順序相同。
 *
 * @property playerIds 依初始座位排列的玩家識別碼。
 * @property roundCount 局數。
 * @property transactionCount 全場交易數。
 * @property discards 被接受的打牌，依發生順序。
 * @property roundCompletions 本局完成的事實，依發生順序。
 * @property matchCompletions 整場完成的事實，依發生順序。
 * @property abortCount 整場中途終止的事實數。
 */
internal data class AutotestReplayFacts(
    val playerIds: List<Uuid>,
    val roundCount: Int,
    val transactionCount: Int,
    val discards: List<Discard>,
    val roundCompletions: List<RoundCompletion>,
    val matchCompletions: List<MatchCompletion>,
    val abortCount: Int,
) {
    /**
     * 一次被接受的打牌。
     *
     * @property transaction 所在交易的全場索引。
     * @property seat 打牌玩家的初始座位；牌譜沒有記錄行動者時為 null。
     */
    data class Discard(val transaction: Int, val seat: Int?)

    /**
     * 一局完成。
     *
     * @property transaction 所在交易的全場索引。
     * @property round 所在的局，從 0 起算。
     * @property classification 結果分類，例如 `EXHAUSTIVE_DRAW`；結算摘要沒有字串分類時為 null。
     * @property settledScores 這一局結算後的分數，鍵為初始座位。
     */
    data class RoundCompletion(val transaction: Int, val round: Int, val classification: String?, val settledScores: Map<Int, Int>)

    /**
     * 整場完成。
     *
     * @property transaction 所在交易的全場索引。
     * @property finalScores 整場最終分數，鍵為初始座位。
     */
    data class MatchCompletion(val transaction: Int, val finalScores: Map<Int, Int>)

    /** 讀取牌譜事實。 */
    companion object {
        /** 一般荒牌流局的分類。 */
        val EXHAUSTIVE_DRAW: String = RoundCompletionClassificationPersistenceDto.EXHAUSTIVE_DRAW.name

        /** 事實的種類欄位。 */
        private const val TYPE = "type"

        /** 動作接受事實中被接受的動作欄位。 */
        private const val ACTION = "action"

        /** 本局完成事實中的結算摘要欄位。 */
        private const val SUMMARY = "summary"

        /** 結算摘要中的結果分類欄位。 */
        private const val CLASSIFICATION = "classification"

        /** 結算摘要中的結算後分數欄位。 */
        private const val SETTLED_SCORES = "settledScoresByPlayerId"

        /** 整場完成事實中的最終分數欄位。 */
        private const val FINAL_SCORES = "finalScoresByPlayerId"

        /**
         * 讀出一場牌譜的事實。讀取時檢查與整理相同的資源上限。
         *
         * @param document 牌譜文件。
         * @param matchId 這場牌譜應屬的對局；表頭記錄的對局不同時拒絕。
         * @param limits 讀取牌譜時的資源上限。
         * @return 牌譜事實。
         * @throws IllegalArgumentException 牌譜不符合格式、屬於別的對局，或讀取超過資源上限時。
         */
        fun read(document: JsonObject, matchId: Uuid, limits: ReplayReadLimits = ReplayReadLimits()): AutotestReplayFacts {
            val header = CompactReplayCodec.decodeHeader(document, matchId, limits)
            val discards = mutableListOf<Discard>()
            val roundCompletions = mutableListOf<RoundCompletion>()
            val matchCompletions = mutableListOf<MatchCompletion>()
            var aborts = 0
            var transactions = 0
            var round = -1
            CompactReplayCodec.visitRounds(
                document = document,
                visitor = object : ReplayRoundVisitor {
                    override fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement) {
                        round++
                    }

                    override fun transaction(transaction: DecodedReplayTransaction) {
                        val index = transactions++
                        transaction.facts.forEachIndexed { position, fact ->
                            when (fact.string(TYPE)) {
                                HistoryFactTypeKeys.ACTION_ACCEPTED ->
                                    if ((fact[ACTION] as? JsonObject)?.string(TYPE) == HistoryActionTypeKeys.DISCARD) discards += Discard(index, transaction.actorSeats.getOrNull(position))
                                HistoryFactTypeKeys.ROUND_COMPLETED -> {
                                    val summary = fact[SUMMARY] as? JsonObject
                                    roundCompletions += RoundCompletion(index, round, summary?.string(CLASSIFICATION), scores(summary?.get(SETTLED_SCORES)))
                                }
                                HistoryFactTypeKeys.MATCH_COMPLETED -> matchCompletions += MatchCompletion(index, scores(fact[FINAL_SCORES]))
                                HistoryFactTypeKeys.MATCH_ABORTED -> aborts++
                            }
                        }
                    }
                },
                limits = limits,
            )
            return AutotestReplayFacts(
                playerIds = header.players.map { it.id },
                roundCount = round + 1,
                transactionCount = transactions,
                discards = discards,
                roundCompletions = roundCompletions,
                matchCompletions = matchCompletions,
                abortCount = aborts,
            )
        }

        /**
         * 讀出物件中的字串欄位。
         *
         * @param key 欄位名稱。
         * @return 字串值；沒有或不是字串時為 null。
         */
        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        /**
         * 讀出以初始座位為鍵的分數。牌譜以座位編號的字串作為鍵。
         *
         * @param element 分數物件。
         * @return 分數；不是物件時為空。
         * @throws IllegalArgumentException 鍵不是座位編號或值不是整數時。
         */
        private fun scores(element: JsonElement?): Map<Int, Int> = (element as? JsonObject).orEmpty().entries.associate { (key, value) ->
            val seat = requireNotNull(key.toIntOrNull()?.takeIf { it >= 0 && it.toString() == key }) { "The score key $key is not a seat" }
            seat to requireNotNull((value as? JsonPrimitive)?.intOrNull) { "The score of seat $key is not an integer" }
        }
    }
}
