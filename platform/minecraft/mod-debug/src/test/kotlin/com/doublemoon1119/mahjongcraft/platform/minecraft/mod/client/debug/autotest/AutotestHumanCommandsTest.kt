package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AdoptedHumanCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.HumanCommandSource
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [AutotestHumanCommands] 的檢查。 */
class AutotestHumanCommandsTest {
    private val matchId = Uuid.random()
    private val playerId = Uuid.random()

    private fun adopted(source: HumanCommandSource, command: GameCommand = GameCommand.Discard(Uuid.random())) = AdoptedHumanCommand(
        venueId = Uuid.random(),
        matchId = matchId,
        playerId = playerId,
        command = command,
        source = source,
    )

    /** 每張打牌都來自自動操作、摸牌由伺服器代為送出時通過。 */
    @Test
    fun `automatic discards matching the replay pass`() {
        val commands = listOf(adopted(HumanCommandSource.SERVER_ACTION, GameCommand.Draw)) + List(3) { adopted(HumanCommandSource.AUTOMATIC_CONTROL) }

        assertNull(AutotestHumanCommands.failure(commands, localDiscards = 3))
    }

    /** 玩家自己的操作、代打、次數不符或沒有打牌都失敗。 */
    @Test
    fun `player commands, forced play and mismatched counts fail`() {
        val automatic = List(2) { adopted(HumanCommandSource.AUTOMATIC_CONTROL) }

        assertNotNull(AutotestHumanCommands.failure(automatic + adopted(HumanCommandSource.PLAYER), localDiscards = 3))
        assertNotNull(AutotestHumanCommands.failure(automatic + adopted(HumanCommandSource.FORCED), localDiscards = 3))
        assertNotNull(AutotestHumanCommands.failure(automatic, localDiscards = 3))
        assertNotNull(AutotestHumanCommands.failure(emptyList(), localDiscards = 0))
    }
}
