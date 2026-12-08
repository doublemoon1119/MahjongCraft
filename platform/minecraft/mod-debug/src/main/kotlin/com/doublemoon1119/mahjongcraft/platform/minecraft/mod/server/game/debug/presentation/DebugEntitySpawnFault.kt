package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusal
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 開發工具用的生成故障：讓指定牌桌、指定來源的正式實體生成失敗，例如讓一張牌桌的牌牆生成失敗；也可以只觀察生成。
 *
 * - [fail] 之後到達的生成失敗，每次拒絕前在伺服器執行緒呼叫登記的回呼，供測試記下失敗當下的世界；[restore] 之後恢復。
 * - [observe] 之後到達的生成照常進行，加入世界之前在伺服器執行緒把實體交給登記的回呼；有登記結果回呼時，生成結束後再把實體與
 *   是否加入世界交給它。[stopObserving] 之後兩者都不再呼叫。
 * - 沒有指定的牌桌與來源不受影響。
 */
internal class DebugEntitySpawnFault : EntitySpawnRefusal {
    /** 目前失敗的牌桌與生成來源，以及拒絕前的回呼。 */
    private val failing = mutableMapOf<Pair<Uuid, String>, () -> Unit>()

    /** 目前觀察的牌桌與生成來源，以及加入世界之前的回呼。 */
    private val observing = mutableMapOf<Pair<Uuid, String>, (Entity) -> Unit>()

    /** 目前觀察的牌桌與生成來源，以及生成結束後的回呼。 */
    private val observingResults = mutableMapOf<Pair<Uuid, String>, (Entity, Boolean) -> Unit>()

    /**
     * 觀察牌桌之後來自 [source] 的生成，不讓它失敗。
     *
     * @param tableId 牌桌。
     * @param source 生成來源識別，例如 `dice-roll-die`。
     * @param onSpawn 每次生成加入世界之前在伺服器執行緒呼叫，收到還沒加入世界的實體。
     */
    @Synchronized
    fun observe(tableId: Uuid, source: String, onSpawn: (Entity) -> Unit) {
        observing[tableId to source] = onSpawn
    }

    /**
     * 觀察牌桌之後來自 [source] 的生成結果。
     *
     * @param tableId 牌桌。
     * @param source 生成來源識別。
     * @param onResult 每次生成結束後在伺服器執行緒呼叫，收到這次生成的實體與它是否加入了世界；加入世界時拋出例外則不呼叫。
     */
    @Synchronized
    fun observeResults(tableId: Uuid, source: String, onResult: (Entity, Boolean) -> Unit) {
        observingResults[tableId to source] = onResult
    }

    /**
     * 停止觀察牌桌來自 [source] 的生成。
     *
     * @param tableId 牌桌。
     * @param source 生成來源識別。
     */
    @Synchronized
    fun stopObserving(tableId: Uuid, source: String) {
        observing -= tableId to source
        observingResults -= tableId to source
    }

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

    override fun refuses(source: String, tableId: Uuid?, entity: Entity): Boolean {
        if (tableId == null) return false
        synchronized(this) { observing[tableId to source] }?.invoke(entity)
        val onRefused = synchronized(this) { failing[tableId to source] } ?: return false
        onRefused()
        return true
    }

    override fun spawnCompleted(source: String, tableId: Uuid?, entity: Entity, spawned: Boolean) {
        if (tableId == null) return
        synchronized(this) { observingResults[tableId to source] }?.invoke(entity, spawned)
    }
}
