package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.core.UnregisteredPersistenceTypeException
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.MalformedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadataCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.migrateNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.compoundAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readByteArray
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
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
        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), MahjongAuthoritativeSavedData.builtInMigrations(), renamedSelectionsCodec())

        assertNull(restored.characterDataFailure)
        assertEquals(snapshot(room), restored.snapshot)
    }

    /** 較新版本的角色區段只隔離角色資料：牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `a newer character section keeps the match and its raw bytes`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters + ("formatVersion" to JsonPrimitive(AiCharacterMetadataCodec.FORMAT_VERSION + 1))) }
        }
        val original = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry())

        assertIs<UnsupportedPersistenceSchemaVersionException>(restored.characterDataFailure)
        assertEquals(snapshot(room), restored.snapshot)
        assertContentEquals(original, restored.writeData(CompoundTag()).readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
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
        assertEquals(1, saved.readInt(IDENTITY_VERSION_KEY))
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
        val original = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)

        val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry())

        val failure = assertIs<MalformedPersistenceSchemaVersionException>(restored.characterDataFailure)
        assertEquals("AI character metadata", failure.formatName)
        assertEquals(snapshot(room), restored.snapshot)
        assertContentEquals(original, restored.writeData(CompoundTag()).readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
    }

    /** 角色區段第一步成功、第二步失敗時只隔離角色資料：失敗原因保留，牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `a failing later character step keeps the match and its raw bytes`() {
        val saved = savedWith(room).apply {
            editCharacters { characters -> JsonObject(characters + ("formatVersion" to JsonPrimitive(1))) }
        }
        val original = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)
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
        assertContentEquals(original, restored.writeData(CompoundTag()).readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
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
                    nbt.readList(IDENTITY_ENTRIES_KEY, Tag.TAG_COMPOUND).compoundAt(0).putString("Name", "Alex")
                    throw StepFailure()
                },
            ),
        )

        val restored = MahjongPlayerIdentitySavedData.fromNbt(saved, migrations)

        assertEquals(emptyMap(), restored.snapshot())
        assertFalse(restored.isDirty)
        assertEquals(before, saved)
    }

    /** 外層與角色區段都升級之後，角色選擇與對局都還在；再存檔寫出目前版本，之後讀取不需要升級，內容相同。 */
    @Test
    fun `upgraded data keeps its characters and saves in the current format`() {
        val saved = savedWith(roomWithAi).apply {
            putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1)
            rename(from = MahjongAuthoritativeSavedData.NBT_KEY_STATE, to = OLD_STATE_KEY)
            editCharacters { characters -> JsonObject(characters - "selections" + (OLD_SELECTIONS_KEY to characters.getValue("selections"))) }
        }
        val wrapperMigrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 2,
            steps = mapOf(1 to { nbt -> nbt.apply { rename(from = OLD_STATE_KEY, to = MahjongAuthoritativeSavedData.NBT_KEY_STATE) } }),
        )

        val upgraded = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), wrapperMigrations, renamedSelectionsCodec())

        val selections = mapOf(roomWithAi.id to mapOf(AI_ID to BuiltInAiCharacters.TILE_MASCOT_ID))
        assertNull(upgraded.characterDataFailure)
        assertEquals(selections, upgraded.characterSnapshot().characters?.selections)

        val changed = roomWithAi.copy(readyPlayerIds = listOf(AI_ID))
        upgraded.update(snapshot(changed))
        val written = upgraded.writeData(CompoundTag())
        val reloaded = MahjongAuthoritativeSavedData.fromNbt(written, codec, testCharacterRegistry())

        assertTrue(upgraded.isDirty)
        assertEquals(MahjongAuthoritativeSavedData.FORMAT_VERSION, written.readInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION))
        assertFalse(written.contains(OLD_STATE_KEY))
        assertEquals(snapshot(changed), reloaded.snapshot)
        assertNull(reloaded.characterDataFailure)
        assertEquals(selections, reloaded.characterSnapshot().characters?.selections)
    }

    /** 角色資料因升級失敗被擱置後，對局照常更新、存檔與讀取；擱置的角色資料原樣留到讀得懂它的版本。 */
    @Test
    fun `set aside characters survive later match saves until they can be read`() {
        val saved = savedWith(roomWithAi)
        val original = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)
        val failingCodec = AiCharacterMetadataCodec(
            migrations = ConsecutiveMigrations(
                formatName = "AI character metadata",
                currentVersion = AiCharacterMetadataCodec.FORMAT_VERSION + 1,
                steps = mapOf(AiCharacterMetadataCodec.FORMAT_VERSION to { _: JsonObject -> throw StepFailure() }),
            ),
        )
        val setAside = MahjongAuthoritativeSavedData.fromNbt(
            nbt = saved,
            codec = codec,
            registry = testCharacterRegistry(),
            migrations = MahjongAuthoritativeSavedData.builtInMigrations(),
            characterCodec = failingCodec,
        )
        assertIs<StepFailure>(setAside.characterDataFailure)
        assertNull(setAside.characterSnapshot().characters)

        val changed = roomWithAi.copy(readyPlayerIds = listOf(AI_ID))
        assertTrue(setAside.update(snapshot(changed)))
        val written = setAside.writeData(CompoundTag())
        val readable = MahjongAuthoritativeSavedData.fromNbt(written, codec, testCharacterRegistry())

        assertContentEquals(original, written.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS))
        assertEquals(snapshot(changed), readable.snapshot)
        assertEquals(mapOf(roomWithAi.id to mapOf(AI_ID to BuiltInAiCharacters.TILE_MASCOT_ID)), readable.characterSnapshot().characters?.selections)
    }

    /** 讀取角色區段時被取消，取消照原樣往外丟，不當成角色資料損壞。 */
    @Test
    fun `cancellation while reading characters is not a character failure`() {
        val characterCodec = AiCharacterMetadataCodec(
            migrations = ConsecutiveMigrations(
                formatName = "AI character metadata",
                currentVersion = AiCharacterMetadataCodec.FORMAT_VERSION + 1,
                steps = mapOf(AiCharacterMetadataCodec.FORMAT_VERSION to { _: JsonObject -> throw CancellationException("stopping") }),
            ),
        )

        assertFailsWith<CancellationException> {
            MahjongAuthoritativeSavedData.fromNbt(
                nbt = savedWith(roomWithAi),
                codec = codec,
                registry = testCharacterRegistry(),
                migrations = MahjongAuthoritativeSavedData.builtInMigrations(),
                characterCodec = characterCodec,
            )
        }
    }

    /** 已是目前版本的 NBT 原樣回傳；升級後的是複本，版本欄位改成目前版本。 */
    @Test
    fun `nbt migration returns the current nbt itself and stamps an upgraded copy`() {
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "test data",
            currentVersion = 2,
            steps = mapOf(1 to { nbt -> nbt.apply { putString("name", "new") } }),
        )
        val current = CompoundTag().apply { putInt(IDENTITY_VERSION_KEY, 2) }
        val older = CompoundTag().apply { putInt(IDENTITY_VERSION_KEY, 1) }

        assertSame(current, migrations.migrateNbt(current, IDENTITY_VERSION_KEY))
        val upgraded = migrations.migrateNbt(older, IDENTITY_VERSION_KEY)

        assertEquals(2, upgraded.readInt(IDENTITY_VERSION_KEY))
        assertEquals("new", upgraded.readString("name"))
        assertEquals(CompoundTag().apply { putInt(IDENTITY_VERSION_KEY, 1) }, older)
    }

    /** 角色區段的版本讀不出有效值時，在任何一步之前拒絕，只隔離角色資料：牌局照常載入，角色區段原樣寫回。 */
    @Test
    fun `malformed character versions keep the match and the raw section`() {
        val characterCodec = AiCharacterMetadataCodec(
            migrations = ConsecutiveMigrations(
                formatName = "AI character metadata",
                currentVersion = 2,
                steps = mapOf(1 to { _: JsonObject -> throw AssertionError("No step may run") }),
            ),
        )
        val malformed = listOf(
            "missing" to null,
            "quoted" to JsonPrimitive("1"),
            "zero" to JsonPrimitive(0),
            "negative" to JsonPrimitive(-1),
            "fraction" to JsonPrimitive(1.5),
            "beyond Int" to JsonPrimitive(Long.MAX_VALUE),
            "null" to JsonNull,
            "object" to JsonObject(emptyMap()),
        )

        malformed.forEach { (description, version) ->
            val saved = savedWith(roomWithAi).apply {
                editCharacters { characters ->
                    JsonObject(if (version == null) characters - CHARACTER_VERSION_KEY else characters + (CHARACTER_VERSION_KEY to version))
                }
            }
            val original = saved.readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS)

            val restored = MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry(), MahjongAuthoritativeSavedData.builtInMigrations(), characterCodec)

            val failure = assertIs<PersistenceVersionException>(restored.characterDataFailure, description)
            assertEquals("AI character metadata", failure.formatName, description)
            assertNull(restored.characterSnapshot().characters, description)
            assertEquals(snapshot(roomWithAi), restored.snapshot, description)
            assertContentEquals(original, restored.writeData(CompoundTag()).readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS), description)
        }
    }

    /** 身分索引的版本不是正的整數標籤時，在任何一步之前拒絕，當成空索引；同一份內容帶有效版本時讀得到名稱。 */
    @Test
    fun `malformed identity versions leave an empty index`() {
        val playerId = UUID.fromString("00000000-0000-0000-0000-000000000003")
        val saved = MahjongPlayerIdentitySavedData.create().apply { remember(playerId, "Steve") }.writeData(CompoundTag())
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "player identity index",
            currentVersion = 2,
            steps = mapOf(1 to { _ -> throw AssertionError("No step may run") }),
        )
        val malformed = listOf<Pair<String, CompoundTag.() -> Unit>>(
            "missing" to { remove(IDENTITY_VERSION_KEY) },
            "text" to { putString(IDENTITY_VERSION_KEY, "2") },
            "short" to { putShort(IDENTITY_VERSION_KEY, 2) },
            "long" to { putLong(IDENTITY_VERSION_KEY, 2L) },
            "zero" to { putInt(IDENTITY_VERSION_KEY, 0) },
            "negative" to { putInt(IDENTITY_VERSION_KEY, -1) },
            "newer" to { putInt(IDENTITY_VERSION_KEY, 3) },
        )

        malformed.forEach { (description, damage) ->
            val restored = MahjongPlayerIdentitySavedData.fromNbt(saved.copy().apply(damage), migrations)

            assertEquals(emptyMap(), restored.snapshot(), description)
            assertFalse(restored.isDirty, description)
        }
        val valid = saved.copy().apply { putInt(IDENTITY_VERSION_KEY, 2) }
        assertEquals(mapOf(playerId to "Steve"), MahjongPlayerIdentitySavedData.fromNbt(valid, migrations).snapshot())
    }

    /**
     * 待寫歷史事件含未知型別或較新版本的規則設定時，世界照常載入：回報略過的事件並在最早的一筆標記缺口，讀得懂的事件與房間保留。
     * 房間本身的規則設定讀不懂時拒絕載入。
     */
    @Test
    fun `unreadable pending events are skipped while an unreadable room refuses the load`() {
        val riichiKey = registries.ruleConfigs.encode(RiichiRuleConfig()).typeKey
        val events = listOf(matchStarted(sequence = 1L), matchStarted(sequence = 2L), returnedToRoom(sequence = 3L))
        val recording = HistoryRecordingState(nextSequenceByMatchId = mapOf(MATCH_ID to 4L), pendingEvents = events)
        val saved = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply {
            update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room), historyRecordingState = recording))
        }.writeData(CompoundTag())
        val unknownType = { record: JsonObject -> JsonObject(record + ("typeKey" to JsonPrimitive(UNKNOWN_TYPE_KEY))) }
        val newerVersion = { record: JsonObject -> JsonObject(record + ("typeVersion" to JsonPrimitive(Int.MAX_VALUE))) }
        val skipped = mutableListOf<Triple<Uuid, Long?, Throwable>>()
        val reportingCodec = AuthoritativeStatePersistenceCodec(
            registries = registries,
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = { matchId, sequence, failure -> skipped += Triple(matchId, sequence, failure) },
        )

        val unreadableEvents = saved.copy().apply {
            editState { state ->
                val history = state.getValue("historyRecordingState").jsonObject
                val pending = history.getValue("pendingEvents").jsonArray
                val edited = listOf(pending[0].editTypedRecord(riichiKey, unknownType), pending[1].editTypedRecord(riichiKey, newerVersion), pending[2])
                JsonObject(state + ("historyRecordingState" to JsonObject(history + ("pendingEvents" to JsonArray(edited)))))
            }
        }
        val restored = MahjongAuthoritativeSavedData.fromNbt(unreadableEvents, reportingCodec, testCharacterRegistry())

        assertEquals(mapOf(room.id to room), restored.snapshot.rooms)
        assertEquals(listOf(events[2]), restored.snapshot.historyRecordingState.pendingEvents)
        assertEquals(mapOf(MATCH_ID to 1L), restored.snapshot.historyRecordingState.firstMissingSequenceByMatchId)
        assertEquals(listOf(MATCH_ID to 1L, MATCH_ID to 2L), skipped.map { it.first to it.second })
        assertEquals(UNKNOWN_TYPE_KEY, assertIs<UnregisteredPersistenceTypeException>(skipped[0].third).typeKey)
        assertIs<UnsupportedPersistenceSchemaVersionException>(skipped[1].third)

        skipped.clear()
        val unknownRoom = saved.copy().apply { editState { state -> JsonObject(state + ("rooms" to state.getValue("rooms").editTypedRecord(riichiKey, unknownType))) } }
        val newerRoom = saved.copy().apply { editState { state -> JsonObject(state + ("rooms" to state.getValue("rooms").editTypedRecord(riichiKey, newerVersion))) } }
        val unknownFailure = assertFailsWith<UnregisteredPersistenceTypeException> { MahjongAuthoritativeSavedData.fromNbt(unknownRoom, reportingCodec, testCharacterRegistry()) }
        assertEquals(UNKNOWN_TYPE_KEY, unknownFailure.typeKey)
        assertFailsWith<UnsupportedPersistenceSchemaVersionException> { MahjongAuthoritativeSavedData.fromNbt(newerRoom, reportingCodec, testCharacterRegistry()) }
        assertEquals(emptyList(), skipped)
    }

    /**
     * 建立含立直麻將規則設定的開場事件。
     *
     * @param sequence 事件序號。
     * @return 待寫歷史事件。
     */
    private fun matchStarted(sequence: Long): HistoryOutboxEvent {
        val player = MahjongPlayer(HOST_ID, 0, discardPile = RiichiDiscardPile(), seatWind = Wind.EAST)
        val table = TableState(
            id = ROOM_ID,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
            dealerPlayerId = player.id,
            turnPhase = TurnPhase.AwaitingDraw,
        )
        return returnedToRoom(sequence).copy(fact = HistoryFact.MatchStarted(tableState = table, flowConfig = GameFlowConfig(), aiPlayerStrategyKeys = emptyMap()))
    }

    /**
     * 建立不含任何擴充型別的事件。
     *
     * @param sequence 事件序號。
     * @return 待寫歷史事件。
     */
    private fun returnedToRoom(sequence: Long): HistoryOutboxEvent = HistoryOutboxEvent(
        matchId = MATCH_ID,
        venueId = ROOM_ID,
        roundNumber = 1,
        sequence = sequence,
        occurredAtEpochMillis = 123L,
        actorPlayerId = null,
        fact = HistoryFact.ReturnedToRoom,
    )

    /**
     * 改寫 JSON 中指定型別的紀錄，其他內容不變。必須剛好有一筆。
     *
     * @param typeKey 要改寫的紀錄型別。
     * @param edit 改寫紀錄的函式。
     * @return 改寫後的 JSON。
     */
    private fun JsonElement.editTypedRecord(typeKey: String, edit: (JsonObject) -> JsonObject): JsonElement {
        var edited = 0
        fun visit(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> if (element["typeKey"] == JsonPrimitive(typeKey)) edit(element).also { edited++ } else JsonObject(element.mapValues { (_, value) -> visit(value) })
            is JsonArray -> JsonArray(element.map(::visit))
            else -> element
        }
        return visit(this).also { check(edited == 1) { "Expected one $typeKey record, found $edited" } }
    }

    /**
     * 改寫牌局區段中的權威狀態 JSON，封套的其他欄位不變。
     *
     * @param edit 改寫權威狀態 JSON 的函式。
     */
    private fun CompoundTag.editState(edit: (JsonObject) -> JsonObject) {
        val envelope = Json.parseToJsonElement(readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_STATE).decodeToString()).jsonObject
        val edited = JsonObject(envelope + ("state" to edit(envelope.getValue("state").jsonObject)))
        putByteArray(MahjongAuthoritativeSavedData.NBT_KEY_STATE, edited.toString().encodeToByteArray())
    }

    /**
     * 建立把舊的角色選擇欄位名稱改回目前名稱的角色區段 codec。
     *
     * @return 目前版本為第 2 版的 codec。
     */
    private fun renamedSelectionsCodec(): AiCharacterMetadataCodec = AiCharacterMetadataCodec(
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

    /** 內建登記的保存格式。 */
    private val registries = bundledPersistenceRegistries()

    /** 權威牌局 codec。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = registries,
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 固定 ID 的等待中房間。 */
    private val room = Room(id = ROOM_ID, hostId = HOST_ID, gameConfig = GameConfig(RiichiRuleConfig()))

    /** 房主加入了一位 AI 的 [room]。 */
    private val roomWithAi = room.copy(playerIds = listOf(HOST_ID, AI_ID), aiPlayerStrategyKeys = mapOf(AI_ID to "mahjongcraft:beginner"))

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
        check(hasTag(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS, Tag.TAG_BYTE_ARRAY))
        val characters = Json.parseToJsonElement(readByteArray(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS).decodeToString()).jsonObject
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

        /** 角色區段的版本欄位名稱。 */
        const val CHARACTER_VERSION_KEY = "formatVersion"

        /** 沒有登記轉換器的型別。 */
        const val UNKNOWN_TYPE_KEY = "example:unknown"

        /** 待寫歷史事件所屬場次的 ID。 */
        val MATCH_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000005")

        /** 測試房間的 ID。 */
        val ROOM_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 測試房間房主的 ID。 */
        val HOST_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 測試房間 AI 的 ID。 */
        val AI_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000004")
    }
}
