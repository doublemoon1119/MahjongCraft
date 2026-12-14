package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [AutotestServerScenario]：附帶的定義可讀而且前後一致；不一致的定義在讀取時就被拒絕，不會到遊戲內才出錯。 */
class AutotestServerScenarioTest {
    /** 附帶的定義。 */
    private val bundled = AutotestServerScenario.load(reservedBots = RESERVED)

    /** 附帶的定義通過驗證，兩段都以關服步驟結束，每條規則一張桌。 */
    @Test
    fun `the bundled definition is consistent`() {
        assertEquals(AutotestServerScenario.shutdownStep(AutotestServerScenario.PHASE_START), bundled.steps.start.last())
        assertEquals(AutotestServerScenario.shutdownStep(AutotestServerScenario.PHASE_RESUME), bundled.steps.resume.last())
        assertEquals(bundled.tables.size, bundled.tables.map { it.rule }.toSet().size)
        assertTrue(bundled.roles.all().values.all { name -> bundled.tables.any { it.name == name } })
    }

    /**
     * 不一致的定義在驗證時被拒絕：規則重複、用途指向不存在或不打牌的牌桌、離線中止與無人操作結束同一張桌、步驟沒有以關服結束或只有關服、
     * 兩段共用步驟、種子不夠、位置重複、沒有打牌用的牌桌、無人操作的客人數不對，以及機器人名稱與測試程式自己用的名稱相同。
     */
    @Test
    fun `inconsistent definitions are rejected`() {
        val invalid = listOf(
            bundled.copy(tables = bundled.tables.map { it.copy(rule = bundled.tables.first().rule) }),
            bundled.copy(roles = bundled.roles.copy(inactiveEnd = "missing")),
            bundled.copy(roles = bundled.roles.copy(commands = bundled.waitingSeat.name)),
            bundled.copy(roles = bundled.roles.copy(offlineTimeout = bundled.roles.inactiveEnd)),
            bundled.copy(steps = bundled.steps.copy(start = bundled.steps.start.dropLast(1))),
            bundled.copy(steps = bundled.steps.copy(start = bundled.steps.start.takeLast(1))),
            bundled.copy(steps = bundled.steps.copy(resume = listOf(bundled.steps.start.first()) + bundled.steps.resume)),
            bundled.copy(tables = bundled.tables.mapIndexed { index, table -> if (index == 0) table.copy(seeds = listOf(1)) else table }),
            bundled.copy(waitingSeat = bundled.waitingSeat.copy(position = bundled.tables.first().position)),
            bundled.copy(tables = emptyList()),
            bundled.copy(idleGuests = bundled.idleGuests.drop(1)),
            bundled.copy(idleGuests = listOf(bundled.tables.first().bot) + bundled.idleGuests.drop(1)),
            bundled.copy(idleGuests = listOf(RESERVED.first()) + bundled.idleGuests.drop(1)),
        )
        invalid.forEach { definition -> assertFailsWith<IllegalArgumentException>("$definition was accepted") { definition.validated(RESERVED) } }
    }

    /** 拼錯或多出的欄位讓讀取失敗，不會被默默忽略。 */
    @Test
    fun `unknown fields are rejected`() {
        val text = checkNotNull(javaClass.classLoader.getResourceAsStream(AutotestServerScenario.RESOURCE)).use { it.readBytes().decodeToString() }
        AutotestServerScenario.parse(text, RESERVED)
        assertFailsWith<IllegalArgumentException> { AutotestServerScenario.parse(text.replaceFirst("\"roles\"", "\"role\""), RESERVED) }
    }

    private companion object {
        /** 測試程式另外使用的機器人名稱。 */
        val RESERVED = AutotestServerRunner.RESERVED_BOTS
    }
}
