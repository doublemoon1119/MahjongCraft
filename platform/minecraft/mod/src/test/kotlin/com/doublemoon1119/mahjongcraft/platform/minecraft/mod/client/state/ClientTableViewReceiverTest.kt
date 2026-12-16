package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlRequestSender
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlResyncRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.MinecraftRuleTileAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionTileSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceCellDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證觀察者視圖與開啟回覆的套用、比內容先到的開啟回覆，以及場地移除清掉一張桌子在本機的所有資料。 */
class ClientTableViewReceiverTest {
    /** 登記內建規則的網路轉換集合。 */
    private val registries: NetworkDtoRegistries = bundledClientRegistries()

    /** 桌子的視圖內容與開啟位置。 */
    private val stateStore = ClientMahjongStateStore(registries)

    /** 公開角色外觀。 */
    private val characters = AiCharacterClientStateStore().apply { beginSession(SESSION_ID) }

    /** 阻擋標示。 */
    private val obstructions = ClientTableSpaceObstructionStore()

    /** 牌組外觀。 */
    private val tileAppearances = ClientTileAppearanceResolver(
        stateStore = stateStore,
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        tileAssetRegistry = MinecraftTileAssetRegistryImpl().apply {
            register(MinecraftTileSetAppearanceDefinition(id = RIICHI_APPEARANCE, coverTextureId = "example:tile/cover", unknownFaceTextureId = "example:tile/hidden"))
            register(MinecraftRuleTileAppearanceDefinition(RiichiRuleModuleIds.RIICHI, RIICHI_APPEARANCE))
        },
    )

    /** 本人自動操作。 */
    private val automaticControl = ClientAutomaticControlUpdateCoordinator(ClientAutomaticControlStateStore(), IgnoringRequestSender, FixedClock)

    /** 決策計時。 */
    private val decisionTimers = ClientDecisionTimerStateStore(FixedClock)

    /** 決策提示。 */
    private val decisionPrompts = ClientDecisionPromptStore()

    /** 記錄畫面開關。 */
    private val screens = RecordingScreens()

    /** 受測的接收端。 */
    private val receiver = ClientTableViewReceiver(stateStore, characters, obstructions, tileAppearances, automaticControl, decisionTimers, decisionPrompts, screens)

    /** 移除清掉這張桌子的桌況、開啟位置、角色外觀、阻擋標示、牌外觀、自動操作、計時與提示，並關閉它的畫面；另一張桌子不受影響。 */
    @Test
    fun `a removal clears every client record of the table and leaves another table alone`() {
        stateStore.beginEpoch(EPOCH)
        fill(TABLE_A)
        fill(TABLE_B)
        val generation = stateStore.accessGeneration(TABLE_A)

        receiver.receive(removed(TABLE_A))

        assertNull(stateStore.gameSnapshot(TABLE_A))
        assertNull(stateStore.tableOccupancy(TABLE_A))
        assertNotEquals(generation, stateStore.accessGeneration(TABLE_A))
        assertNull(characters.find(TABLE_A))
        assertFalse(obstructions.isObstructed(TABLE_A))
        assertEquals(BuiltInMinecraftTileAppearances.DEFAULT.id, tileAppearances.resolve(TABLE_A).id)
        assertEquals(listOf(TABLE_A), screens.closed)
        assertNotNull(stateStore.gameSnapshot(TABLE_B))
        assertNotNull(stateStore.tableOccupancy(TABLE_B))
        assertNotNull(characters.find(TABLE_B))
        assertTrue(obstructions.isObstructed(TABLE_B))
        assertEquals(RIICHI_APPEARANCE, tileAppearances.resolve(TABLE_B).id)
        assertEquals(TABLE_B, automaticControl.snapshot()?.gameId)
        assertEquals(TABLE_B, decisionTimers.state?.gameId)
        assertEquals(TABLE_B, decisionPrompts.gameId)
    }

    /** 本人的自動操作、計時與提示屬於被移除的桌子時一併清掉，包含正在選牌的動作。 */
    @Test
    fun `a removal clears the automatic control and decision of its own table`() {
        stateStore.beginEpoch(EPOCH)
        fill(TABLE_A)
        decisionPrompts.apply(TABLE_A, selectionPrompt())
        decisionPrompts.beginTileSelection(DECISION_KEY, ACTION_TOKEN)
        assertEquals(listOf(SELECTABLE_TILE), decisionPrompts.activeTileSelectionEligibleTileIds())

        receiver.receive(removed(TABLE_A))

        assertNull(automaticControl.snapshot())
        assertNull(decisionTimers.state)
        assertNull(decisionPrompts.gameId)
        assertNull(decisionPrompts.prompt)
        assertEquals(emptyList(), decisionPrompts.activeTileSelectionEligibleTileIds())
    }

    /** 移除不比對同步輪次：第一次同步輪次之前與新輪次剛開始之後都有效，舊輪次的一般視圖仍被丟棄。 */
    @Test
    fun `a removal applies outside of the epoch`() {
        obstructions.apply(obstruction(TABLE_A))
        receiver.receive(removed(TABLE_A))
        assertFalse(obstructions.isObstructed(TABLE_A))
        assertEquals(listOf(TABLE_A), screens.closed)

        stateStore.beginEpoch(EPOCH)
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant))
        stateStore.beginEpoch(EPOCH + 1)
        receiver.receive(removed(TABLE_A))
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant, epoch = EPOCH))

        assertEquals(listOf(TABLE_A, TABLE_A), screens.closed)
        receiver.receive(open(TABLE_A))
        assertEquals(emptyList(), screens.opened)
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant, epoch = EPOCH + 1))
        assertEquals(listOf(TABLE_A), screens.opened)
    }

    /** 移除之後同 ID 的新視圖與新開啟回覆重新建立完整狀態並開啟畫面。 */
    @Test
    fun `a new registration after a removal starts from a clean table`() {
        stateStore.beginEpoch(EPOCH)
        fill(TABLE_A)
        receiver.receive(removed(TABLE_A))

        receiver.receive(view(TABLE_A, ObserverBaseDto.Room(room(TABLE_A).toDto(registries))))
        receiver.receive(open(TABLE_A))

        assertEquals(ClientTableOccupancyKind.ROOM, stateStore.tableOccupancy(TABLE_A)?.kind)
        assertNull(characters.find(TABLE_A))
        assertFalse(obstructions.isObstructed(TABLE_A))
        assertEquals(listOf(TABLE_A), screens.opened)
    }

    /** 開啟回覆比內容先到時，第一份空桌、房間或對局內容套用後才開啟畫面，而且只開一次。 */
    @Test
    fun `an open reply before content opens once the first content arrives`() {
        stateStore.beginEpoch(EPOCH)
        val bases = listOf(ObserverBaseDto.Vacant, ObserverBaseDto.Room(room(TABLE_A).toDto(registries)), game(TABLE_A))
        bases.forEach { base ->
            receiver.removeTable(TABLE_A)
            screens.opened.clear()

            receiver.receive(open(TABLE_A))
            assertEquals(emptyList(), screens.opened)
            receiver.receive(view(TABLE_A, base))
            receiver.receive(view(TABLE_A, base))

            assertEquals(listOf(TABLE_A), screens.opened)
        }
    }

    /** 已有內容時開啟回覆立即開啟畫面。 */
    @Test
    fun `an open reply after content opens immediately`() {
        stateStore.beginEpoch(EPOCH)
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant))

        receiver.receive(open(TABLE_A))

        assertEquals(listOf(TABLE_A), screens.opened)
    }

    /** 看不到、新的同步輪次與移除都取消比內容先到的開啟回覆。 */
    @Test
    fun `hidden views new epochs and removals cancel a pending open`() {
        stateStore.beginEpoch(EPOCH)
        receiver.receive(open(TABLE_A))
        receiver.receive(view(TABLE_A, ObserverBaseDto.Hidden))
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant))

        receiver.receive(open(TABLE_B))
        stateStore.beginEpoch(EPOCH + 1)
        receiver.receive(view(TABLE_B, ObserverBaseDto.Vacant, epoch = EPOCH + 1))

        receiver.receive(open(TABLE_C))
        receiver.receive(removed(TABLE_C))
        receiver.receive(view(TABLE_C, ObserverBaseDto.Vacant, epoch = EPOCH + 1))

        assertEquals(emptyList(), screens.opened)
    }

    /** 看不到或空桌的視圖清掉該桌的角色外觀。 */
    @Test
    fun `hidden and vacant views drop the table characters`() {
        stateStore.beginEpoch(EPOCH)
        characters.apply(AiCharacterSyncSnapshot(SESSION_ID, 1, TABLE_A, true, emptyList(), emptyMap()))
        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant))
        assertNull(characters.find(TABLE_A))

        characters.apply(AiCharacterSyncSnapshot(SESSION_ID, 2, TABLE_A, true, emptyList(), emptyMap()))
        receiver.receive(view(TABLE_A, ObserverBaseDto.Hidden))
        assertNull(characters.find(TABLE_A))
    }

    /** 舊輪次的一般視圖在解讀場地之前就被丟棄，場地識別碼無法解讀也不拋出。 */
    @Test
    fun `a stale view is dropped before its venue is read`() {
        stateStore.beginEpoch(EPOCH)

        receiver.receive(ObserverViewPayloadDto("not-a-uuid", EPOCH - 1, ObserverBaseDto.Vacant, ObserverAutomaticControlDto.None))

        assertTrue(screens.opened.isEmpty())
        assertNull(automaticControl.snapshot())
    }

    /** 視圖附帶的自動操作設定照常套用；`None` 清掉該桌的設定。 */
    @Test
    fun `views apply the automatic control component`() {
        stateStore.beginEpoch(EPOCH)
        receiver.receive(view(TABLE_A, base = null, automaticControl = ObserverAutomaticControlDto.Active(controlSnapshot(TABLE_A))))
        assertEquals(TABLE_A, automaticControl.snapshot()?.gameId)

        receiver.receive(view(TABLE_A, base = null, automaticControl = ObserverAutomaticControlDto.None))
        assertNull(automaticControl.snapshot())
    }

    /** 舊輪次的視圖附帶識別碼無效的自動操作設定時，照樣先被丟棄，不拋出。 */
    @Test
    fun `a stale view with an invalid automatic control id is dropped without throwing`() {
        stateStore.beginEpoch(EPOCH)
        val invalid = controlSnapshot(TABLE_A).copy(gameId = "not-a-uuid")

        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant, epoch = EPOCH - 1, automaticControl = ObserverAutomaticControlDto.Active(invalid)))

        assertNull(automaticControl.snapshot())
    }

    /** 目前輪次的視圖附帶識別碼無效的自動操作設定時，只略過自動操作設定，視圖其餘部分照常套用。 */
    @Test
    fun `an invalid automatic control id skips only the control component`() {
        stateStore.beginEpoch(EPOCH)
        receiver.receive(view(TABLE_A, base = null, automaticControl = ObserverAutomaticControlDto.Active(controlSnapshot(TABLE_A))))
        receiver.receive(open(TABLE_A))
        val invalid = controlSnapshot(TABLE_A).copy(matchId = "not-a-uuid")

        receiver.receive(view(TABLE_A, ObserverBaseDto.Vacant, automaticControl = ObserverAutomaticControlDto.Active(invalid)))

        assertEquals(TABLE_A, automaticControl.snapshot()?.gameId)
        assertEquals(listOf(TABLE_A), screens.opened)
    }

    /** 填好一張桌子在本機的所有資料：對局視圖、開啟位置、角色外觀、阻擋標示、牌外觀、自動操作、計時與提示。 */
    private fun fill(tableId: Uuid) {
        receiver.receive(view(tableId, game(tableId), automaticControl = ObserverAutomaticControlDto.Active(controlSnapshot(tableId))))
        receiver.receive(open(tableId))
        characters.apply(AiCharacterSyncSnapshot(SESSION_ID, 1, tableId, true, emptyList(), emptyMap()))
        obstructions.apply(obstruction(tableId))
        assertEquals(RIICHI_APPEARANCE, tileAppearances.resolve(tableId).id)
        decisionTimers.apply(tableId, PlayerDecisionPhase.OWN_TURN, 4.seconds, 20.seconds, pace = 1.0)
        decisionPrompts.apply(tableId, prompt = null)
        screens.opened.clear()
    }

    /** 一般視圖。 */
    private fun view(
        tableId: Uuid,
        base: ObserverBaseDto?,
        epoch: Long = EPOCH,
        automaticControl: ObserverAutomaticControlDto? = ObserverAutomaticControlDto.None,
    ) = ObserverViewPayloadDto(tableId.toString(), epoch, base, automaticControl)

    /** 場地移除。 */
    private fun removed(tableId: Uuid) = ObserverViewPayloadDto(tableId.toString(), epoch = null, base = ObserverBaseDto.Removed, automaticControl = null)

    /** 開啟回覆。 */
    private fun open(tableId: Uuid) = TableOccupancyPayloadDto(tableId.toString(), "minecraft:overworld", 1, 64, 2)

    /** 擋住一格的標示。 */
    private fun obstruction(tableId: Uuid) = TableSpaceObstructionPayloadDto(tableId.toString(), "minecraft:overworld", listOf(TableSpaceCellDto(1, 65, 2)))

    /** 一人對局的內容。 */
    private fun game(tableId: Uuid): ObserverBaseDto.Game {
        val snapshot = FakeRiichiTableStateFactory.create(id = tableId, players = listOf(FakeMahjongPlayerFactory.create()), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        return ObserverBaseDto.Game(
            matchId = Uuid.random().toString(),
            openingGeneration = 0L,
            revision = 1L,
            config = GameConfig(RiichiRuleConfig()).toDto(registries),
            snapshot = snapshot.toDto(registries),
            aiPlayerIds = emptyList(),
            ruleDecision = null,
            handReadinessAnalysis = null,
        )
    }

    /** 本人在房內的一人房間。 */
    private fun room(tableId: Uuid): RoomSnapshot {
        val hostId = Uuid.random()
        return RoomSnapshot(
            id = tableId,
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId),
            readyPlayerIds = emptyList(),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = true,
            isInRoom = true,
        )
    }

    /** 有一個需要選牌的動作的提示。 */
    private fun selectionPrompt() = PlayerDecisionPromptDto(
        matchId = null,
        decisionKey = DECISION_KEY,
        actions = listOf(
            element = PlayerDecisionActionDto(
                token = ACTION_TOKEN,
                actionId = RiichiGameAction.Riichi.id,
                tileSelection = PlayerDecisionActionTileSelectionDto(
                    eligibleTileIds = listOf(SELECTABLE_TILE),
                    minCount = 1,
                    maxCount = 1,
                    discardAnalyses = emptyList(),
                ),
                referenceTileAssetKey = null,
                previewTileAssetKeys = emptyList(),
                claimedTileIndex = null,
            ),
        ),
        ruleModuleId = null,
        triggerTileAssetKey = null,
        triggerPlayerId = null,
        triggerPlayerName = null,
        triggerPlayerRelation = null,
        triggerActionId = null,
        ruleDecision = null,
        discardAnalyses = emptyList(),
    )

    /** 本人自動操作的快照。 */
    private fun controlSnapshot(tableId: Uuid) = AutomaticControlSnapshotDto(tableId.toString(), MATCH_ID.toString(), "mahjongcraft:riichi", 1L, emptySet(), emptySet())

    /** 記錄開關的畫面動作。 */
    private class RecordingScreens : ClientTableScreens {
        /** 要求開啟的桌子。 */
        val opened = mutableListOf<Uuid>()

        /** 要求關閉的桌子。 */
        val closed = mutableListOf<Uuid>()

        override fun openRoom(tableId: Uuid) {
            opened += tableId
        }

        override fun closeFor(tableId: Uuid) {
            closed += tableId
        }
    }

    /** 不送出任何要求的自動操作送出端。 */
    private object IgnoringRequestSender : ClientAutomaticControlRequestSender {
        override fun send(request: AutomaticControlUpdateRequest) = Unit

        override fun requestResync(request: AutomaticControlResyncRequest) = Unit
    }

    /** 固定時間。 */
    private object FixedClock : MonotonicClock {
        override fun now(): Duration = Duration.ZERO
    }

    private companion object {
        /** 測試使用的同步輪次。 */
        const val EPOCH = 4L

        /** 角色外觀的伺服器工作階段。 */
        val SESSION_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000e1")

        /** 測試桌。 */
        val TABLE_A: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a1")

        /** 另一張測試桌。 */
        val TABLE_B: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000b1")

        /** 自動操作快照所屬的場次。 */
        val MATCH_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000c1")

        /** 第三張測試桌。 */
        val TABLE_C: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000c1")

        /** 立直麻將的牌組外觀。 */
        const val RIICHI_APPEARANCE = "example:riichi_tiles"

        /** 選牌提示的決策鍵。 */
        const val DECISION_KEY = "decision-1"

        /** 選牌動作的 token。 */
        const val ACTION_TOKEN = "token-1"

        /** 選牌動作可選的牌。 */
        const val SELECTABLE_TILE = "tile-a"
    }
}
