package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario.HeadlessHistoryScenarios
import kotlin.uuid.Uuid

/** 宣傳截圖回放的牌譜。 */
object ShowcaseHistoryFixture {
    /**
     * 玩家開得出來的一般日麻四人東風戰，不在 [HistoryFixtures.ALL] 中。
     *
     * - 第一局打到第九巡時，莊家的手牌、副露與四家的牌河和滑鼠模式的宣傳圖相同：從北家碰了發，剛摸到西。
     * - 這時莊家聽二、五索，南家聽四、七筒，西家立直聽二、五、八萬，莊家手上的二萬與七筒會放銃。
     * - 之後四家都只打出剛摸到的牌。
     */
    private val FIXTURE: HistoryFixture = HistoryFixture(
        id = "mahjongcraft:riichi/showcase",
        scenario = HeadlessHistoryScenarios.RIICHI_EAST,
        rounds = listOf(
            element = HistoryFixtureRound(
                dice = listOf(4, 4),
                hands = mapOf(
                    Wind.EAST to "2489m 169p 13s 2466z",
                    Wind.SOUTH to "1688m 267p 2569s 14z",
                    Wind.WEST to "135m 2344p 7789s 23z",
                    Wind.NORTH to "2359m 168p 17s 1456z",
                ),
                draws = "3m7m4m5m 0p5s8s8p 7p6p3p1s 9p3s6m8s 8p6s5z 5z4s5s6s 7s7z2s8p 4s5p7m7z 3z",
                reserved = mapOf(4 to "5p"),
                steps = listOf(
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("4z"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("1m"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("2z"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("4z"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("1s"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("4z"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("1m"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("9m"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("9m"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("9s"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("3z"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("1p"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("2z"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("1z"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("9s"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("6z"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Pon(tile("6z"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("1p"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("2p"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("4p"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("1z"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("8m"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("8m"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("7s"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("3m"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("5z"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("7z"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Discard(tile("2s"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("6p"))),
                    HistoryFixtureStep(Wind.EAST, HistoryFixtureAction.Discard(tile("7s"))),
                    HistoryFixtureStep(Wind.SOUTH, HistoryFixtureAction.Discard(tile("6s"))),
                    HistoryFixtureStep(Wind.WEST, HistoryFixtureAction.Riichi(tile("3p"))),
                    HistoryFixtureStep(Wind.NORTH, HistoryFixtureAction.Discard(tile("7z"))),
                ),
            ),
        ),
    )

    /**
     * 指定真人玩家的宣傳牌譜，座位與滑鼠模式的宣傳圖相同，另外兩家是 AI。
     *
     * @param dealer 莊家。
     * @param guest 莊家左手邊的北家。
     * @return 測試牌譜。
     */
    fun of(dealer: Uuid, guest: Uuid): HistoryFixture = FIXTURE.copy(players = mapOf(Wind.EAST to dealer, Wind.NORTH to guest))

    /** 第一局中拍宣傳圖的那一步：莊家剛摸到西。 */
    const val SHOT_STEP: Int = 77

    /**
     * 單張牌的寫法。
     *
     * @param notation 一張牌的寫法。
     * @return 這張牌。
     */
    private fun tile(notation: String): HistoryFixtureTile = HistoryFixtureTile.parse(notation).single()
}
