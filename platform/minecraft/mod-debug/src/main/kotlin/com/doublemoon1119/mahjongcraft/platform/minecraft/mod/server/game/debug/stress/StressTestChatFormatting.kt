package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.ai.api.extension.AiDecisionContext
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.debug.StressDebugKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryWriterStage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.prefixedConfigMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressOptionError
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressStepStage
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressStopReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.TimingSummary
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import java.util.Locale

/**
 * 壓力測試的完整報告訊息：執行中顯示目前數據，停止後加上停止原因與爬坡結果。
 *
 * @param report 要呈現的測試快照。
 * @return 帶模組前綴與分行欄位的報告文字。
 */
internal fun stressTestReportMessage(report: StressTestReport): MutableComponent = prefixedConfigMessage(
    message = stressText(if (report.running) StressDebugKeys.TITLE_RUNNING else StressDebugKeys.TITLE_STOPPED),
    color = if (report.running) ChatFormatting.AQUA else ChatFormatting.YELLOW,
).also { message ->
    message.append(entry(StressDebugKeys.SCENARIO, Component.literal(report.scenarioId), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.SEED, Component.literal(report.seed.toString()), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.MODE, modeText(report.mode), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.PACE, stressText(paceKey(report.pace)), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.HISTORY_MODE, stressText(report.historyMode.translationKey), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.TABLES, Component.literal(report.tables.toString()), ChatFormatting.GREEN))
        .append(entry(StressDebugKeys.COMPLETED, Component.literal(report.completedMatches.toString()), ChatFormatting.GREEN))
        .append(entry(StressDebugKeys.FAILED, Component.literal(report.failedMatches.toString()), if (report.failedMatches > 0) ChatFormatting.RED else ChatFormatting.GREEN))
        .append(entry(StressDebugKeys.ELAPSED, Component.literal(formatSeconds(report.elapsedTicks)), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.WARMUP, warmupText(report), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.TICK, Component.literal(formatTriple(report.tickAverageMillis, report.tickP95Millis, report.tickMaxMillis)), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.TICK_INTERVAL, Component.literal(formatTriple(report.tickIntervalAverageMillis, report.tickIntervalP95Millis, report.tickIntervalMaxMillis)), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.LAG, Component.literal("${formatMillis(report.lagMillis)} ms"), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.ADVANCE_PER_SECOND, Component.literal("${formatMillis(report.advanceMillisPerSecond)} ms"), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.SLOW_TICKS, Component.literal(formatSlowTicks(report)), ChatFormatting.AQUA))
        .append(stutterEntry(report))
        .append(entry(StressDebugKeys.STEP, Component.literal(formatTriple(report.stepAverageMillis, report.stepP95Millis, report.stepMaxMillis)), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.STEP_BREAKDOWN, Component.empty(), ChatFormatting.AQUA))
    report.stepStages.forEach { (stage, summary) ->
        message.append(subEntry(stressText(stage.translationKey), formatAverageMax(summary)))
    }
    message.append(entry(StressDebugKeys.HISTORY_RECORDING, Component.literal(formatAverageMax(report.historyRecording)), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.AI_LATENCY, Component.literal(formatMillisList(report.aiLatencyAverageMillis, report.aiLatencyP95Millis, report.aiLatencyP99Millis, report.aiLatencyMaxMillis)), ChatFormatting.AQUA))
        .append(
            entry(
                key = StressDebugKeys.AI_DECISIONS,
                value = Component.literal("${report.aiDecisions} / ${report.aiTimeouts} / ${report.aiPreviousStillRunning}"),
                valueColor = if (report.aiTimeouts + report.aiPreviousStillRunning > 0) ChatFormatting.RED else ChatFormatting.AQUA,
            ),
        )
        .append(entry(StressDebugKeys.STALE_DECISIONS, Component.literal(report.staleDecisions.toString()), ChatFormatting.AQUA))
        .append(
            entry(
                key = StressDebugKeys.STRATEGY_CALLS,
                value = Component.literal("${report.unfinishedStrategyCalls} / ${report.unfinishedStrategyPeak} / ${report.strategyCapacity}"),
                valueColor = ChatFormatting.AQUA,
            ),
        )
    message.append(entry(StressDebugKeys.PEAK_PER_TICK, Component.literal("${report.maxStepsInTick} / ${report.maxEventsInTick}"), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.EVENTS, Component.literal(formatEvents(report)), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.WRITER_BREAKDOWN, Component.empty(), ChatFormatting.AQUA))
    report.writerStages.forEach { (stage, summary) ->
        message.append(subEntry(stressText(stage.translationKey), "${formatAverageMax(summary)} ×${summary.count}"))
    }
    message.append(entry(StressDebugKeys.PENDING, Component.literal("${report.pendingEvents} / ${report.pendingPeak} / ${report.pendingCapacity}"), ChatFormatting.AQUA))
        .append(entry(StressDebugKeys.LOST, Component.literal(report.lostSegments.toString()), if (report.lostSegments > 0) ChatFormatting.RED else ChatFormatting.GREEN))
        .append(
            entry(
                key = StressDebugKeys.WRITER,
                value = stressText(if (report.writerFailed) StressDebugKeys.WRITER_FAILED else StressDebugKeys.WRITER_OK),
                valueColor = if (report.writerFailed) ChatFormatting.RED else ChatFormatting.GREEN,
            ),
        )
        .append(entry(StressDebugKeys.MEMORY, Component.literal("${report.usedMemoryMiB} MiB"), ChatFormatting.GRAY))
        .append(entry(StressDebugKeys.GC, Component.literal("${report.gc.count} / ${report.gc.millis} ms"), ChatFormatting.GRAY))
    report.timeSeriesFile?.let { file -> message.append(entry(StressDebugKeys.TIME_SERIES, Component.literal(file), ChatFormatting.GRAY)) }
    report.stopReason?.let { reason ->
        message.append(entry(StressDebugKeys.STOP_REASON, stressText(reason.translationKey), ChatFormatting.YELLOW))
    }
    report.sustainedTables?.let { tables ->
        message.append(entry(StressDebugKeys.SUSTAINED, Component.literal(tables.toString()), ChatFormatting.GOLD))
    }
}

/**
 * 報告的所有欄位，以一行英文輸出到 log。主控台開始的測試沒有玩家可收報告，也方便比較不同次的結果。
 *
 * @param report 要格式化的測試快照。
 * @return 供記錄與比較的單行英文摘要。
 */
internal fun stressTestReportLogLine(report: StressTestReport): String = with(report) {
    buildString {
        append("reason=").append(stopReason)
        append(", scenario=").append(scenarioId)
        append(", seed=").append(seed)
        append(", mode=").append(
            when (mode) {
                is StressTestMode.Fixed -> "fixed:${mode.tables}"
                is StressTestMode.Ramp -> "ramp"
            },
        )
        append(", pace=").append(pace.commandName)
        append(", historyMode=").append(historyMode.commandName)
        append(", warmupSeconds=").append(warmupTicks / TICKS_PER_SECOND)
        append(", elapsedSeconds=").append(elapsedTicks / TICKS_PER_SECOND)
        append(", measuredSeconds=").append(formatMillis(measuredSeconds))
        append(", tables=").append(tables)
        append(", completed=").append(completedMatches)
        append(", stalled=").append(failedMatches)
        append(", tickMs(avg/p95/max)=").append(listOf(tickAverageMillis, tickP95Millis, tickMaxMillis).joinToString("/", transform = ::formatMillis))
        append(", tickIntervalMs(avg/p95/max)=").append(listOf(tickIntervalAverageMillis, tickIntervalP95Millis, tickIntervalMaxMillis).joinToString("/", transform = ::formatMillis))
        append(", lagMs=").append(formatMillis(lagMillis))
        append(", advanceMsPerSecond=").append(formatMillis(advanceMillisPerSecond))
        append(", slowTicks(").append(slowTicks.keys.joinToString("/") { ">${it}ms" }).append(")=").append(formatSlowTicks(report).replace(" ", ""))
        append(", stutter(limitMs/tables)=").append(formatMillis(stutterLimitMillis)).append('/').append(stutterTables)
        append(", stepMs(avg/p95/max)=").append(listOf(stepAverageMillis, stepP95Millis, stepMaxMillis).joinToString("/", transform = ::formatMillis))
        append(", stepStageMs(avg/max)=").append(
            stepStages.entries.joinToString(",") { (stage, summary) -> "${stage.name.lowercase(Locale.ROOT)}:${formatMillis(summary.averageMillis)}/${formatMillis(summary.maxMillis)}" },
        )
        append(", historyRecordingMsPerTick(avg/max)=").append("${formatMillis(historyRecording.averageMillis)}/${formatMillis(historyRecording.maxMillis)}")
        append(", aiLatencyMs(avg/p95/p99/max)=")
        append(listOf(aiLatencyAverageMillis, aiLatencyP95Millis, aiLatencyP99Millis, aiLatencyMaxMillis).joinToString("/", transform = ::formatMillis))
        append(", aiDecisions(total/timedOut/previousStillRunning)=").append("$aiDecisions/$aiTimeouts/$aiPreviousStillRunning")
        append(", staleDecisions=").append(staleDecisions)
        append(", strategyCalls(now/peak/capacity)=").append("$unfinishedStrategyCalls/$unfinishedStrategyPeak/$strategyCapacity")
        append(", peakPerTick(steps/events)=").append("$maxStepsInTick/$maxEventsInTick")
        append(", events(produced/written)=").append("$eventsProduced/$eventsWritten")
        append(", eventsPerSecond(produced/written)=").append("${formatMillis(perSecond(eventsProduced, measuredSeconds))}/${formatMillis(perSecond(eventsWritten, measuredSeconds))}")
        append(", writerStageMs(avg/max/count)=").append(
            writerStages.entries.joinToString(",") { (stage, summary) ->
                "${stage.name.lowercase(Locale.ROOT)}:${formatMillis(summary.averageMillis)}/${formatMillis(summary.maxMillis)}/${summary.count}"
            },
        )
        append(", pending(now/peak/capacity)=").append("$pendingEvents/$pendingPeak/$pendingCapacity")
        append(", lostSegments=").append(lostSegments)
        append(", writerFailed=").append(writerFailed)
        append(", memoryMiB=").append(usedMemoryMiB)
        append(", gc(count/ms)=").append("${gc.count}/${gc.millis}")
        append(", timeSeries=").append(timeSeriesFile)
        append(", sustainedTables=").append(sustainedTables)
    }
}

/**
 * 一次 AI 出牌決策的情境，以一行英文輸出到 log，用來重現異常緩慢的決策。
 *
 * 牌以數字加花色表示：m 萬子、p 筒子、s 條子。字牌 1z 至 7z 依序為東、南、西、北、白、發、中。看不到的牌為 ?。
 *
 * @param context 策略取得的決策情境，僅輸出其中可見的牌。
 * @return 回合、座風、手牌、副露與合法動作的單行英文摘要。
 */
internal fun stressAiDecisionLogText(context: AiDecisionContext): String {
    val snapshot = context.snapshot
    val self = snapshot.players.firstOrNull { it.id == context.selfId }
    return buildString {
        append("phase=").append(context.phase)
        append(", round=").append(snapshot.prevalentWind).append(' ').append(snapshot.roundNumber).append('-').append(snapshot.comboCount)
        append(", seatWind=").append(self?.seatWind)
        append(", hand=").append(self?.hand?.standingTiles?.joinToString(" ") { tileNotation(it.tile) })
        append(", drawn=").append(self?.hand?.lastDrawn?.let { tileNotation(it.tile) })
        append(", melds=").append(self?.hand?.melds?.joinToString(prefix = "[", postfix = "]") { meld -> "${meld.type} ${meld.tiles.joinToString(" ") { tileNotation(it.tile) }}" })
        append(", legalActions=").append(context.legalActions.joinToString(prefix = "[", postfix = "]") { it::class.simpleName.orEmpty() })
    }
}

/**
 * 一張牌的簡寫。
 *
 * @param tile 牌種。null 表示沒有提供或不可見。
 * @return 牌種簡寫、擴充牌 ID，或未知牌符號。
 */
private fun tileNotation(tile: Tile?): String = when (tile) {
    null -> "?"
    is Tile.Numeric -> "${tile.value}" + when (tile.suit) {
        Tile.Suit.Character -> "m"
        Tile.Suit.Dot -> "p"
        Tile.Suit.Bamboo -> "s"
    }
    Tile.Honor.East -> "1z"
    Tile.Honor.South -> "2z"
    Tile.Honor.West -> "3z"
    Tile.Honor.North -> "4z"
    Tile.Honor.White -> "5z"
    Tile.Honor.Green -> "6z"
    Tile.Honor.Red -> "7z"
    is Tile.Extension -> "${tile.typeId.namespace}:${tile.typeId.path}"
}

/**
 * 帶有固定前綴的單行壓力測試回覆。
 *
 * @param key 內容的翻譯鍵。
 * @param color 內容的文字顏色。
 * @return 帶模組前綴的回覆文字。
 */
internal fun stressTestMessage(key: String, color: ChatFormatting): MutableComponent = prefixedConfigMessage(stressText(key), color)

/**
 * 開始測試的回覆，附上這次使用的基準種子，之後可以用 `seed` 選項重跑同樣的對局。
 *
 * @param seed 這次測試的基準種子。
 * @return 帶模組前綴的綠色回覆。
 */
internal fun stressTestStartedMessage(seed: Long): MutableComponent = stressTestMessage(StressDebugKeys.STARTED, ChatFormatting.GREEN)
    .append(entry(StressDebugKeys.SEED, Component.literal(seed.toString()), ChatFormatting.GRAY))

/**
 * 桌數安排的顯示文字。
 *
 * @param mode 固定桌數或爬坡安排。
 * @return 對應安排的本地化文字。
 */
private fun modeText(mode: StressTestMode): Component = when (mode) {
    is StressTestMode.Fixed -> Component.translatableWithFallback(StressDebugKeys.MODE_FIXED, "Fixed %s tables", mode.tables)
    is StressTestMode.Ramp -> stressText(StressDebugKeys.MODE_RAMP)
}

/**
 * 開始持續卡頓時的桌數。欄位名稱帶有卡頓的毫秒門檻。
 *
 * @param report 包含卡頓門檻與首次持續卡頓桌數的報告。
 * @return 包含門檻、桌數或尚未發生提示的欄位。
 */
private fun stutterEntry(report: StressTestReport): MutableComponent = Component.literal("\n  • ")
    .withStyle(ChatFormatting.GRAY)
    .append(Component.translatableWithFallback(StressDebugKeys.STUTTER, STRESS_FALLBACKS.getValue(StressDebugKeys.STUTTER), formatMillis(report.stutterLimitMillis)).withStyle(ChatFormatting.GRAY))
    .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
    .append(
        report.stutterTables?.let { Component.literal(it.toString()).withStyle(ChatFormatting.GOLD) }
            ?: stressText(StressDebugKeys.STUTTER_NONE).withStyle(ChatFormatting.GREEN),
    )

/**
 * 暖機狀態的顯示文字。
 *
 * @param report 包含暖機設定與剩餘 tick 數的報告。
 * @return 未設定、進行中或完成暖機的提示。
 */
private fun warmupText(report: StressTestReport): Component = when {
    report.warmupTicks == 0L -> stressText(StressDebugKeys.WARMUP_NONE)
    report.warmupRemainingTicks > 0 -> Component.translatableWithFallback(
        StressDebugKeys.WARMUP_RUNNING,
        "In progress, %s s left",
        (report.warmupRemainingTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND,
    )
    else -> Component.translatableWithFallback(StressDebugKeys.WARMUP_DONE, "Done, the first %s s are excluded", report.warmupTicks / TICKS_PER_SECOND)
}

/**
 * 選項解析錯誤的回覆。
 *
 * @param error 選項解析錯誤。
 * @return 帶模組前綴的紅色錯誤回覆。
 */
internal fun stressOptionErrorMessage(error: StressOptionError): MutableComponent = prefixedConfigMessage(
    message = when (error) {
        is StressOptionError.UnknownOption -> Component.translatableWithFallback(
            StressDebugKeys.UNKNOWN_OPTION,
            "Unknown stress test option: %s; use %s",
            error.token,
            StressOption.entries.joinToString(", ") { it.commandName },
        )
        is StressOptionError.MissingValue -> Component.translatableWithFallback(StressDebugKeys.MISSING_OPTION_VALUE, "Stress test option %s needs a value", error.option.commandName)
        is StressOptionError.DuplicateOption -> Component.translatableWithFallback(StressDebugKeys.DUPLICATE_OPTION, "Stress test option %s is given more than once", error.option.commandName)
        is StressOptionError.InvalidValue -> when (error.option) {
            StressOption.PACE -> stressText(StressDebugKeys.INVALID_PACE)
            StressOption.HISTORY -> stressText(StressDebugKeys.INVALID_HISTORY_MODE)
            StressOption.MAX_MSPT, StressOption.WARMUP -> {
                val range = requireNotNull(error.option.range)
                Component.translatableWithFallback(
                    StressDebugKeys.INVALID_OPTION_NUMBER,
                    "Stress test option %s must be a whole number from %s to %s",
                    error.option.commandName,
                    range.first,
                    range.last,
                )
            }
            StressOption.SEED -> Component.translatableWithFallback(
                StressDebugKeys.INVALID_SEED,
                "Stress test option %s must be a whole number",
                error.option.commandName,
            )
        }
    },
    color = ChatFormatting.RED,
)

/**
 * 推進節奏的翻譯鍵。
 *
 * @param pace 測試採用的推進節奏。
 * @return 對應節奏的翻譯鍵。
 */
private fun paceKey(pace: StressTestPace): String = when (pace) {
    StressTestPace.REALTIME -> StressDebugKeys.PACE_REALTIME
    StressTestPace.FAST -> StressDebugKeys.PACE_FAST
}

/**
 * 單一欄位：灰色欄位名稱加上指定顏色的值。
 *
 * @param key 欄位名稱的翻譯鍵。
 * @param value 顯示的值。使用副本，不修改原文字。
 * @param valueColor 值的文字顏色。
 * @return 以換行與項目符號開頭的欄位。
 */
private fun entry(key: String, value: Component, valueColor: ChatFormatting): MutableComponent = Component.literal("\n  • ")
    .withStyle(ChatFormatting.GRAY)
    .append(stressText(key).withStyle(ChatFormatting.GRAY))
    .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
    .append(value.copy().withStyle(valueColor))

/**
 * 縮排在上一個欄位下的子欄位。
 *
 * @param name 子欄位名稱。會直接設定此文字的顏色。
 * @param value 子欄位值。
 * @return 以換行與縮排項目符號開頭的子欄位。
 */
private fun subEntry(name: MutableComponent, value: String): MutableComponent = Component.literal("\n      ◦ ")
    .withStyle(ChatFormatting.DARK_GRAY)
    .append(name.withStyle(ChatFormatting.GRAY))
    .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
    .append(Component.literal(value).withStyle(ChatFormatting.AQUA))

/**
 * 以 [key] 建立帶英文備援的本地化文字。
 *
 * @param key 翻譯鍵。沒有英文備援時也作為備援內容。
 * @return 帶英文或鍵名備援的本地化文字。
 */
private fun stressText(key: String): MutableComponent = Component.translatableWithFallback(key, STRESS_FALLBACKS[key] ?: key)

/**
 * 以平均／第 95 百分位／最大值格式化毫秒數。
 *
 * @param average 平均毫秒數。
 * @param p95 第 95 百分位毫秒數。
 * @param max 最大毫秒數。
 * @return 各保留一位小數，以斜線分隔並附毫秒單位的文字。
 */
private fun formatTriple(average: Double, p95: Double, max: Double): String = "${formatMillis(average)} / ${formatMillis(p95)} / ${formatMillis(max)} ms"

/**
 * 以「／」串接多個毫秒數。
 *
 * @param values 按顯示順序排列的毫秒數。
 * @return 各保留一位小數，以斜線分隔並附毫秒單位的文字。
 */
private fun formatMillisList(vararg values: Double): String = values.joinToString(" / ", postfix = " ms", transform = ::formatMillis)

/**
 * 以平均／最大值格式化毫秒數。
 *
 * @param summary 計時摘要。
 * @return 平均與最大毫秒數，各保留一位小數。
 */
private fun formatAverageMax(summary: TimingSummary): String = "${formatMillis(summary.averageMillis)} / ${formatMillis(summary.maxMillis)} ms"

/**
 * 各門檻的超時 tick 比例，例如「1.5% / 0.2% / 0.0%」。
 *
 * @param report 包含各門檻超時次數與已量測 tick 數的報告。
 * @return 依門檻順序排列的百分比。未量測時比例為零。
 */
private fun formatSlowTicks(report: StressTestReport): String = report.slowTicks.values.joinToString(" / ") { count ->
    val ratio = if (report.measuredTicks == 0L) 0.0 else count * PERCENT / report.measuredTicks
    "${formatMillis(ratio)}%"
}

/**
 * 歷史事件的產生與處理數量及每秒速率。
 *
 * @param report 包含事件數與量測秒數的報告。
 * @return 產生／處理數量及對應每秒速率的文字。
 */
private fun formatEvents(report: StressTestReport): String = "${report.eventsProduced} / ${report.eventsWritten} " +
    "(${formatMillis(perSecond(report.eventsProduced, report.measuredSeconds))} / ${formatMillis(perSecond(report.eventsWritten, report.measuredSeconds))} /s)"

/**
 * 每秒速率。沒有經過時間時為 0。
 *
 * @param count 累計數量。
 * @param seconds 經過秒數。非正值時不計算速率。
 * @return 每秒數量，或時間非正值時的零。
 */
private fun perSecond(count: Long, seconds: Double): Double = if (seconds <= 0.0) 0.0 else count / seconds

/**
 * 以一位小數格式化。
 *
 * @param value 要格式化的數值，不限於毫秒。
 * @return 使用固定小數點符號、保留一位小數的文字。
 */
private fun formatMillis(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

/**
 * 把 tick 數換算成秒數。
 *
 * @param ticks 以每秒 20 tick 換算的 tick 數。
 * @return 整數除法取得的秒數與單位，不代表實際經過時間。
 */
private fun formatSeconds(ticks: Long): String = "${ticks / TICKS_PER_SECOND} s"

/** 一秒的伺服器 tick 數。 */
private const val TICKS_PER_SECOND = 20

/** 比例換算百分比。 */
private const val PERCENT = 100.0

/** 語言檔沒有對應文字時使用的英文。 */
private val STRESS_FALLBACKS: Map<String, String> = mapOf(
    StressDebugKeys.STARTED to "Stress test started",
    StressDebugKeys.INTEGRATED_SERVER_HINT to "This is a single-player integrated server; the client shares its resources, so treat the numbers as rough. Use a dedicated server to measure capacity.",
    StressDebugKeys.BUSY to "A stress test is already running",
    StressDebugKeys.INVALID_SCENARIO to "Invalid stress test scenario",
    StressDebugKeys.INVALID_PACE to "Invalid stress test pace; use realtime or fast",
    StressDebugKeys.INVALID_HISTORY_MODE to "Invalid stress test history mode; use write, encode or off",
    StressDebugKeys.STORAGE_UNAVAILABLE to "The stress test database could not be opened",
    StressDebugKeys.NOT_RUNNING to "There is no running stress test",
    StressDebugKeys.NO_REPORT to "There is no stress test report yet",
    StressDebugKeys.CLEARED to "The stress test database was deleted",
    StressDebugKeys.FILES_KEPT to "Stress test database files were kept; see the server log",
    StressDebugKeys.NOTHING_TO_CLEAR to "There is no stress test database to delete",
    StressDebugKeys.CLEAR_WHILE_RUNNING to "Stop the stress test before deleting its database",
    StressDebugKeys.TITLE_RUNNING to "Stress test running",
    StressDebugKeys.TITLE_STOPPED to "Stress test report",
    StressDebugKeys.SCENARIO to "Scenario",
    StressDebugKeys.SEED to "Base seed",
    StressDebugKeys.MODE to "Tables",
    StressDebugKeys.MODE_RAMP to "Ramp",
    StressDebugKeys.PACE to "Pace",
    StressDebugKeys.PACE_REALTIME to "Real time",
    StressDebugKeys.PACE_FAST to "Fast",
    StressDebugKeys.HISTORY_MODE to "History",
    StressDebugKeys.HISTORY_MODE_WRITE to "Record and write to the database",
    StressDebugKeys.HISTORY_MODE_ENCODE to "Record and encode only",
    StressDebugKeys.HISTORY_MODE_OFF to "Not recorded",
    StressDebugKeys.TABLES to "Running tables",
    StressDebugKeys.COMPLETED to "Completed matches",
    StressDebugKeys.FAILED to "Stalled matches",
    StressDebugKeys.ELAPSED to "Elapsed",
    StressDebugKeys.WARMUP to "Warm-up",
    StressDebugKeys.WARMUP_NONE to "None",
    StressDebugKeys.TICK to "Tick processing time (avg / p95 / max)",
    StressDebugKeys.TICK_INTERVAL to "Actual tick interval (avg / p95 / max)",
    StressDebugKeys.LAG to "Lag behind 50 ms per tick",
    StressDebugKeys.ADVANCE_PER_SECOND to "MahjongCraft advance time per second",
    StressDebugKeys.STUTTER to "Tables when stutter began (tick intervals over %s ms)",
    StressDebugKeys.SLOW_TICKS to "Ticks over 50 / 100 / 250 ms",
    StressDebugKeys.STEP to "MahjongCraft advance time per step (avg / p95 / max)",
    StressDebugKeys.STEP_BREAKDOWN to "Step breakdown (avg / max)",
    StressDebugKeys.STEP_STAGE_AI_CONTEXT to "AI view",
    StressDebugKeys.STEP_STAGE_RULES_AND_STATE to "Rules and state",
    StressDebugKeys.STEP_STAGE_SNAPSHOT_SYNC to "Snapshot sync",
    StressDebugKeys.STEP_STAGE_AI_DECISION to "AI thinking (background)",
    StressDebugKeys.HISTORY_RECORDING to "History recording per tick (avg / max)",
    StressDebugKeys.AI_LATENCY to "AI decision delay incl. queueing (avg / p95 / p99 / max)",
    StressDebugKeys.AI_DECISIONS to "AI decisions (total / timed out / previous still running)",
    StressDebugKeys.STALE_DECISIONS to "AI decisions redone after the game changed",
    StressDebugKeys.STRATEGY_CALLS to "Unfinished strategy calls (now / peak / limit)",
    StressDebugKeys.PEAK_PER_TICK to "Most in one tick (finished steps / history events)",
    StressDebugKeys.EVENTS to "History events produced / processed (per second)",
    StressDebugKeys.WRITER_BREAKDOWN to "History background work (avg / max × count)",
    StressDebugKeys.WRITER_STAGE_DISK_USAGE to "Disk usage check",
    StressDebugKeys.WRITER_STAGE_DECISION_SYNC to "Match status sync",
    StressDebugKeys.WRITER_STAGE_TOMBSTONES to "Deleted match check",
    StressDebugKeys.WRITER_STAGE_ENCODE to "Encoding",
    StressDebugKeys.WRITER_STAGE_BATCH_WRITE to "Batch write",
    StressDebugKeys.WRITER_STAGE_ARCHIVE to "Replay archiving",
    StressDebugKeys.WRITER_STAGE_MAINTENANCE to "Periodic maintenance",
    StressDebugKeys.WRITER_STAGE_STORAGE_STATS to "Storage statistics",
    StressDebugKeys.PENDING to "History backlog (now / peak / capacity)",
    StressDebugKeys.LOST to "Matches with lost history",
    StressDebugKeys.WRITER to "History background work",
    StressDebugKeys.WRITER_OK to "OK",
    StressDebugKeys.WRITER_FAILED to "Failed",
    StressDebugKeys.MEMORY to "Memory used",
    StressDebugKeys.GC to "Garbage collection (count / time)",
    StressDebugKeys.TIME_SERIES to "Per-second data file",
    StressDebugKeys.STOP_REASON to "Stop reason",
    StressDebugKeys.SUSTAINED to "Most tables sustained",
    StressDebugKeys.STUTTER_NONE to "Not yet",
    StressDebugKeys.REASON_REQUESTED to "Stopped by request",
    StressDebugKeys.REASON_FALLING_BEHIND to "The server fell behind 20 ticks per second",
    StressDebugKeys.REASON_HISTORY_BACKLOG to "History backlog reached the limit",
    StressDebugKeys.REASON_HISTORY_LOST to "History was lost",
    StressDebugKeys.REASON_HISTORY_WRITER_FAILED to "History background work failed",
    StressDebugKeys.REASON_SERVER_STOPPING to "Server stopping",
    StressDebugKeys.REASON_RUN_FAILED to "The stress test failed unexpectedly",
)

/** 壓力測試報告中歷史處理方式的翻譯鍵。 */
private val StressHistoryMode.translationKey: String
    get() = when (this) {
        StressHistoryMode.WRITE -> StressDebugKeys.HISTORY_MODE_WRITE
        StressHistoryMode.ENCODE -> StressDebugKeys.HISTORY_MODE_ENCODE
        StressHistoryMode.OFF -> StressDebugKeys.HISTORY_MODE_OFF
    }

/** 壓力測試報告中單步環節的翻譯鍵。 */
private val StressStepStage.translationKey: String
    get() = when (this) {
        StressStepStage.AI_CONTEXT -> StressDebugKeys.STEP_STAGE_AI_CONTEXT
        StressStepStage.RULES_AND_STATE -> StressDebugKeys.STEP_STAGE_RULES_AND_STATE
        StressStepStage.SNAPSHOT_SYNC -> StressDebugKeys.STEP_STAGE_SNAPSHOT_SYNC
        StressStepStage.AI_DECISION -> StressDebugKeys.STEP_STAGE_AI_DECISION
    }

/** 壓力測試報告中歷史背景工作環節的翻譯鍵。 */
private val HistoryWriterStage.translationKey: String
    get() = when (this) {
        HistoryWriterStage.DISK_USAGE -> StressDebugKeys.WRITER_STAGE_DISK_USAGE
        HistoryWriterStage.DECISION_SYNC -> StressDebugKeys.WRITER_STAGE_DECISION_SYNC
        HistoryWriterStage.TOMBSTONES -> StressDebugKeys.WRITER_STAGE_TOMBSTONES
        HistoryWriterStage.ENCODE -> StressDebugKeys.WRITER_STAGE_ENCODE
        HistoryWriterStage.BATCH_WRITE -> StressDebugKeys.WRITER_STAGE_BATCH_WRITE
        HistoryWriterStage.ARCHIVE -> StressDebugKeys.WRITER_STAGE_ARCHIVE
        HistoryWriterStage.MAINTENANCE -> StressDebugKeys.WRITER_STAGE_MAINTENANCE
        HistoryWriterStage.STORAGE_STATS -> StressDebugKeys.WRITER_STAGE_STORAGE_STATS
    }

/** 壓力測試報告中停止原因的翻譯鍵。 */
private val StressStopReason.translationKey: String
    get() = when (this) {
        StressStopReason.REQUESTED -> StressDebugKeys.REASON_REQUESTED
        StressStopReason.FALLING_BEHIND -> StressDebugKeys.REASON_FALLING_BEHIND
        StressStopReason.HISTORY_BACKLOG -> StressDebugKeys.REASON_HISTORY_BACKLOG
        StressStopReason.HISTORY_LOST -> StressDebugKeys.REASON_HISTORY_LOST
        StressStopReason.HISTORY_WRITER_FAILED -> StressDebugKeys.REASON_HISTORY_WRITER_FAILED
        StressStopReason.SERVER_STOPPING -> StressDebugKeys.REASON_SERVER_STOPPING
        StressStopReason.RUN_FAILED -> StressDebugKeys.REASON_RUN_FAILED
    }
