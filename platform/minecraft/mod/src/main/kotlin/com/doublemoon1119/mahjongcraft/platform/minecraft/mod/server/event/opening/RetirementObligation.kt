package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlin.uuid.Uuid

/**
 * 開局控制欠下的一項清理，例如清除開局的骰子或釋放桌中央預約。
 *
 * - 由多個步驟組成，每個步驟完成後標記，之後的擁有者只執行尚未完成的步驟。
 * - 被取代時記錄本身隨義務清單轉移，不複製。
 * - 只在伺服器執行緒執行。
 *
 * @property name 診斷用的名稱。
 * @property matchId 這項清理所屬的場次。清理只作用於這一場的確切資源；那一場被移除時，即使這項清理已轉移給之後開局的控制也照樣履行。
 * @param steps 依序執行的步驟名稱與動作。動作需冪等，並只作用於建立時擷取的確切範圍。
 */
internal class RetirementObligation(val name: String, val matchId: Uuid, steps: List<Pair<String, () -> Unit>>) {
    /** 尚未完成的步驟。 */
    private val remaining = ArrayDeque(steps)

    /** 全部步驟都已完成。 */
    val isFulfilled: Boolean get() = remaining.isEmpty()

    /**
     * 依序執行尚未完成的步驟。每個步驟各自隔離失敗：失敗的步驟留著重試，其他步驟照常執行。
     *
     * @param onFailure 收到失敗的步驟名稱與例外。
     * @return 全部步驟都已完成時為 true。
     */
    fun fulfil(onFailure: (String, Exception) -> Unit): Boolean {
        repeat(remaining.size) {
            val step = remaining.removeFirst()
            try {
                step.second()
            } catch (failure: Exception) {
                onFailure(step.first, failure)
                remaining.addLast(step)
            }
        }
        return isFulfilled
    }
}
