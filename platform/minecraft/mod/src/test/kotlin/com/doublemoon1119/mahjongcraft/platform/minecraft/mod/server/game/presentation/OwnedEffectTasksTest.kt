package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 以擁有者加目標去重的效果任務。 */
class OwnedEffectTasksTest {
    private val finished = mutableListOf<String>()
    private val tasks = OwnedEffectTasks<String>(finished::add)
    private val table = Uuid.random()
    private val target = Uuid.random()
    private val oldMatch = Uuid.random()
    private val newMatch = Uuid.random()

    /** 同一場同一個目標只加入一次；別場的同一個目標各自加入。 */
    @Test
    fun `tasks are deduplicated per match and target`() {
        assertTrue(tasks.add(OwnedEffectTasks.Key(table, oldMatch, target), "old"))
        assertFalse(tasks.add(OwnedEffectTasks.Key(table, oldMatch, target), "duplicate"))
        assertTrue(tasks.add(OwnedEffectTasks.Key(table, newMatch, target), "new"))
    }

    /** 只取消一場時，另一場的任務留著，完成回呼只呼叫被取消的那一筆，而且只一次。 */
    @Test
    fun `finishing one match leaves the other match's tasks`() {
        tasks.add(OwnedEffectTasks.Key(table, oldMatch, target), "old")
        tasks.add(OwnedEffectTasks.Key(table, newMatch, target), "new")

        tasks.finishWhere { key, _ -> key.matchId == oldMatch }
        tasks.finishWhere { key, _ -> key.matchId == oldMatch }

        assertEquals(listOf("old"), finished)
        assertFalse(tasks.isEmpty())
        tasks.finishWhere { _, _ -> true }
        assertEquals(listOf("old", "new"), finished)
        assertTrue(tasks.isEmpty())
    }

    /** 不收尾地移除只移除鍵上仍是那個任務的；之後同一個鍵可以再加入。 */
    @Test
    fun `removing without finishing frees the key`() {
        val key = OwnedEffectTasks.Key(table, oldMatch, target)
        tasks.add(key, "first")

        tasks.remove(key, "other")
        assertFalse(tasks.add(key, "again"))
        tasks.remove(key, "first")

        assertTrue(tasks.add(key, "again"))
        assertEquals(emptyList(), finished)
    }
}
