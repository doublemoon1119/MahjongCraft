package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.applyGameView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.applyRoomView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.bundledClientRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 房間、通用文字與歷史沿同一名稱服務，AI 不進入真人 profile 查詢。 */
class ClientPlayerDisplayNameResolverTest {
    /** 登記內建規則的網路轉換集合。 */
    private val registries: NetworkDtoRegistries = bundledClientRegistries()

    /** 活動角色、排除者與歷史描述各用授權來源，歷史不跟著目前改名。 */
    @Test
    fun `live excluded and historical actor names use their authorized snapshots`() {
        val table = Uuid.random()
        val host = Uuid.random()
        val actor = Uuid.random()
        val excluded = Uuid.random()
        val match = Uuid.random()
        val state = ClientMahjongStateStore(registries)
        state.applyRoomView(
            registries = registries,
            snapshot = RoomSnapshot(
                id = table,
                hostId = host,
                gameConfig = GameConfig(RiichiRuleConfig()),
                playerIds = listOf(host, actor),
                readyPlayerIds = listOf(actor),
                aiPlayerIds = listOf(actor),
                canStart = true,
                isHost = true,
                isInRoom = true,
                excludedPlayerIds = listOf(excluded),
                excludedAiPlayerIds = listOf(excluded),
            ),
        )
        val characters = AiCharacterClientStateStore()
        val session = Uuid.random()
        characters.beginSession(session)
        characters.apply(
            snapshot = AiCharacterSyncSnapshot(
                sessionId = session,
                revision = 1,
                tableId = table,
                isAvailable = true,
                catalogue = emptyList(),
                players = mapOf(actor to AiCharacterSnapshot("example:actor", null, "Live actor")),
                excludedPlayers = mapOf(excluded to AiCharacterSnapshot("example:actor", null, "Excluded actor")),
            ),
        )
        characters.rememberHistory(match, mapOf(actor to AiCharacterSnapshot("example:actor", null, "Archived actor")))
        val profiles = ClientPlayerProfileResolver(PauseAwareClientMonotonicClock())
        val names = ClientPlayerDisplayNameResolver(state, profiles, characters)
        assertEquals("Live actor", names.resolve(table, actor.toString()))
        assertEquals("Live actor", names.resolve(null, actor.toString(), true))
        assertEquals("Excluded actor", names.resolve(table, excluded.toString(), true))
        assertEquals("Archived actor", names.historical(actor, match, true, listOf(actor)))
        assertNull(profiles.resolvedProfile(actor))
        assertNull(profiles.resolvedProfile(excluded))
    }

    /** 房間排除具名實體的序號，歷史只使用自己場次的描述。 */
    @Test
    fun `live and historical bot ordinals exclude only names in their own roster`() {
        val table = Uuid.random()
        val host = Uuid.random()
        val actor = Uuid.random()
        val firstBot = Uuid.random()
        val secondBot = Uuid.random()
        val match = Uuid.random()
        val state = ClientMahjongStateStore(registries)
        val order = listOf(actor, firstBot, secondBot)
        state.applyRoomView(
            registries = registries,
            snapshot = RoomSnapshot(
                id = table,
                hostId = host,
                gameConfig = GameConfig(RiichiRuleConfig()),
                playerIds = listOf(host) + order,
                readyPlayerIds = order,
                aiPlayerIds = order,
                canStart = true,
                isHost = true,
                isInRoom = true,
            ),
        )
        val characters = AiCharacterClientStateStore()
        val session = Uuid.random()
        characters.beginSession(session)
        characters.apply(
            snapshot = AiCharacterSyncSnapshot(
                sessionId = session,
                revision = 1,
                tableId = table,
                isAvailable = true,
                catalogue = emptyList(),
                players = mapOf(actor to AiCharacterSnapshot("example:actor", null, "Current actor")),
            ),
        )
        // 歷史中第一台機器人當時有名字，與目前房間不同，必須依當場描述計數。
        characters.rememberHistory(
            matchId = match,
            players = mapOf(
                actor to AiCharacterSnapshot("example:actor", null, "Archived actor"),
                firstBot to AiCharacterSnapshot("example:actor", null, "Archived robot"),
            ),
        )
        val profiles = ClientPlayerProfileResolver(PauseAwareClientMonotonicClock())
        val names = ClientPlayerDisplayNameResolver(state, profiles, characters)

        assertEquals("Current actor", names.resolve(table, actor.toString(), true))
        assertEquals("AI 1", names.resolve(table, firstBot.toString(), true))
        assertEquals("AI 2", names.resolve(table, secondBot.toString(), true))
        assertEquals("Archived actor", names.historical(actor, match, true, order))
        assertEquals("Archived robot", names.historical(firstBot, match, true, order))
        assertEquals("AI 1", names.historical(secondBot, match, true, order))
        assertEquals("AI 3", names.historical(secondBot, Uuid.random(), true, order))
        assertNull(profiles.resolvedProfile(actor))
    }

    /**
     * 開過畫面的對局依視圖帶來的 AI 原始順序編號；沒開過畫面時依對局快照的座位順序；回到房間後依房間名單。兩台 AI 的原始順序與座位
     * 順序相反。
     */
    @Test
    fun `bot ordinals follow the view order only after the table is opened`() {
        val table = Uuid.random()
        val east = Uuid.random()
        val south = Uuid.random()
        val state = ClientMahjongStateStore(registries)
        val snapshot = FakeRiichiTableStateFactory.create(
            id = table,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = east, initialSeat = Wind.EAST, discardPile = RiichiDiscardPile()),
                FakeMahjongPlayerFactory.create(id = south, initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile()),
            ),
            config = RiichiRuleConfig(),
        ).toSnapshot(visibleHandPlayerIds = emptySet())
        val names = ClientPlayerDisplayNameResolver(state, ClientPlayerProfileResolver(PauseAwareClientMonotonicClock()), AiCharacterClientStateStore())
        state.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(south, east))

        assertEquals(listOf("AI 1", "AI 2"), listOf(east, south).map { names.resolve(table, it.toString(), true) })

        state.apply(TableOccupancyPayloadDto(table.toString(), "minecraft:overworld", 0, 64, 0, emptyList()))
        assertEquals(listOf("AI 2", "AI 1"), listOf(east, south).map { names.resolve(table, it.toString(), true) })

        state.applyRoomView(
            registries = registries,
            snapshot = RoomSnapshot(
                id = table,
                hostId = Uuid.random(),
                gameConfig = GameConfig(RiichiRuleConfig()),
                playerIds = listOf(east, south),
                readyPlayerIds = emptyList(),
                aiPlayerIds = listOf(east, south),
                canStart = false,
                isHost = false,
                isInRoom = false,
            ),
        )
        assertEquals(listOf("AI 1", "AI 2"), listOf(east, south).map { names.resolve(table, it.toString(), true) })
    }

    /** 決策面板的觸發玩家在本地玩家所坐的桌子內解析，AI 角色不被當成真人查詢。 */
    @Test
    fun `decision triggers resolve AI characters at the seated table`() {
        val table = Uuid.random()
        val local = Uuid.random()
        val actor = Uuid.random()
        val state = ClientMahjongStateStore(registries)
        state.applyRoomView(
            registries = registries,
            snapshot = RoomSnapshot(
                id = table,
                hostId = local,
                gameConfig = GameConfig(RiichiRuleConfig()),
                playerIds = listOf(local, actor),
                readyPlayerIds = listOf(actor),
                aiPlayerIds = listOf(actor),
                canStart = true,
                isHost = true,
                isInRoom = true,
            ),
        )
        val characters = AiCharacterClientStateStore()
        val session = Uuid.random()
        characters.beginSession(session)
        characters.apply(
            snapshot = AiCharacterSyncSnapshot(
                sessionId = session,
                revision = 1,
                tableId = table,
                isAvailable = true,
                catalogue = emptyList(),
                players = mapOf(actor to AiCharacterSnapshot("example:actor", null, "Actor")),
            ),
        )
        val profiles = ClientPlayerProfileResolver(PauseAwareClientMonotonicClock())
        val names = ClientPlayerDisplayNameResolver(state, profiles, characters)

        assertEquals("Actor", names.decisionTrigger(local, actor.toString()))
        assertNull(profiles.resolvedProfile(actor))
    }
}
