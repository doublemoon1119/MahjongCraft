package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history

import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryRunLimits
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 一批歷史生成的時間上限。
 *
 * @property matchTimeout 建立一場對局，以及跑完一場對局各自的上限。
 * @property batchTimeout 整批的上限。
 * @property writerTimeout 每次寫入、確認與收尾的上限。
 * @property runner 每場對局交給逐批執行器的上限。
 */
data class HistoryGenerationLimits(
    val matchTimeout: Duration = 5.minutes,
    val batchTimeout: Duration = 30.minutes,
    val writerTimeout: Duration = 60.seconds,
    val runner: HeadlessHistoryRunLimits = HeadlessHistoryRunLimits(),
)
