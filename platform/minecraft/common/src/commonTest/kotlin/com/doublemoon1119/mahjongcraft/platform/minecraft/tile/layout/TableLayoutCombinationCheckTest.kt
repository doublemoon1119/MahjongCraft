package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * 桌面牌位配置的各個設定可以任意組合，每個設定單獨合理、組合起來卻可能放不下，例如斜擺的牌牆配上桌角副露。
 *
 * 這裡把牌牆的錯開方向與超出轉角、內縮、斜擺角度、副露區、牌河擺法與牌的縮放逐一組合，登記時就會被拒絕的組合不檢查。
 * 這個測試確認的是登記時的檢查夠不夠嚴：登記得進去的配置，平台支援範圍內最擠的桌子都放得下。每個組合都用
 * [EXTREME_TABLES] 的每種桌子最擠的桌況擺一次，不逐一用內建規則，所以加規則不會讓它變慢。規則帶來超出這些桌子的條件時，
 * 例如更長的牌牆或更多移出的牌，把新條件加進 [EXTREME_TABLES]。各規則在自己配置下的情況由 [RuleTableLayoutCheckTest] 檢查。
 *
 * 最擠的桌況：
 *
 * - 副露最多，全是槓或規則允許的最多槓，移出的牌最多，手牌推倒。
 * - 槓與移出的牌全給一位玩家，或相鄰兩家平分。
 * - 牌牆完整與牌河放滿各一次，莊家輪流坐每個座位。
 *
 * 只檢查重疊、超出桌面與牌河放不下，見 [TableLayoutCheck]。座位之間的間距由 [RuleTableLayoutCheckTest] 以各規則自己的配置檢查。
 * 規則自己的牌牆墩數放不下的組合（見 [MahjongTileTableLayout.requireWallFits]），那條規則開局前就會被擋下，不檢查。
 */
class TableLayoutCombinationCheckTest {
    /**
     * 登記得進去的組合都放得下最擠的桌況。各個組合互不相干，分頭同時檢查，各自記錄後依組合順序合併。
     *
     * 檢查的時間隨組合數增加，不設時間上限。
     */
    @Test
    fun `every registrable layout combination fits the most crowded tables`() = runTest(timeout = Duration.INFINITE) {
        val start = TimeSource.Monotonic.markNow()
        val profiles = combinations().filter(::isRegistrable)
        val results = withContext(Dispatchers.Default) {
            profiles.map { profile -> async { check(profile) } }.awaitAll()
        }
        println("Checked ${profiles.size} layout combinations in ${start.elapsedNow()}, skipped ${results.sumOf { it.skipped }} tables the rule rejects")
        results.forEach { it.report.printDroppedProps() }
        val lines = results.flatMap { it.report.hardFailureLines() }
        if (lines.isNotEmpty()) fail(lines.joinToString(separator = "\n", prefix = "Layout combination check failed:\n"))
    }

    /** 用每種極端桌子最擠的桌況檢查一個組合。 */
    private fun check(profile: TableTileLayoutProfile): ProfileResult {
        val name = describe(profile)
        val report = TableLayoutCheckReport()
        var skipped = 0
        EXTREME_TABLES.forEach { rule ->
            val accepted = mutableMapOf<Int, Boolean>()
            TableLayoutCheck.forEachCase(rule, profile, worstOnly = true) { case, arranged ->
                if (accepted.getOrPut(case.playerCount) { ruleAccepts(rule, case.playerCount, profile) }) {
                    report.record(group = "$name ${case.rule} ${case.playerCount}p", case = case, arranged = arranged, gapKey = "$name ${case.gapKey}")
                } else {
                    skipped++
                }
            }
        }
        return ProfileResult(report, skipped)
    }

    /**
     * 一個組合的檢查結果。
     *
     * @property report 這個組合的問題。
     * @property skipped 規則開不了局而略過的桌況數。
     */
    private class ProfileResult(val report: TableLayoutCheckReport, val skipped: Int)

    /** 規則在這個組合下開得了局：見 [MahjongTileTableLayout.tableFitProblem]。 */
    private fun ruleAccepts(rule: TableLayoutCheck.RuleUnderTest, playerCount: Int, profile: TableTileLayoutProfile): Boolean = MahjongTileTableLayout.tableFitProblem(rule.module, playerCount, profile) == null

    /** 各個設定代表值的所有組合；建立時就被拒絕的組合不列出。 */
    private fun combinations(): List<TableTileLayoutProfile> = buildList {
        TableWallStagger.entries.forEach { stagger ->
            OVERHANGS.forEach { overhang ->
                INSETS.forEach { inset ->
                    YAWS.forEach { yaw ->
                        MELD_STYLES.forEach { melds ->
                            TableDiscardArea.entries.forEach { discards ->
                                SCALES.forEach { scale ->
                                    add(
                                        element = melds.copy(
                                            wallInset = inset,
                                            wallStagger = stagger,
                                            wallCornerOverhang = overhang,
                                            wallYaw = yaw,
                                            discardArea = discards,
                                            tileScale = scale,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 登記時不會被拒絕。 */
    private fun isRegistrable(profile: TableTileLayoutProfile): Boolean = runCatching { TableTileLayoutProfileRegistryImpl().register(TableTileLayoutProfileDefinition("test:combination", profile)) }.isSuccess

    /** 失敗訊息中的組合名稱。 */
    private fun describe(profile: TableTileLayoutProfile): String = with(profile) {
        val melds = when {
            meldArea == TableMeldArea.BETWEEN_WALL_AND_HAND -> "front-melds"
            claimedTileSideways -> "corner-melds"
            else -> "upright-corner-melds"
        }
        "[$wallStagger overhang=$wallCornerOverhang inset=$wallInset yaw=$wallYaw $melds ${discardArea.name.lowercase()} scale=$tileScale]"
    }

    private companion object {
        /**
         * 平台支援範圍內各方向最擠的桌子，借內建規則的設定產生牌牆、牌數與規則桌面物件：
         *
         * - `taiwan`：四人、最長的 18 墩牌牆、16 張手牌、最多 8 張移出的牌，而且不限槓數。
         * - `three-player`：三人與空出的座位，有牌牆，每位玩家移出北。
         * - `riichi-wallless`：四人不砌牌牆，桌子中央排出最多翻開的牌。
         * - `three-player-wallless`：三人不砌牌牆，桌子中央排出最多翻開的牌。
         */
        val EXTREME_TABLES = listOf("taiwan", "three-player", "riichi-wallless", "three-player-wallless").map { label ->
            TableLayoutCheck.RULES.single { it.label == label }
        }

        /** 轉角超出的代表值。 */
        val OVERHANGS = listOf(0.0, 0.18)

        /** 內縮的代表值：不內縮、台麻的內縮與兩倍。 */
        val INSETS = listOf(0.0, 0.105, 0.21)

        /** 斜擺角度的代表值：平行、台麻的角度與 16/256 圈。 */
        val YAWS = listOf(0.0, 8.4375, 22.5)

        /** 副露區的代表值：桌角橫放被鳴的牌、桌角全部直立、牌牆與手牌之間。 */
        val MELD_STYLES = listOf(
            TableTileLayoutProfile(),
            TableTileLayoutProfile(claimedTileSideways = false, addedKan = TableAddedKanPlacement.IN_ROW),
            TableTileLayoutProfile(meldArea = TableMeldArea.BETWEEN_WALL_AND_HAND, claimedTileSideways = false, addedKan = TableAddedKanPlacement.IN_ROW),
        )

        /** 牌的縮放代表值：標準與下限。 */
        val SCALES = listOf(1.0, TableTileLayoutProfile.MIN_TILE_SCALE)
    }
}
