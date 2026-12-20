package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadataCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.dimensionDataStorage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.saveToFile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.mojang.datafixers.DSL
import com.mojang.datafixers.DataFixer
import com.mojang.datafixers.schemas.Schema
import com.mojang.serialization.Dynamic
import net.minecraft.SharedConstants
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.storage.DimensionDataStorage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 使用真正的原生管理器驗證解碼失敗不會觸發建立空資料或覆寫原檔。 */
class StrictSavedDataLoadingTest {
    /** 檔案確定不存在時才能建立新資料，保存後可由新管理器讀回。 */
    @Test
    fun `missing state can be created saved and loaded`() = withManager { directory, manager ->
        var created = 0
        val state = loadSavedDataStrict(manager, directory.resolve(FILE_NAME), KEY, ::decode) {
            created++
            TestState("new-world")
        }
        assertEquals(1, created)
        assertEquals("new-world", state.value)
        state.setDirty()
        manager.save()
        assertTrue(Files.exists(directory.resolve(FILE_NAME)))
        val second = dimensionDataStorage(directory, IdentityDataFixer)
        assertEquals("new-world", loadSavedDataStrict(second, directory.resolve(FILE_NAME), KEY, ::decode) { error("Saved data must not use the create function") }.value)
    }

    /** 原版吞掉解碼例外後，嚴格入口仍拒絕建立空資料。後續 save 不改寫原始位元組。 */
    @Test
    fun `decode failure cannot register or save an empty replacement`() = withManager { directory, manager ->
        val file = directory.resolve(FILE_NAME)
        TestState("original").apply {
            setDirty()
            saveToFile(file)
        }
        val before = Files.readAllBytes(file)
        val expected = IllegalArgumentException("Unsupported saved data")
        var created = false
        val actual = assertFailsWith<IllegalArgumentException> {
            loadSavedDataStrict(
                manager = manager,
                dataFile = file,
                key = KEY,
                decode = { throw expected },
                create = {
                    created = true
                    TestState("empty")
                },
            )
        }
        assertSame(expected, actual)
        assertFalse(created)
        manager.save()
        assertContentEquals(before, Files.readAllBytes(file))
    }

    /** 原生管理器連解碼器都未呼叫的 I/O 失敗，也不能退回新世界。 */
    @Test
    fun `corrupt file cannot fall back to a newly created state`() = withManager { directory, manager ->
        val file = directory.resolve(FILE_NAME)
        val corrupt = byteArrayOf(1, 2, 3, 4)
        Files.write(file, corrupt)
        var created = false
        assertFailsWith<IllegalStateException> {
            loadSavedDataStrict(manager, file, KEY, ::decode) {
                created = true
                TestState("empty")
            }
        }
        assertFalse(created)
        manager.save()
        assertContentEquals(corrupt, Files.readAllBytes(file))
    }

    /** 世界資料的升級步驟失敗時，讀取以那個錯誤結束，不建立空資料，之後的保存也不改寫原檔。 */
    @Test
    fun `a failing authoritative upgrade step keeps the file`() = withManager { directory, manager ->
        val file = directory.resolve(FILE_NAME)
        RawState(authoritativeSave().apply { putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1) }).apply {
            setDirty()
            saveToFile(file)
        }
        val before = Files.readAllBytes(file)
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 3,
            steps = mapOf(
                1 to { nbt -> nbt.apply { remove(MahjongAuthoritativeSavedData.NBT_KEY_STATE) } },
                2 to { _ -> throw StepFailure() },
            ),
        )
        var created = false

        assertFailsWith<StepFailure> {
            loadSavedDataStrict(
                manager = manager,
                dataFile = file,
                key = KEY,
                decode = { nbt -> MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry(), migrations, AiCharacterMetadataCodec()) },
                create = {
                    created = true
                    MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
                },
            )
        }
        assertFalse(created)
        manager.save()
        assertContentEquals(before, Files.readAllBytes(file))
    }

    /** 舊版世界資料只在記憶體中升級：讀取後不標記為待保存，保存時不改寫原檔。 */
    @Test
    fun `an upgraded authoritative state does not rewrite the file by itself`() = withManager { directory, manager ->
        val file = directory.resolve(FILE_NAME)
        RawState(
            content = authoritativeSave().apply {
                putInt(MahjongAuthoritativeSavedData.NBT_KEY_VERSION, 1)
                put(OLD_STATE_KEY, checkNotNull(get(MahjongAuthoritativeSavedData.NBT_KEY_STATE)))
                remove(MahjongAuthoritativeSavedData.NBT_KEY_STATE)
            },
        ).apply {
            setDirty()
            saveToFile(file)
        }
        val before = Files.readAllBytes(file)
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "authoritative saved data",
            currentVersion = 2,
            steps = mapOf(
                pair = 1 to { nbt ->
                    nbt.apply {
                        put(MahjongAuthoritativeSavedData.NBT_KEY_STATE, checkNotNull(get(OLD_STATE_KEY)))
                        remove(OLD_STATE_KEY)
                    }
                },
            ),
        )

        val loaded = loadSavedDataStrict(
            manager = manager,
            dataFile = file,
            key = KEY,
            decode = { nbt -> MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry(), migrations, AiCharacterMetadataCodec()) },
            create = { error("Saved data must not use the create function") },
        )

        assertEquals(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)), loaded.snapshot)
        assertFalse(loaded.isDirty)
        manager.save()
        assertContentEquals(before, Files.readAllBytes(file))
    }

    /**
     * 以目前格式寫出只含一個房間的世界資料。
     *
     * @return 世界資料 NBT。
     */
    private fun authoritativeSave(): CompoundTag = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply {
        update(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
    }.writeData(CompoundTag())

    /** 權威牌局 codec。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 固定 ID 的等待中房間。 */
    private val room = Room(
        id = Uuid.parse("00000000-0000-0000-0000-000000000001"),
        hostId = Uuid.parse("00000000-0000-0000-0000-000000000002"),
        gameConfig = GameConfig(RiichiRuleConfig()),
    )

    /**
     * 原樣保存一份 NBT 的原生狀態，用來寫出指定內容的檔案。
     *
     * @property content 要保存的 NBT。
     */
    private class RawState(private val content: CompoundTag) : MahjongSavedData() {
        /** 把內容的每個欄位寫入原生 NBT 容器。 */
        override fun writeData(nbt: CompoundTag): CompoundTag = nbt.merge(content)
    }

    /** 測試中升級步驟丟出的錯誤。 */
    private class StepFailure : RuntimeException("step failed")

    /**
     * 建立隔離的原生管理器，只刪除本測試建立的單一檔案與空目錄。
     *
     * @param test 使用暫存目錄與管理器執行的測試。
     */
    private fun withManager(test: (Path, DimensionDataStorage) -> Unit) {
        SharedConstants.tryDetectVersion()
        val directory = Files.createTempDirectory("mahjongcraft-strict-state-")
        try {
            test(directory, dimensionDataStorage(directory, IdentityDataFixer))
        } finally {
            Files.deleteIfExists(directory.resolve(FILE_NAME))
            Files.deleteIfExists(directory)
        }
    }

    /**
     * 還原測試狀態，不使用 Minecraft 遊戲資料。
     *
     * @param nbt 已解壓的資料內容。
     * @return 保留原測試文字的狀態。
     */
    private fun decode(nbt: CompoundTag): TestState = TestState(nbt.getString(VALUE_KEY))

    /**
     * 只保存一段文字的原生狀態。
     *
     * @property value 測試用保存內容。
     */
    private class TestState(val value: String) : MahjongSavedData() {
        /** 將測試文字完整寫入原生 NBT 容器。 */
        override fun writeData(nbt: CompoundTag): CompoundTag = nbt.apply { putString(VALUE_KEY, value) }
    }

    /** 測試不遷移遊戲資料，只讓原生管理器走完整的 NBT 載入流程。 */
    private object IdentityDataFixer : DataFixer {
        /** 保留輸入資料，不對測試內容進行遊戲版本遷移。 */
        override fun <T> update(
            type: DSL.TypeReference,
            input: Dynamic<T>,
            version: Int,
            newVersion: Int,
        ): Dynamic<T> = input

        /** 測試資料不查詢資料遷移 schema，意外呼叫時明確失敗。 */
        override fun getSchema(versionKey: Int): Schema = error("Schema lookup is not needed by this fixture")
    }

    /** 本測試使用的固定資料名稱。 */
    private companion object {
        /** 管理器使用的保存 key。 */
        const val KEY = "strict_state"

        /** 原生管理器在暫存目錄下建立的檔名。 */
        const val FILE_NAME = "$KEY.dat"

        /** 測試 NBT 的內容欄位。 */
        const val VALUE_KEY = "value"

        /** 假的舊版中牌局區段的欄位名稱。 */
        const val OLD_STATE_KEY = "match_state"
    }
}
