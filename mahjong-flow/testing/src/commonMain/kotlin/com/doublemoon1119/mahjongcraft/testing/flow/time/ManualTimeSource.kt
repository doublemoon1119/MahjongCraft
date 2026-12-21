package com.doublemoon1119.mahjongcraft.testing.flow.time

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.DurationUnit

/** 只在測試推進時前進的時間來源。可以在一個執行緒推進、另一個執行緒讀取。 */
@OptIn(ExperimentalAtomicApi::class)
class ManualTimeSource : AbstractLongTimeSource(DurationUnit.NANOSECONDS) {
    /** 目前的讀數，以奈秒計。 */
    private val now = AtomicLong(0L)

    override fun read(): Long = now.load()

    /**
     * 讓時間前進。
     *
     * @param duration 前進的長度，不可為負。
     */
    operator fun plusAssign(duration: Duration) {
        require(!duration.isNegative()) { "Time cannot move backwards" }
        now.addAndFetch(duration.inWholeNanoseconds)
    }
}
