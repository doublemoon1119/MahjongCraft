package com.doublemoon1119.mahjongcraft.format.protocol.snapshot

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.toSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 排除來源在真正的網路格式往返後保留，不能掛在不存在的成員上。 */
class RoomSnapshotIdentityTest {
    /** 保留成員編號與來源 UUID 的不同語意，並在解碼後拒絕未授權的身分對照。 */
    @Test
    fun `excluded identities survive serialization and reject invalid ownership`() {
        val registries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos)
        val json = NetworkJson(registries)
        val host = Uuid.random()
        // 含英文字母，轉大寫後必定是另一種寫法。
        val member = Uuid.parse("0f8e9d7c-6b5a-4c3d-8e2f-1a0b9c8d7e6f")
        val identity = RoomParticipantIdentity("test:entity", Uuid.random())
        val snapshot = Room(
            id = Uuid.random(),
            hostId = host,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(host),
            admission = RoomAdmissionState(excludedParticipants = mapOf(identity to member)),
        ).toSnapshot(host)
        val dto = snapshot.toDto(registries)
        val restored = json.decodeFromString(RoomSnapshotDto.serializer(), json.encodeToString(RoomSnapshotDto.serializer(), dto))
        assertEquals(snapshot, restored.toDomain(registries))
        assertEquals(identity.subjectId.toString(), restored.excludedParticipantIdentities.getValue(member.toString()).subjectId)
        assertFailsWith<IllegalArgumentException> { restored.copy(isHost = false).toDomain(registries) }
        assertFailsWith<IllegalArgumentException> { restored.copy(excludedPlayerIds = emptyList()).toDomain(registries) }
        val invalid = mapOf(member.toString() to RoomParticipantIdentityDto("not namespaced", identity.subjectId.toString()))
        assertFailsWith<IllegalArgumentException> { restored.copy(excludedParticipantIdentities = invalid).toDomain(registries) }
        val aliased = mapOf(member.toString().uppercase() to restored.excludedParticipantIdentities.getValue(member.toString()))
        assertFailsWith<IllegalArgumentException> { restored.copy(excludedParticipantIdentities = aliased).toDomain(registries) }
    }
}
