package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MalformedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadataCodec
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/**
 * 世界資料讀取路徑上的升級：用假的兩版升級鏈確認升級步驟接在真正的讀取路徑上。
 *
 * 假的第 1 版把某個欄位改名，第 2 版是目前的寫法，升級步驟把名稱改回來。
 */
class SavedDataMigrationTest {
    /** 舊版外層 NBT 先經過升級步驟，再讀牌局區段。 */
    @Test
    fun `an older wrapper runs its step before its fields are read`() {
        val saved = savedWith(room).apply {
            putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1)
            rename(from = MahjongAuthoritativeSavedData.NBT_KEY_STATE, to = OLD_STATE_KEY)
        }
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 2,
            steps = mapOf(1 to { nbt -> nbt.apply { rename(from = OLD_STATE_KEY, to = MahjongAuthoritativeSavedData.NBT_KEY_STATE) } }),
        )

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), migrations, AiCharacterMetadataCodec())

        assertEquals(snapshot(room), restored.snapshot)
        assertNull(restored.characterDataFailure)
    }

    /** 較新版本的外層 NBT 被拒絕，不讀任何欄位。 */
    @Test
    fun `a newer wrapper is refused`() {
        val saved = CompoundTag().apply { putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, MahjongAuthoritativeSavedData.FORMAT_VERSION + 1) }

        val failure = assertFailsWith<UnsupportedPersistenceSchemaVersionException> {
            MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry())
        }

        assertEquals("authoritative saved data", failure.formatName)
    }

    /** 沒有外層版本的 NBT 不當成任何版本讀取。 */
    @Test
    fun `a wrapper without a version is refused`() {
        val saved = savedWith(room).apply { remove(MahjongAuthoritativeSavedData.NBT_KEY_VERSION) }

        assertFailsWith<IllegalArgumentException> { MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry()) }
    }

    /** 舊版角色區段先經過角色區段自己的升級步驟。 */
    @Test
    fun `an older character section runs its own step`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters - "selections" + (OLD_SELECTIONS_KEY to characters.getValue("selections"))) }
        }
        val characterCodec = AiCharacterMetadataCodec(
            migrations = ConsecutiveMigrations(
                formatName = "AI character metadata",
                currentVersion = 2,
                steps = mapOf(
                    pair = 1 to { characters: JsonObject ->
                        JsonObject(characters - OLD_SELECTIONS_KEY + ("selections" to characters.getValue(OLD_SELECTIONS_KEY)))
                    },
                ),
            ),
        )

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), MahjongAuthoritativeSavedData.builtInMigrations(), characterCodec)

        assertNull(restored.characterDataFailure)
        assertEquals(snapshot(room), restored.snapshot)
    }

    /** 較新版本的角色區段只隔離角色資料：牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `a newer character section keeps the match and its raw bytes`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters + ("formatVersion" to JsonPrimitive(AiCharacterMetadataCodec.FORMAT_VERSION + 1))) }
        }
        val original = saved.getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry())

        assertIs<UnsupportedPersistenceSchemaVersionException>(restored.characterDataFailure)
        assertEquals(snapshot(room), restored.snapshot)
        assertContentEquals(original, restored.writeData(CompoundTag()).getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
    }

    /** 舊版身分索引先經過升級步驟再讀名稱。 */
    @Test
    fun `an older identity index runs its step`() {
        val playerId = UUID.fromString("00000000-0000-0000-0000-000000000003")
        val saved = MahjongPlayerIdentitySavedData.create().apply { remember(playerId, "Steve") }.writeData(CompoundTag()).apply {
            putInt(IDENTITY_VERSION_KEY, 1)
            rename(from = IDENTITY_ENTRIES_KEY, to = OLD_IDENTITY_ENTRIES_KEY)
        }
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "player identity index",
            currentVersion = 2,
            steps = mapOf(1 to { nbt -> nbt.apply { rename(from = OLD_IDENTITY_ENTRIES_KEY, to = IDENTITY_ENTRIES_KEY) } }),
        )

        assertEquals("Steve", MahjongPlayerIdentitySavedData.fromNbt(saved, migrations).nameOf(playerId))
        assertEquals(1, saved.getInt(IDENTITY_VERSION_KEY))
    }

    /** 升級鏈中間缺一步的身分索引不讀取，當成空索引。 */
    @Test
    fun `an identity index with a gap in its chain is ignored`() {
        val saved = MahjongPlayerIdentitySavedData.create().apply { remember(UUID.randomUUID(), "Steve") }.writeData(CompoundTag()).apply {
            putInt(IDENTITY_VERSION_KEY, 1)
        }
        val migrations = ConsecutiveMigrations<CompoundTag>(formatName = "player identity index", currentVersion = 3, steps = mapOf(2 to { it }))

        assertEquals(emptyMap(), MahjongPlayerIdentitySavedData.fromNbt(saved, migrations).snapshot())
    }

    /** 外層 NBT 從第 1 版經過兩步升級，每一步只執行一次；傳入的 NBT 不被改動。 */
    @Test
    fun `an older wrapper runs every step once without touching its input`() {
        val trace = mutableListOf<Int>()
        val saved = savedWith(room).apply {
            putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1)
            rename(from = MahjongAuthoritativeSavedData.NBT_KEY_STATE, to = OLDEST_STATE_KEY)
        }
        val before = saved.copy()
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 3,
            steps = mapOf(
                1 to { nbt -> nbt.apply { rename(from = OLDEST_STATE_KEY, to = OLD_STATE_KEY) }.also { trace += 1 } },
                2 to { nbt -> nbt.apply { rename(from = OLD_STATE_KEY, to = MahjongAuthoritativeSavedData.NBT_KEY_STATE) }.also { trace += 2 } },
            ),
        )

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), migrations, AiCharacterMetadataCodec())

        assertEquals(snapshot(room), restored.snapshot)
        assertEquals(listOf(1, 2), trace)
        assertEquals(before, saved)
    }

    /** 外層 NBT 後面的升級步驟失敗時，讀取以那個錯誤結束，傳入的 NBT 不被改動。 */
    @Test
    fun `a failing wrapper step stops the load and leaves its input`() {
        val saved = savedWith(room).apply { putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1) }
        val before = saved.copy()
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 3,
            steps = mapOf(
                1 to { nbt -> nbt.apply { remove(MahjongAuthoritativeSavedData.NBT_KEY_STATE) } },
                2 to { _ -> throw StepFailure() },
            ),
        )

        assertFailsWith<StepFailure> { MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), migrations, AiCharacterMetadataCodec()) }
        assertEquals(before, saved)
    }

    /** 外層版本不是整數標籤時不當成任何版本讀取。 */
    @Test
    fun `a wrapper whose version is not an int tag is refused`() {
        val saved = savedWith(room).apply { putShort(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, MahjongAuthoritativeSavedData.FORMAT_VERSION.toShort()) }

        assertFailsWith<IllegalArgumentException> { MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry()) }
    }

    /** 角色區段的版本加了引號時只隔離角色資料：牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `a character section with a quoted version keeps the match and its raw bytes`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters + ("formatVersion" to JsonPrimitive(AiCharacterMetadataCodec.FORMAT_VERSION.toString()))) }
        }
        val original = saved.getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry())

        val failure = assertIs<MalformedPersistenceSchemaVersionException>(restored.characterDataFailure)
        assertEquals("AI character metadata", failure.formatName)
        assertEquals(snapshot(room), restored.snapshot)
        assertContentEquals(original, restored.writeData(CompoundTag()).getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
    }

    /** 角色區段第一步成功、第二步失敗時只隔離角色資料：失敗原因保留，牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `a failing later character step keeps the match and its raw bytes`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters + ("formatVersion" to JsonPrimitive(1))) }
        }
        val original = saved.getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)
        val trace = mutableListOf<Int>()
        val characterCodec = AiCharacterMetadataCodec(
            migrations = ConsecutiveMigrations(
                formatName = "AI character metadata",
                currentVersion = 3,
                steps = mapOf(
                    1 to { characters: JsonObject -> JsonObject(characters - "selections").also { trace += 1 } },
                    2 to { _: JsonObject -> throw StepFailure() },
                ),
            ),
        )

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), MahjongAuthoritativeSavedData.builtInMigrations(), characterCodec)

        assertIs<StepFailure>(restored.characterDataFailure)
        assertEquals(listOf(1), trace)
        assertEquals(snapshot(room), restored.snapshot)
        assertContentEquals(original, restored.writeData(CompoundTag()).getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
    }

    /** 身分索引從第 1 版經過兩步升級，每一步只執行一次；已是目前版本時不執行任何一步。傳入的 NBT 都不被改動。 */
    @Test
    fun `an identity index runs every missing step once without touching its input`() {
        val playerId = UUID.fromString("00000000-0000-0000-0000-000000000003")
        val current = MahjongPlayerIdentitySavedData.create().apply { remember(playerId, "Steve") }.writeData(CompoundTag()).apply {
            putInt(IDENTITY_VERSION_KEY, 3)
        }
        val oldest = current.copy().apply {
            putInt(IDENTITY_VERSION_KEY, 1)
            rename(from = IDENTITY_ENTRIES_KEY, to = OLDEST_IDENTITY_ENTRIES_KEY)
        }
        val before = oldest.copy()
        val trace = mutableListOf<Int>()
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "player identity index",
            currentVersion = 3,
            steps = mapOf(
                1 to { nbt -> nbt.apply { rename(from = OLDEST_IDENTITY_ENTRIES_KEY, to = OLD_IDENTITY_ENTRIES_KEY) }.also { trace += 1 } },
                2 to { nbt -> nbt.apply { rename(from = OLD_IDENTITY_ENTRIES_KEY, to = IDENTITY_ENTRIES_KEY) }.also { trace += 2 } },
            ),
        )

        assertEquals(mapOf(playerId to "Steve"), MahjongPlayerIdentitySavedData.fromNbt(oldest, migrations).snapshot())
        assertEquals(listOf(1, 2), trace)
        assertEquals(before, oldest)
        assertEquals(mapOf(playerId to "Steve"), MahjongPlayerIdentitySavedData.fromNbt(current, migrations).snapshot())
        assertEquals(listOf(1, 2), trace)
    }

    /** 身分索引的升級步驟改了內容後失敗時，當成空索引，傳入的 NBT 不被改動。 */
    @Test
    fun `a failing identity step leaves an empty index and its input`() {
        val saved = MahjongPlayerIdentitySavedData.create().apply { remember(UUID.randomUUID(), "Steve") }.writeData(CompoundTag()).apply {
            putInt(IDENTITY_VERSION_KEY, 1)
        }
        val before = saved.copy()
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "player identity index",
            currentVersion = 2,
            steps = mapOf(
                pair = 1 to { nbt ->
                    nbt.getList(IDENTITY_ENTRIES_KEY, Tag.TAG_COMPOUND.toInt()).getCompound(0).putString("Name", "Alex")
                    throw StepFailure()
                },
            ),
        )

        val restored = MahjongPlayerIdentitySavedData.fromNbt(saved, migrations)

        assertEquals(emptyMap(), restored.snapshot())
        assertFalse(restored.isDirty)
        assertEquals(before, saved)
    }

    /** 權威牌局 codec。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 固定 ID 的等待中房間。 */
    private val room = Room(id = ROOM_ID, hostId = HOST_ID, gameConfig = GameConfig(RiichiRuleConfig()))

    /**
     * 建立只含一個房間的權威狀態。
     *
     * @param room 房間。
     * @return 權威狀態。
     */
    private fun snapshot(room: Room): AuthoritativeStateSnapshot = AuthoritativeStateSnapshot(rooms = mapOf(room.id to room))

    /**
     * 以目前格式寫出只含一個房間的世界資料。
     *
     * @param room 房間。
     * @return 目前版本的世界資料 NBT。
     */
    private fun savedWith(room: Room): CompoundTag = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply {
        update(snapshot(room))
    }.writeData(CompoundTag())

    /**
     * 把 NBT 欄位改名，保留其他欄位。
     *
     * @param from 原本的欄位名稱。
     * @param to 新的欄位名稱。
     */
    private fun CompoundTag.rename(from: String, to: String) {
        put(to, checkNotNull(get(from)))
        remove(from)
    }

    /**
     * 改寫角色區段的 JSON。
     *
     * @param edit 改寫角色區段 JSON 的函式。
     */
    private fun CompoundTag.editCharacters(edit: (JsonObject) -> JsonObject) {
        check(contains(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS, Tag.TAG_BYTE_ARRAY.toInt()))
        val characters = Json.parseToJsonElement(getByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS).decodeToString()).jsonObject
        putByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS, edit(characters).toString().encodeToByteArray())
    }

    /** 測試中升級步驟丟出的錯誤。 */
    private class StepFailure : RuntimeException("step failed")

    /** 測試用的欄位名稱與 ID。 */
    private companion object {
        /** 假的舊版中牌局區段的欄位名稱。 */
        const val OLD_STATE_KEY = "match_state"

        /** 假的更舊版本中牌局區段的欄位名稱。 */
        const val OLDEST_STATE_KEY = "state_v1"

        /** 假的更舊版本中身分索引項目的欄位名稱。 */
        const val OLDEST_IDENTITY_ENTRIES_KEY = "NamesV1"

        /** 假的舊版中角色選擇的欄位名稱。 */
        const val OLD_SELECTIONS_KEY = "picks"

        /** 身分索引的版本欄位名稱。 */
        const val IDENTITY_VERSION_KEY = "Version"

        /** 身分索引的項目欄位名稱。 */
        const val IDENTITY_ENTRIES_KEY = "Entries"

        /** 假的舊版中身分索引項目的欄位名稱。 */
        const val OLD_IDENTITY_ENTRIES_KEY = "Names"

        /** 測試房間的 ID。 */
        val ROOM_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 測試房間房主的 ID。 */
        val HOST_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")
    }
}
