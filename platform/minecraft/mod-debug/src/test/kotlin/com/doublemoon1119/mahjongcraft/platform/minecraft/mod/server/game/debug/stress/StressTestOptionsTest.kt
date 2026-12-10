package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionError
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionParse
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestPace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證壓力測試指令 `[key=value,...]` 選項的設定。 */
class StressTestOptionsTest {
    /** 沒有寫任何選項時使用預設設定。 */
    @Test
    fun `empty options use the defaults`() {
        assertEquals(StressRunOptions.DEFAULT, options("[]"))
    }

    /** 選項順序不限、只寫需要的，其餘沿用預設。 */
    @Test
    fun `options can be given in any order`() {
        val expected = StressRunOptions.DEFAULT.copy(historyMode = StressHistoryMode.OFF, warmupSeconds = 30)

        assertEquals(expected, options("[warmup=30,history=off]"))
        assertEquals(expected, options("[history=off, warmup=30]"))
    }

    /** 每個選項都能設定。 */
    @Test
    fun `every option is applied`() {
        assertEquals(
            expected = StressRunOptions(pace = StressTestPace.FAST, historyMode = StressHistoryMode.ENCODE, stutterLimitMillis = 250, warmupSeconds = 0, seed = -42),
            actual = options("[pace=fast,history=encode,max_mspt=250,warmup=0,seed=-42]"),
        )
    }

    /** 範圍取自選項定義：卡頓門檻至少 1 毫秒，暖機最多 600 秒。 */
    @Test
    fun `values outside the option ranges are rejected`() {
        assertIs<DebugOptionError.InvalidValue>(error("[max_mspt=0]"))
        assertIs<DebugOptionError.InvalidValue>(error("[warmup=601]"))
        assertIs<DebugOptionError.InvalidValue>(error("[history=none]"))
        assertIs<DebugOptionError.InvalidValue>(error("[pace=slow]"))
    }

    /** 暖機秒數換算成 tick。 */
    @Test
    fun `warm-up seconds convert to ticks`() {
        assertEquals(600L, StressRunOptions.DEFAULT.copy(warmupSeconds = 30).warmupTicks)
        assertEquals(0L, StressRunOptions.DEFAULT.copy(warmupSeconds = 0).warmupTicks)
    }

    /** 補全列出全部選項名稱與節奏、歷史處理方式的值。 */
    @Test
    fun `suggestions list every option and the choice values`() {
        assertEquals(listOf("pace=", "history=", "max_mspt=", "warmup=", "seed="), StressRunOptionSyntax.SYNTAX.suggest("[").candidates.map { it.text })
        assertEquals(listOf("write", "encode", "off"), StressRunOptionSyntax.SYNTAX.suggest("[history=").candidates.map { it.text })
        assertEquals(listOf("realtime", "fast"), StressRunOptionSyntax.SYNTAX.suggest("[pace=").candidates.map { it.text })
    }

    /**
     * 解析選項並套用到預設設定。
     *
     * @param text 選項文字。
     * @return 測試設定。
     */
    private fun options(text: String): StressRunOptions = StressRunOptionSyntax.options(assertIs<DebugOptionParse.Parsed>(StressRunOptionSyntax.SYNTAX.parse(text)).options)

    /**
     * 解析並要求失敗。
     *
     * @param text 選項文字。
     * @return 第一個錯誤。
     */
    private fun error(text: String): DebugOptionError = assertIs<DebugOptionParse.Failed>(StressRunOptionSyntax.SYNTAX.parse(text)).error
}
