package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 以擁有者（桌子與場次）加目標去重的效果任務，見 [WinCelebrationEffectScheduler]。
 *
 * - 同一個鍵已有任務時不加入。
 * - 收尾時先移出，再呼叫 [finish]；每個任務只收尾一次，回呼只作用於被收尾的那一筆。
 *
 * @param T 任務型別。
 * @property finish 收尾一個任務。
 */
internal class OwnedEffectTasks<T : Any>(private val finish: (T) -> Unit) {
    /** 依鍵索引的任務。 */
    private val tasks = ConcurrentHashMap<Key, T>()

    /**
     * 加入任務。
     *
     * @param key 去重鍵。
     * @param task 任務。
     * @return 加入時為 true；同一個鍵已有任務時為 false。
     */
    fun add(key: Key, task: T): Boolean = tasks.putIfAbsent(key, task) == null

    /**
     * 不收尾地移除剛加入的任務，例如生成失敗時。
     *
     * @param key 去重鍵。
     * @param task 任務。只有鍵上仍是這個任務時才移除。
     */
    fun remove(key: Key, task: T) {
        tasks.remove(key, task)
    }

    /** 是否沒有任務。 */
    fun isEmpty(): Boolean = tasks.isEmpty()

    /**
     * 收尾符合條件的任務。
     *
     * @param matches 任務是否要收尾。
     */
    fun finishWhere(matches: (Key, T) -> Boolean) {
        val iterator = tasks.entries.iterator()
        while (iterator.hasNext()) {
            val (key, task) = iterator.next()
            if (!matches(key, task)) continue
            iterator.remove()
            finish(task)
        }
    }

    /**
     * 任務的擁有者與目標。
     *
     * @property tableId 觸發效果的桌子。
     * @property matchId 效果所屬的場次。
     * @property targetEntityId 效果跟隨的實體 UUID。
     */
    data class Key(val tableId: Uuid, val matchId: Uuid, val targetEntityId: Uuid)
}
