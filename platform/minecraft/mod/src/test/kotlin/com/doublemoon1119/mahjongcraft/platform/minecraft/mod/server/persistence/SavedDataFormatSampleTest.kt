package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSampleText
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.test.runTest
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtIo
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 世界存檔中模組資料（SavedData）的 NBT 與已提交的標準範例逐位元組一致，範例也能讀回原本的內容。
 *
 * - 範例以未壓縮的 NBT 保存，與世界存檔壓縮前的內容相同。
 * - 牌局存檔取自固定種子的無頭對局，含 AI 角色與待寫入的牌譜事件。AI 角色的外觀由場次與玩家 ID 決定，所以先把
 *   權威狀態中的隨機 ID 依出現順序換成固定值，再交給模組資料指派角色。
 */
class SavedDataFormatSampleTest {
    /** 權威狀態的存取程式，登記全部內建規則。 */
    private val codec = AuthoritativeStatePersistenceCodec(
        registries = bundledPersistenceRegistries(),
        componentValidator = bundledComponentValidator(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 玩家名稱索引有內容時與範例一致，讀回相同的名稱。 */
    @Test
    fun `a player identity index matches its sample`() {
        val identities = MahjongPlayerIdentitySavedData.create().apply {
            remember(STEVE, "Steve")
            remember(ALEX, "Alex")
        }
        val path = "samples/player-identity.nbt"
        FormatContractFiles.assertBytes(path, write(identities.writeData(CompoundTag())))

        assertEquals(mapOf(STEVE to "Steve", ALEX to "Alex"), MahjongPlayerIdentitySavedData.fromNbt(read(path)).snapshot())
    }

    /** 空的玩家名稱索引與範例一致：清單沒有元素時，元素型別寫成空型別。 */
    @Test
    fun `an empty player identity index matches its sample`() {
        val path = "samples/player-identity-empty.nbt"
        FormatContractFiles.assertBytes(path, write(MahjongPlayerIdentitySavedData.create().writeData(CompoundTag())))

        assertEquals(emptyMap(), MahjongPlayerIdentitySavedData.fromNbt(read(path)).snapshot())
    }

    /** 牌局存檔與範例一致，範例讀回後再寫出逐位元組相同。 */
    @Test
    fun `an authoritative state with characters and pending history matches its sample`() = runTest {
        val saved = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry())
        saved.update(withFixedIds(recordedSnapshot()))
        val nbt = saved.writeData(CompoundTag())
        assertTrue(nbt.contains(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS), "The sample must hold AI characters")
        val path = "samples/authoritative-saved-data.nbt"
        FormatContractFiles.assertBytes(path, write(nbt))

        val restored = MahjongAuthoritativeSavedData.fromNbt(read(path), codec, testCharacterRegistry())
        assertTrue(restored.snapshot.historyRecordingState.pendingEvents.isNotEmpty(), "The sample must hold pending history events")
        assertEquals(FormatContractFiles.read(path).toList(), write(restored.writeData(CompoundTag())).toList(), "Sample $path changed after a read and write")
    }

    /** 已發布版本寫出的牌局存檔能完整讀回：對局、AI 角色與待寫入的牌譜事件都在，再存一次也不會遺漏。 */
    @Test
    fun `authoritative states written by released versions are readable`() {
        listOf("v0.4.0", "v0.4.1").forEach { version ->
            val restored = MahjongAuthoritativeSavedData.fromNbt(read("samples/$version/authoritative-saved-data.nbt"), codec, testCharacterRegistry())

            assertNull(restored.characterDataFailure, version)
            assertEquals(1, restored.snapshot.games.size, version)
            assertTrue(restored.snapshot.historyRecordingState.pendingEvents.isNotEmpty(), "The pending history events of $version were not read")
            val saved = restored.writeData(CompoundTag())
            assertTrue(saved.contains(MahjongAuthoritativeSavedData.NBT_KEY_CHARACTERS), "The AI characters of $version were not kept")
            assertEquals(saved, MahjongAuthoritativeSavedData.fromNbt(saved, codec, testCharacterRegistry()).writeData(CompoundTag()), version)
        }
    }

    /**
     * 固定種子的無頭對局開局後推進幾步的權威狀態，開著牌譜記錄，事件沒有交出。
     *
     * @return 權威狀態。
     */
    private suspend fun recordedSnapshot() = run {
        val registries = bundledHeadlessFlowRegistries()
        val store = AuthoritativeStateStore(
            historyRecordingEnabled = true,
            historyClock = FixedClock,
            tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
            enforcesVenueWriteProofs = true,
        )
        val runtime = HeadlessFlowHistoryRuntime.create(
            scenario = HeadlessHistoryScenario("test:riichi_east", RiichiRuleConfig(gameLength = RiichiGameLength.East)),
            registries = registries,
            store = store,
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            matchSeed = testMatchSeed(SEED),
        )
        repeat(STEPS) { check(runtime.step()) { "The sample match stopped before step ${it + 1}" } }
        store.snapshot()
    }

    /**
     * 把權威狀態中的隨機 ID 依出現順序換成固定值：經由權威狀態存檔格式寫出、替換、再讀回。
     *
     * @param snapshot 權威狀態。
     * @return ID 固定的同一份權威狀態。
     */
    private fun withFixedIds(snapshot: AuthoritativeStateSnapshot): AuthoritativeStateSnapshot {
        val encoded = codec.encode(rooms = snapshot.rooms.values, games = snapshot.games.values, historyRecordingState = snapshot.historyRecordingState)
        val decoded = codec.decode(FormatSampleText.fixUuids(encoded))
        return AuthoritativeStateSnapshot(rooms = decoded.rooms, games = decoded.games, historyRecordingState = decoded.historyRecordingState)
    }

    /**
     * 寫成未壓縮的 NBT。
     *
     * @param nbt 要寫的資料。
     * @return NBT 位元組。
     */
    private fun write(nbt: CompoundTag): ByteArray = ByteArrayOutputStream().also { output -> DataOutputStream(output).use { NbtIo.write(nbt, it) } }.toByteArray()

    /**
     * 讀出已提交的範例。
     *
     * @param path 範例位置。
     * @return NBT 資料。
     */
    private fun read(path: String): CompoundTag = DataInputStream(ByteArrayInputStream(FormatContractFiles.read(path))).use(NbtIo::read)

    /** 每次都回傳同一個時間的時鐘，讓事件時間每次相同。 */
    private object FixedClock : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(EPOCH_MILLIS)
    }

    private companion object {
        /** 名稱索引範例的第一位玩家。 */
        val STEVE: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")

        /** 名稱索引範例的第二位玩家。 */
        val ALEX: UUID = UUID.fromString("00000000-0000-0000-0000-000000000002")

        /** 範例對局的種子。 */
        const val SEED: Int = 3

        /** 開局後推進的步數。 */
        const val STEPS: Int = 4

        /** 固定時鐘的時間。 */
        const val EPOCH_MILLIS: Long = 1_700_000_000_000L
    }
}
