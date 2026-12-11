package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.time.Duration

/** 處置者等待呈現效果鎖的方式。 */
fun interface PresentationEffectLockWait {
    /**
     * 在 [timeout] 內嘗試取得 [lock]。
     *
     * @param lock 要取得的效果鎖。
     * @param timeout 最多等待的時間，不為負。
     * @return 取得時為 true；時間到仍未取得時為 false。
     * @throws InterruptedException 等待期間被中斷。
     */
    fun tryLock(lock: ReentrantLock, timeout: Duration): Boolean

    /** 正式使用的等待方式：[ReentrantLock.tryLock] 的計時等待。 */
    object Native : PresentationEffectLockWait {
        override fun tryLock(lock: ReentrantLock, timeout: Duration): Boolean = lock.tryLock(timeout.inWholeNanoseconds, TimeUnit.NANOSECONDS)
    }
}
