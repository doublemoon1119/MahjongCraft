package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證量測用 sprint 依原版加速狀態判斷開始與停止。 */
class AutotestSprintTest {
    /** 送出的指令，依順序。 */
    private val commands = mutableListOf<String>()

    /** 模擬的原版加速狀態；null 表示這個版本沒有 sprint。 */
    private var vanillaSprinting: Boolean? = false

    /**
     * 建立一個 sprint。送出的指令依 [onCommand] 改變模擬的原版狀態。
     *
     * @param onCommand 收到指令時對原版狀態的影響。
     * @return sprint。
     */
    private fun sprint(onCommand: (String) -> Unit = ::followCommands) = AutotestSprint(
        runCommand = { command ->
            commands += command
            onCommand(command)
            1
        },
        sprinting = { vanillaSprinting },
        budgetTicks = 1_000,
    )

    /**
     * 原版照指令開始或停止加速。
     *
     * @param command 指令。
     */
    private fun followCommands(command: String) {
        vanillaSprinting = command != "tick sprint stop"
    }

    /** 開始後原版在加速；停止時送出停止指令，原版停下後記為已停止；第二次停止不再送指令。 */
    @Test
    fun `a started sprint is stopped once`() {
        val sprint = sprint()

        assertEquals(AutotestSprint.StartResult.STARTED, sprint.start())
        assertEquals(AutotestSprint.StopResult.STOPPED, sprint.stop())
        assertEquals(AutotestSprint.StopResult.NOT_RUNNING, sprint.stop())

        assertEquals(listOf("tick sprint 1000", "tick sprint stop"), commands)
        assertEquals(1L, sprint.timing().values["start:startedCount"])
        assertEquals(1L, sprint.timing().values["stop:stoppedCount"])
    }

    /** 這個版本沒有 sprint，或已經有別人的 sprint 時不開始、不送指令，停止也不送指令。 */
    @Test
    fun `an unsupported or foreign sprint is left alone`() {
        vanillaSprinting = null
        val unsupported = sprint()
        assertEquals(AutotestSprint.StartResult.UNSUPPORTED, unsupported.start())

        vanillaSprinting = true
        val foreign = sprint()
        assertEquals(AutotestSprint.StartResult.ALREADY_SPRINTING, foreign.start())
        assertEquals(AutotestSprint.StopResult.NOT_RUNNING, foreign.stop())

        assertEquals(emptyList(), commands)
        assertEquals(true, vanillaSprinting, "the foreign sprint was stopped")
    }

    /** 送出開始指令後原版沒有加速時記為被拒絕，之後停止不送指令。 */
    @Test
    fun `a start that does not sprint counts as rejected`() {
        val sprint = sprint(onCommand = {})

        assertEquals(AutotestSprint.StartResult.REJECTED, sprint.start())
        assertEquals(AutotestSprint.StopResult.NOT_RUNNING, sprint.stop())
        assertEquals(listOf("tick sprint 1000"), commands)
    }

    /** 停止前原版已經不在加速（刻數用完）時不送停止指令，記為提早結束。 */
    @Test
    fun `a sprint that ran out before stopping counts as finished early`() {
        val sprint = sprint()
        sprint.start()
        vanillaSprinting = false

        assertEquals(AutotestSprint.StopResult.FINISHED_EARLY, sprint.stop())
        assertEquals(listOf("tick sprint 1000"), commands)
    }

    /** 送出停止指令後原版仍在加速時記為停止失敗。 */
    @Test
    fun `a sprint that keeps running after the stop counts as a failed stop`() {
        val sprint = sprint(onCommand = { vanillaSprinting = true })
        sprint.start()

        assertEquals(AutotestSprint.StopResult.STOP_FAILED, sprint.stop())
        assertEquals(1L, sprint.timing().values["stop:stop_failedCount"])
    }
}
