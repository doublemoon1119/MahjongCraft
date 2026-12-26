package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSampleText
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.logic.coversEveryCase
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 每套內建規則的對局存檔與已提交的標準範例一致。
 *
 * - 範例取自固定種子的模擬對局：挑出整場中涵蓋最多欄位與組件種類的一次寫入，平手時取較早的，例如有副露與立直宣告的時候。
 * - 寫出的內容只有隨機 ID 每次不同，因此依出現順序換成固定值後比對。
 * - 範例讀回後再寫出，內容必須與範例相同，讀取不能遺漏任何內容。
 * - 不跑完每種情況的平台不打模擬對局，只檢查範例的讀回與寫出，見 [coversEveryCase]。
 */
class AuthoritativeStateFormatSampleTest {
    /** 權威狀態的存取程式，登記全部內建規則。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 每套內建規則寫出的對局存檔與範例一致，範例也能完整讀回。 */
    @Test
    fun `each built-in rule's saved game matches its sample`() = runTest {
        SAMPLES.forEach { sample ->
            val path = "samples/authoritative-state-${sample.name}.json"
            if (coversEveryCase) FormatContractFiles.assertText(path, FormatSampleText.indentJson(FormatSampleText.fixUuids(encode(listOf(sampleGame(sample))))))

            val committed = FormatContractFiles.read(path).decodeToString()
            val decoded = codec.decode(committed)
            val rewritten = codec.encode(rooms = decoded.rooms.values, games = decoded.games.values, historyRecordingState = decoded.historyRecordingState)
            assertEquals(FormatSampleText.jsonContent(committed), FormatSampleText.jsonContent(rewritten), "Sample $path changed after a read and write")
        }
    }

    /**
     * 以固定種子打一場模擬對局，挑出涵蓋最多欄位與組件種類的一次寫入。
     *
     * @param sample 範例設定。
     * @return 那次寫入後的對局。
     */
    private suspend fun sampleGame(sample: Sample): Game {
        var best: Game? = null
        var bestCoverage = -1
        MatchSimulator(config = sample.config, onGameWritten = { game ->
            val coverage = coverage(encode(listOf(game)))
            if (coverage > bestCoverage) {
                best = game
                bestCoverage = coverage
            }
        }).play(List(sample.players) { BuiltInAiStrategyKeys.BEGINNER }, seed = SEED)
        return checkNotNull(best) { "The ${sample.name} sample match wrote no game" }
    }

    /**
     * 寫出的存檔涵蓋多少種內容：不同欄位名稱的數量，加上不同組件與擴充型別的數量。
     *
     * @param json 寫出的 JSON。
     * @return 涵蓋的種類數。
     */
    private fun coverage(json: String): Int = FIELD_NAME.findAll(json).map { it.groupValues[1] }.toSet().size + TYPE_KEY.findAll(json).map { it.groupValues[1] }.toSet().size

    /**
     * 寫出只含指定對局的存檔。
     *
     * @param games 要保存的對局。
     * @return 寫出的 JSON。
     */
    private fun encode(games: List<Game>): String = codec.encode(rooms = emptyList(), games = games)

    /**
     * 一個範例的設定。
     *
     * @property name 範例檔名中的規則名稱。
     * @property config 規則設定。
     * @property players 玩家人數。
     */
    private class Sample(val name: String, val config: MahjongRuleConfig, val players: Int)

    private companion object {
        /** 範例對局的種子。 */
        const val SEED: Int = 11

        /** 每套內建規則的範例。 */
        val SAMPLES: List<Sample> = listOf(
            Sample(name = "riichi", config = RiichiRuleConfig(), players = 4),
            Sample(name = "riichi-three-player", config = ThreePlayerRiichiRuleConfig(), players = 3),
            Sample(name = "taiwan", config = TaiwanRuleConfig(), players = 4),
            Sample(name = "sichuan", config = SichuanRuleConfig(), players = 4),
            Sample(name = "guobiao", config = GuobiaoRuleConfig(), players = 4),
            Sample(name = "hongkong", config = HongKongRuleConfig(), players = 4),
        )

        /** JSON 的欄位名稱。 */
        val FIELD_NAME: Regex = Regex("\"([A-Za-z_]+)\":")

        /** 組件與擴充內容的型別。 */
        val TYPE_KEY: Regex = Regex("\"typeKey\":\"([^\"]+)\"")
    }
}
