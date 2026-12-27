package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 排除名單在指令中的名稱：每位參與者都有不同、可以輸入的文字。 */
class ExcludedParticipantCandidateTest {
    /** 真人使用已知的名稱；查不到、重複，或與保留文字相同時使用成員編號。 */
    @Test
    fun `players are named unless the name is unusable`() {
        val names = mapOf(id(1) to "Alice", id(2) to null, id(3) to "Alice", id(4) to "all")
        val excluded = names.keys.associateBy(RoomParticipantIdentity::player)

        val candidates = excludedParticipantCandidates(excluded, playerName = names::get, characters = emptyMap(), reservedTokens = setOf("all"))

        assertEquals(listOf("Alice", id(2).toString(), id(3).toString(), id(4).toString()), candidates.map { it.token })
        assertEquals(listOf("Alice", id(2).toString(), "Alice", "all"), candidates.map { it.name })
        assertEquals(names.keys.toList(), candidates.map { it.previousPlayerId })
    }

    /** AI 以成員編號的前八碼指定，前面的項目解除之後不變；名稱取自角色描述，不查真人名稱。前八碼重複時使用完整編號。 */
    @Test
    fun `AI participants keep their token when the list changes`() {
        val first = Uuid.parse("aaaaaaaa-0000-4000-8000-000000000001")
        val second = Uuid.parse("bbbbbbbb-0000-4000-8000-000000000002")
        val sameStart = Uuid.parse("bbbbbbbb-0000-4000-8000-000000000003")
        val excluded = listOf(first, second, sameStart).associateBy { RoomParticipantIdentity("test:npc", it) }
        val characters = mapOf(first to AiCharacterSnapshot(characterId = "test:maid", definition = null, displayName = "Maid"))
        fun candidates(list: Map<RoomParticipantIdentity, Uuid>) = excludedParticipantCandidates(list, playerName = { "Alice" }, characters = characters, reservedTokens = setOf("all"))

        val all = candidates(excluded)

        assertEquals(listOf("ai_aaaaaaaa", "ai_bbbbbbbb", sameStart.toString()), all.map { it.token })
        assertEquals(listOf("Maid", "ai_bbbbbbbb", sameStart.toString()), all.map { it.name })
        assertEquals("ai_bbbbbbbb", candidates(excluded.filterValues { it != first }).first().token)
    }

    /**
     * 測試用的識別碼。
     *
     * @param value 識別碼的數值。
     * @return 識別碼。
     */
    private fun id(value: Long): Uuid = Uuid.fromLongs(0, value)
}
