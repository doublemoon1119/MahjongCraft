package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import java.util.concurrent.atomic.AtomicLong
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.DurationUnit

/** 只在測試推進時前進的時間來源。可以在一個執行緒推進、另一個執行緒讀取。 */
class ManualTimeSource : AbstractLongTimeSource(DurationUnit.NANOSECONDS) {
    /** 目前的讀數，以奈秒計。 */
    private val now = AtomicLong()

    override fun read(): Long = now.get()

    /**
     * 讓時間前進。
     *
     * @param duration 前進的長度，不可為負。
     */
    operator fun plusAssign(duration: Duration) {
        require(!duration.isNegative()) { "Time cannot move backwards" }
        now.addAndGet(duration.inWholeNanoseconds)
    }
}
