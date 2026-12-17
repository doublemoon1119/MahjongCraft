package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 開發用規則登記的和牌提示解析外層，讓自動測試觀察提示解析失敗時的和牌演出。
 *
 * - 測試要求之後，下一次解析依要求的方式故意失敗一次，之後恢復原本的解析。
 * - 只包住開發用規則的解析，一般日麻對局不受影響。
 * - 解析可能在任何執行緒執行，狀態都是原子的。
 */
internal object DebugCueResolverFault {
    /** 下一次解析要怎麼故意失敗；沒有要求時為 null。 */
    private val armed = AtomicReference<Mode?>(null)

    /** 解析本身丟錯的次數。 */
    private val resolverFailures = AtomicInteger()

    /** 回傳的清單在讀取時丟錯的次數。 */
    private val listFailures = AtomicInteger()

    /** 失敗方式。 */
    enum class Mode {
        /** 解析本身丟一般例外。 */
        THROW,

        /** 解析回傳一個讀取時丟一般例外的清單。 */
        FAILING_LIST,
    }

    /**
     * 讓下一次解析故意失敗，並把計數歸零。
     *
     * @param mode 失敗方式。
     */
    fun arm(mode: Mode) {
        resolverFailures.set(0)
        listFailures.set(0)
        armed.set(mode)
    }

    /** 取消還沒發生的故意失敗，計數保留。 */
    fun disarm() {
        armed.set(null)
    }

    /** 要求之後，解析本身故意丟錯的次數。 */
    fun resolverFailures(): Int = resolverFailures.get()

    /** 要求之後，回傳的清單在讀取時故意丟錯的次數。 */
    fun listFailures(): Int = listFailures.get()

    /**
     * 包住 [delegate]，測試要求時依要求的方式故意失敗一次。
     *
     * @param delegate 原本的解析。
     * @return 包好的解析。
     */
    fun wrap(delegate: WinCelebrationCueResolver): WinCelebrationCueResolver = WinCelebrationCueResolver { result: HandValueResult ->
        when (armed.getAndSet(null)) {
            Mode.THROW -> {
                resolverFailures.incrementAndGet()
                error("Autotest cue resolver fault")
            }
            Mode.FAILING_LIST -> FailingList
            null -> delegate.resolve(result)
        }
    }

    /** 任何讀取都丟一般例外的清單。 */
    private object FailingList : AbstractList<String>() {
        override val size: Int
            get() {
                listFailures.incrementAndGet()
                error("Autotest cue list fault")
            }

        override fun get(index: Int): String {
            listFailures.incrementAndGet()
            error("Autotest cue list fault")
        }
    }
}
