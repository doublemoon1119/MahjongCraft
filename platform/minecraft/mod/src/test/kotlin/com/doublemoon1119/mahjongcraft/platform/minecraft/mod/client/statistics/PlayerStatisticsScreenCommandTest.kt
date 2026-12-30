package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.StatisticsShareMessage
import com.mojang.brigadier.CommandDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證聊天室分享的指令能被客戶端指令讀回同樣的玩家與條件。 */
class PlayerStatisticsScreenCommandTest {
    private val opened = mutableListOf<Pair<Uuid, PlayerStatisticsConditions>>()
    private val dispatcher = CommandDispatcher<Unit>().apply { register(PlayerStatisticsScreenCommand.build(open = {}, openShared = { player, conditions -> opened += player to conditions })) }

    /** 每一種篩選與範圍都能讀回。 */
    @Test
    fun `a shared command opens the same conditions`() {
        val player = Uuid.random()
        val shared = StatisticsHumanFilterDto.entries.flatMap { humans ->
            listOf(false, true).map { recentOnly -> PlayerStatisticsConditions(ruleModuleId = "mahjongcraft:riichi", humans = humans, recentOnly = recentOnly) }
        }

        shared.forEach { conditions ->
            val command = StatisticsShareMessage.command(player, conditions.ruleModuleId.orEmpty(), conditions.toDto())
            assertEquals(1, dispatcher.execute(command.removePrefix("/"), Unit))
        }

        assertEquals(shared.map { player to it }, opened)
    }

    /** 玩家或篩選無效時不開啟畫面。 */
    @Test
    fun `invalid arguments open nothing`() {
        listOf("nobody all all test:rule", "${Uuid.random()} friends all test:rule").forEach { arguments ->
            assertEquals(0, dispatcher.execute("mahjongcraft_client statistics view $arguments", Unit))
        }

        assertEquals(emptyList(), opened)
    }
}
