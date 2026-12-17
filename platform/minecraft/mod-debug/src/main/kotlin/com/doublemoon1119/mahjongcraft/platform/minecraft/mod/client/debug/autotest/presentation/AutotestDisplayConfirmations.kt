package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ClientDisplayConfirmationObserver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ClientDisplayConfirmationObservers
import org.koin.core.context.GlobalContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 記下客戶端曾套用「已確認」的實體，記到之後就保留，實體移除後也一樣。
 *
 * 只在 [observe] 的期間記錄。
 */
internal class AutotestDisplayConfirmations private constructor() : ClientDisplayConfirmationObserver {
    /** 曾在客戶端套用為已確認的實體。 */
    private val confirmed: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    override fun confirmationApplied(entityId: UUID, confirmed: Boolean) {
        if (confirmed) this.confirmed += entityId
    }

    /**
     * 其中是否有任何實體曾在客戶端被確認。
     *
     * @param ids 實體。
     * @return 曾確認時為 true。
     */
    fun anyConfirmed(ids: Collection<UUID>): Boolean = ids.any(confirmed::contains)

    /**
     * 這些實體是否都曾在客戶端被確認。
     *
     * @param ids 實體。
     * @return 都曾確認時為 true。
     */
    fun allConfirmed(ids: Collection<UUID>): Boolean = ids.all(confirmed::contains)

    companion object {
        /**
         * 在 [block] 期間登記一份新的紀錄，結束時（包括拋出例外）移除。
         *
         * @param block 使用紀錄的工作。
         * @return [block] 的結果。
         */
        suspend fun <T> observe(block: suspend (AutotestDisplayConfirmations) -> T): T {
            val observers = GlobalContext.get().get<ClientDisplayConfirmationObservers>()
            val confirmations = AutotestDisplayConfirmations()
            observers.register(confirmations)
            return try {
                block(confirmations)
            } finally {
                observers.unregister(confirmations)
            }
        }
    }
}
