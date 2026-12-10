package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionSyntax
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionValues
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.ParsedDebugOptions
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestPace

/** 壓力測試指令的 `[key=value,...]` 選項，名稱與範圍取自 [StressOption]。 */
internal object StressRunOptionSyntax {
    /** 推進節奏。 */
    val PACE: DebugOption<StressTestPace> = DebugOption(
        key = StressOption.PACE.commandName,
        values = DebugOptionValues.Choices(StressTestPace.entries.associateBy { it.commandName }),
    )

    /** 歷史處理方式。 */
    val HISTORY: DebugOption<StressHistoryMode> = DebugOption(
        key = StressOption.HISTORY.commandName,
        values = DebugOptionValues.Choices(StressHistoryMode.entries.associateBy { it.commandName }),
    )

    /** 判定卡頓的單次 tick 實際間隔毫秒數。 */
    val MAX_MSPT: DebugOption<Int> = DebugOption(
        key = StressOption.MAX_MSPT.commandName,
        values = DebugOptionValues.WholeNumber(
            range = requireNotNull(StressOption.MAX_MSPT.range),
            suggestions = listOf(StressRunOptions.DEFAULT.stutterLimitMillis.toString()),
        ),
    )

    /** 暖機秒數。 */
    val WARMUP: DebugOption<Int> = DebugOption(
        key = StressOption.WARMUP.commandName,
        values = DebugOptionValues.WholeNumber(range = requireNotNull(StressOption.WARMUP.range), suggestions = listOf("0", "30", "60")),
    )

    /** 基準種子。 */
    val SEED: DebugOption<Long> = DebugOption(key = StressOption.SEED.commandName, values = DebugOptionValues.AnyLong)

    /** 壓力測試選項的語法。 */
    val SYNTAX: DebugOptionSyntax = DebugOptionSyntax(listOf(PACE, HISTORY, MAX_MSPT, WARMUP, SEED))

    /**
     * 把寫出的選項套到 [StressRunOptions.DEFAULT] 上。
     *
     * @param parsed 寫出的選項。
     * @return 測試設定。
     */
    fun options(parsed: ParsedDebugOptions): StressRunOptions {
        val defaults = StressRunOptions.DEFAULT
        return StressRunOptions(
            pace = parsed[PACE] ?: defaults.pace,
            historyMode = parsed[HISTORY] ?: defaults.historyMode,
            stutterLimitMillis = parsed[MAX_MSPT] ?: defaults.stutterLimitMillis,
            warmupSeconds = parsed[WARMUP] ?: defaults.warmupSeconds,
            seed = parsed[SEED] ?: defaults.seed,
        )
    }
}
