package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusal
import kotlin.uuid.Uuid

/**
 * 開發工具用的生成故障：讓指定牌桌、指定來源的正式實體生成失敗，例如讓一張牌桌的牌牆生成失敗。
 *
 * - [fail] 之後到達的生成失敗，每次拒絕前在伺服器執行緒呼叫登記的回呼，供測試記下失敗當下的世界；[restore] 之後恢復。
 * - 沒有指定的牌桌與來源不受影響。
 */
internal class DebugEntitySpawnFault : EntitySpawnRefusal {
    /** 目前失敗的牌桌與生成來源，以及拒絕前的回呼。 */
    private val failing = mutableMapOf<Pair<Uuid, String>, () -> Unit>()

    /**
     * 讓牌桌之後來自 [source] 的生成失敗。
     *
     * @param tableId 牌桌。
     * @param source 生成來源識別，例如 `tile-wall`。
     * @param onRefused 每次拒絕前在伺服器執行緒呼叫，這時被拒絕的實體還沒有加入世界。
     */
    @Synchronized
    fun fail(tableId: Uuid, source: String, onRefused: () -> Unit) {
        failing[tableId to source] = onRefused
    }

    /**
     * 恢復牌桌來自 [source] 的生成。
     *
     * @param tableId 牌桌。
     * @param source 生成來源識別。
     */
    @Synchronized
    fun restore(tableId: Uuid, source: String) {
        failing -= tableId to source
    }

    override fun refuses(source: String, tableId: Uuid?): Boolean {
        if (tableId == null) return false
        val onRefused = synchronized(this) { failing[tableId to source] } ?: return false
        onRefused()
        return true
    }
}
