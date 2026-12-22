package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import org.slf4j.Logger

/**
 * 呼叫選用模組的程式。對方更新後移除或改掉我們用到的類別或方法時，只停用這項整合，遊戲照常運作。
 *
 * - 第一次遇到 [LinkageError] 時記錄一次，之後不再呼叫對方，一律回傳替代值。
 * - 其他例外照常拋出。
 *
 * @property integration 記錄中顯示的整合名稱。
 * @property logger 記錄停用原因。
 */
class OptionalModCalls(private val integration: String, private val logger: Logger) {
    @Volatile
    private var disabled = false

    /**
     * 呼叫對方的程式。
     *
     * @param T 結果的型別。
     * @param fallback 整合已停用時的替代值。
     * @param action 對方的類別須放在另一個類別中使用，沒有安裝對方時才不會載入。
     * @return [action] 的結果，或整合已停用時的 [fallback]。
     */
    fun <T> call(fallback: T, action: () -> T): T {
        if (disabled) return fallback
        return try {
            action()
        } catch (error: LinkageError) {
            disabled = true
            logger.warn("Disabled the integration with {}: the installed version is not compatible", integration, error)
            fallback
        }
    }
}
