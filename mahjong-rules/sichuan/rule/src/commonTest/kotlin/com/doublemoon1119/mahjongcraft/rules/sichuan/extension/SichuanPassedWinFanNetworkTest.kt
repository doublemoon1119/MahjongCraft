package com.doublemoon1119.mahjongcraft.rules.sichuan.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 放過和牌的番數經過正式網路格式後，只有放過的玩家自己收得到。 */
class SichuanPassedWinFanNetworkTest {
    /** 放過的番數是 0 或 2 時，擁有者都收得到原值；其他玩家與旁觀者都收不到。 */
    @Test
    fun `only the owner receives the passed win fan`() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(SichuanMahjongExtension),
            // 換三張與定缺是規則選擇，開局需要選擇的時間設定。
            config = GameConfig(SichuanRuleConfig(), GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Human, ExtensionTestSeat.Human, ExtensionTestSeat.Human),
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        val (owner, other) = table.playerIds()
        val spectator = Uuid.random()

        listOf(0, 2).forEach { fan ->
            table.prepareTable { state ->
                state.copy(
                    players = state.players.map { player ->
                        if (player.id == owner) player.copy(components = player.components.with(SichuanPlayerComponents.PASSED_WIN_FAN, fan)) else player
                    },
                )
            }

            assertEquals(fan, passedWinFan(table, observerId = owner, playerId = owner))
            assertNull(passedWinFan(table, observerId = other, playerId = owner))
            assertNull(passedWinFan(table, observerId = spectator, playerId = owner))
        }
    }

    /**
     * 觀察者經過網路收到的某位玩家放過和牌的番數。
     *
     * @param table 測試桌。
     * @param observerId 觀察者。
     * @param playerId 放過和牌的玩家。
     * @return 收到的番數；沒有收到時為 null。
     */
    private suspend fun passedWinFan(table: ExtensionTestTable, observerId: Uuid, playerId: Uuid): Int? = assertNotNull(table.networkViewFor(observerId)).players.single { it.id == playerId }.componentViews[SichuanPlayerComponentViews.PASSED_WIN_FAN]
}
