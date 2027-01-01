package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeSavePublication
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceDtoRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterParticipantCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readByteArray
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readCompressedNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.tagKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.Tag
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 Minecraft NBT adapter 以位元組陣列保存 codec JSON，並維持每個世界各自的 snapshot。 */
class MahjongAuthoritativeSavedDataTest {
    /** 使用所有內建 mapper 的待測 codec。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 前次擷取結束前已離座者，等待結束後必須拒絕，不執行加入操作。 */
    @Test
    fun `capture scope revalidates after waiting before any admission action`() = runTest {
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        val room = createRoom()
        val capture = AiCharacterParticipantCapture(room.admission.instanceId, Uuid.random(), RoomParticipantIdentity("example:actors", Uuid.random()), AiCharacterSnapshot(BuiltInAiCharacters.TILE_MASCOT_ID, BuiltInAiCharacters.TILE_MASCOT))
        val release = CompletableDeferred<Unit>()
        var seated = true
        var applied = false
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            state.withParticipants(listOf(capture), { true }, { error("Holder must enter") }) { release.await() }
        }
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            state.withParticipants(listOf(capture), { seated }, { false }) {
                applied = true
                true
            }
        }
        seated = false
        release.complete(Unit)
        holder.join()
        assertFalse(waiting.await())
        assertFalse(applied)
    }

    /** 存檔程式寫出的 NBT 少了牌局區段或區段型別不對時不得偽裝成新世界，空狀態只能由 create 建立。 */
    @Test
    fun `missing payload is rejected instead of creating empty state`() {
        val room = createRoom()
        val saved = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply {
            update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        }.writeData(CompoundTag())
        val text = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_STATE).decodeToString()
        val damaged = listOf<Pair<String, CompoundTag.() -> Unit>>(
            "missing" to { remove(MahjongAuthoritativeSavedData.NBT_KEY_STATE) },
            "text" to { putString(MahjongAuthoritativeSavedData.NBT_KEY_STATE, text) },
            "nested" to { put(MahjongAuthoritativeSavedData.NBT_KEY_STATE, CompoundTag()) },
        )

        assertEquals(mapOf(room.id to room), MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry()).snapshot.rooms)
        damaged.forEach { (description, damage) ->
            val failure = assertFailsWith<IllegalArgumentException>(description) {
                MahjongAuthoritativeSavedData.fromNbt(saved.copy().apply(damage), codec, testCharacterRegistry())
            }
            assertEquals("Authoritative saved state is missing its byte array payload", failure.message, description)
        }
        val created = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        assertEquals(AuthoritativeStateSnapshot(), created.snapshot)
        assertFalse(created.isDirty)
    }

    /** 驗證更新 snapshot 會 mark dirty，並完整通過 NBT round-trip。 */
    @Test
    fun `updated snapshot round-trips through NBT`() {
        val room = createRoom()
        val expected = AuthoritativeStateSnapshot(rooms = mapOf(room.id to room))
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())

        state.update(expected)
        val restored = MahjongAuthoritativeSavedData.fromNbt(state.writeData(CompoundTag()), codec, testCharacterRegistry())

        assertTrue(state.isDirty)
        assertEquals(expected, restored.snapshot)
    }

    /** 關閉之後的牌局更新與等待角色刷新都不生效，世界保存寫出關閉當下的內容。 */
    @Test
    fun `a closed container saves the content it had when it closed`() {
        val room = createRoom()
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        state.update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        val frozen = state.writeData(CompoundTag())

        state.close()
        state.update(AuthoritativeStateSnapshot())
        val capture = AiCharacterParticipantCapture(room.admission.instanceId, Uuid.random(), RoomParticipantIdentity("example:actors", Uuid.random()), AiCharacterSnapshot(BuiltInAiCharacters.TILE_MASCOT_ID, BuiltInAiCharacters.TILE_MASCOT))

        assertFalse(state.refreshParticipant(AuthoritativeStateSnapshot(), capture) { publish -> publish() })
        assertEquals(frozen, state.writeData(CompoundTag()))
        assertEquals(mapOf(room.id to room), state.snapshot.rooms)
    }

    /** 準備之後才凍結：發布回報凍結，容器內容不變。 */
    @Test
    fun `a save prepared before close publishes as frozen`() {
        val room = createRoom()
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        val prepared = state.saveTarget().prepare(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))

        state.close()

        assertEquals(AuthoritativeSavePublication.FROZEN, prepared.publish())
        assertEquals(AuthoritativeStateSnapshot(), state.snapshot)
        assertFalse(state.isDirty)
    }

    /** 準備好的存檔只在發布時寫入並標記待保存。 */
    @Test
    fun `a prepared save writes only when published`() {
        val room = createRoom()
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        val prepared = state.saveTarget().prepare(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))

        assertEquals(AuthoritativeStateSnapshot(), state.snapshot)
        assertFalse(state.isDirty)
        assertEquals(AuthoritativeSavePublication.PUBLISHED, prepared.publish())
        assertEquals(mapOf(room.id to room), state.snapshot.rooms)
        assertTrue(state.isDirty)
    }

    /** 發布許可已撤銷時，等待角色刷新不寫入，容器不變。 */
    @Test
    fun `a waiting character refresh without a permit leaves the container unchanged`() {
        val room = createRoom()
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        state.update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        val before = state.writeData(CompoundTag())
        val capture = AiCharacterParticipantCapture(room.admission.instanceId, Uuid.random(), RoomParticipantIdentity("example:actors", Uuid.random()), AiCharacterSnapshot(BuiltInAiCharacters.TILE_MASCOT_ID, BuiltInAiCharacters.TILE_MASCOT))

        assertFalse(state.refreshParticipant(state.snapshot, capture) { null })
        assertEquals(before, state.writeData(CompoundTag()))
    }

    /** 驗證兩個 NBT 容器各自還原自己的世界狀態，不共享 adapter 記憶體。 */
    @Test
    fun `separate NBT containers retain separate world states`() {
        val room = createRoom()
        val first = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply {
            update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        }
        val second = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())

        val restoredFirst = MahjongAuthoritativeSavedData.fromNbt(first.writeData(CompoundTag()), codec, testCharacterRegistry())
        val restoredSecond = MahjongAuthoritativeSavedData.fromNbt(second.writeData(CompoundTag()), codec, testCharacterRegistry())

        assertEquals(setOf(room.id), restoredFirst.snapshot.rooms.keys)
        assertTrue(restoredSecond.snapshot.rooms.isEmpty())
    }

    /** 驗證超過 NBT 字串上限的狀態經原版壓縮寫入與讀回後完全一致。 */
    @Test
    fun `state larger than NBT string limit round-trips through compressed NBT`() {
        val rooms = List(LARGE_ROOM_COUNT) { createRoom() }.associateBy { it.id }
        val expected = AuthoritativeStateSnapshot(rooms = rooms)
        val state = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply { update(expected) }
        assertTrue(codec.encode(rooms.values, emptyList()).encodeToByteArray().size > NBT_STRING_LIMIT_BYTES)

        val output = ByteArrayOutputStream()
        NbtIo.writeCompressed(state.writeData(CompoundTag()), output)
        val nbt = readCompressedNbt(ByteArrayInputStream(output.toByteArray()))
        val restored = MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry())

        assertEquals(expected, restored.snapshot)
    }

    /** 驗證狀態以位元組陣列欄位寫入。 */
    @Test
    fun `state is written as a byte array`() {
        val nbt = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).writeData(CompoundTag())

        assertEquals(setOf(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, MahjongAuthoritativeSavedData.NBT_KEY_STATE, MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS), nbt.tagKeys)
        assertEquals(MahjongAuthoritativeSavedData.FORMAT_VERSION, nbt.readInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION))
        assertTrue(nbt.hasTag(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS, Tag.TAG_BYTE_ARRAY))
        assertTrue(nbt.hasTag(MahjongAuthoritativeSavedData.NBT_KEY_STATE, Tag.TAG_BYTE_ARRAY))
    }

    /** 驗證損壞 JSON 不會被當成空存檔而靜默接受。 */
    @Test
    fun `malformed payload fails loading`() {
        val nbt = versionedNbt().apply { putByteArray(MahjongAuthoritativeSavedData.NBT_KEY_STATE, "{not-json".encodeToByteArray()) }

        assertFailsWith<SerializationException> {
            MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry())
        }
    }

    /** 驗證 NBT 內較新的未知 schema 不會被 adapter 當成空狀態。 */
    @Test
    fun `newer schema fails through NBT adapter`() {
        val encoded = codec.encode(emptyList(), emptyList())
        val envelope = Json.decodeFromString(PersistenceEnvelopeDto.serializer(), encoded)
            .copy(schemaVersion = Int.MAX_VALUE)
        val nbt = versionedNbt().apply {
            putByteArray(
                MahjongAuthoritativeSavedData.NBT_KEY_STATE,
                Json.encodeToString(PersistenceEnvelopeDto.serializer(), envelope).encodeToByteArray(),
            )
        }

        assertFailsWith<UnsupportedPersistenceSchemaVersionException> {
            MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry())
        }
    }

    /** 驗證恢復端缺少規則 mapper 時，NBT adapter 會保留 codec 的明確失敗。 */
    @Test
    fun `missing persistence mapper fails through NBT adapter`() {
        val room = createRoom()
        val encoded = codec.encode(listOf(room), emptyList())
        val registriesWithoutRules = bundledPersistenceRegistries().copy(
            ruleConfigs = PersistenceDtoRegistry<MahjongRuleConfig> { error("No rule config mapper is registered in this test") },
        )
        val codecWithoutRules = AuthoritativeStatePersistenceCodec(
            registries = registriesWithoutRules,
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val nbt = versionedNbt().apply { putByteArray(MahjongAuthoritativeSavedData.NBT_KEY_STATE, encoded.encodeToByteArray()) }

        val failure = assertFailsWith<UnregisteredPersistenceTypeException> {
            MahjongAuthoritativeSavedData.fromNbt(nbt, codecWithoutRules, testCharacterRegistry())
        }
        assertEquals(bundledPersistenceRegistries().ruleConfigs.encode(room.gameConfig.ruleConfig).typeKey, failure.typeKey)
    }

    /**
     * 建立含有隨機房間與房主識別碼的等待階段 Room。
     *
     * @return 可供持久化測試使用的 Room。
     */
    private fun createRoom(): Room {
        val hostId = Uuid.random()
        return Room(
            id = Uuid.random(),
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId),
        )
    }

    /** 測試共用的固定值。 */
    private companion object {
        /** 原版 NBT 字串可保存的最大 UTF-8 位元組數。 */
        const val NBT_STRING_LIMIT_BYTES: Int = 65_535

        /** 讓編碼結果超過 NBT 字串上限的房間數。 */
        const val LARGE_ROOM_COUNT: Int = 500
    }

    /**
     * 建立只有目前外層格式版本的 NBT，讓測試直接檢查之後的欄位。
     *
     * @return 帶目前外層格式版本的空 NBT。
     */
    private fun versionedNbt(): CompoundTag = CompoundTag().apply {
        putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, MahjongAuthoritativeSavedData.FORMAT_VERSION)
    }
}
