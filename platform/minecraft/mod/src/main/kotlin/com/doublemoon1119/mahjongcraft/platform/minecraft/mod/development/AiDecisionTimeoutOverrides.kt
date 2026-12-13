package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionTimeouts
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 開發工具依對局換掉的 AI 決策等待上限。沒有換掉的對局使用執行器的上限。 */
class AiDecisionTimeoutOverrides : AiDecisionTimeouts {
    /** 換掉的等待上限，依對局。 */
    private val overrides = ConcurrentHashMap<Uuid, Duration>()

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

    override fun timeout(gameId: Uuid, default: Duration): Duration = overrides[gameId] ?: default
}
