package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionTimeouts
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 開發工具換掉的 AI 決策等待上限。
 *
 * - 依對局換掉的上限優先，其次是對所有對局換掉的上限；都沒有時使用執行器的上限。
 */
class AiDecisionTimeoutOverrides : AiDecisionTimeouts {
    /** 換掉的等待上限，依對局。 */
    private val overrides = ConcurrentHashMap<Uuid, Duration>()

    /** 對所有對局換掉的等待上限的登記；沒有時為 null。 */
    private val all = AtomicReference<AllOverride?>(null)

    /**
     * 換掉一局的等待上限，直到關閉回傳的登記。
     *
     * @param gameId 對局。
     * @param timeout 新的等待上限，必須為正值；[Duration.INFINITE] 表示不限。
     * @return 關閉時改回執行器的上限。
     */
    fun override(gameId: Uuid, timeout: Duration): AutoCloseable {
        require(timeout.isPositive()) { "The AI decision timeout must be positive: $timeout" }
        overrides[gameId] = timeout
        return AutoCloseable { overrides.remove(gameId, timeout) }
    }

    /**
     * 換掉所有對局的等待上限，直到關閉回傳的登記。同時只能有一個。
     *
     * @param timeout 新的等待上限，必須為正值；[Duration.INFINITE] 表示不限。
     * @return 關閉時取消這個登記。
     */
    fun overrideAll(timeout: Duration): AutoCloseable {
        require(timeout.isPositive()) { "The AI decision timeout must be positive: $timeout" }
        val registration = AllOverride(timeout)
        check(all.compareAndSet(null, registration)) { "Another override for every game is active: ${all.get()?.timeout}" }
        return AutoCloseable { all.compareAndSet(registration, null) }
    }

    override fun timeout(gameId: Uuid, default: Duration): Duration = overrides[gameId] ?: all.get()?.timeout ?: default

    /**
     * 對所有對局換掉等待上限的一次登記，以實例區分。
     *
     * @property timeout 換掉的等待上限。
     */
    private class AllOverride(val timeout: Duration)
}
