package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.ResultNamePlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toResultNameDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.usesNumberedAiName
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證結果名稱描述取自記下當下的對局，同一場只記一次，每個場地只保留最近一場，場地不存在時清掉。 */
class ResultNameDescriptorsTest {
    /** 一場四人、後兩家是 AI 的對局。 */
    private val game = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }).let { table ->
        Game(
            tableState = table,
            flowConfig = GameFlowConfig(),
            matchSeed = testMatchSeed(0),
            aiPlayerStrategyKeys = table.players.drop(2).associate { it.id to "example:ai" },
        )
    }

    /** 這場的場次身分。 */
    private val key = ResultMatchKey(loadGeneration = 1, matchId = game.matchId)

    /** 目前存在的場地。 */
    private val venues = setOf(game.id)

    /** 描述列出 AI 的座位順序，只附上該場已授權的角色描述。 */
    @Test
    fun `a descriptor lists the ai seats and their authorized characters`() {
        val (named, unnamed) = game.aiPlayerIds.toList()
        val character = AiCharacterSnapshot("example:actor", null, "Actor")
        val descriptors = ResultNameDescriptors { metadata(game.matchId to mapOf(named to character)) }

        descriptors.remember(key, game, venues)

        val payload = assertNotNull(descriptors.find(game.id, key))
        assertEquals(listOf(named, unnamed).map(Uuid::toString), payload.aiPlayerIds)
        assertEquals(listOf(ResultNamePlayerDto(named.toString(), "example:actor", null, "Actor")), payload.players)
    }

    /** 名稱資料只帶名稱欄位，還原後的角色名稱、翻譯鍵與是否使用 AI 編號都和完整描述相同。 */
    @Test
    fun `name data resolves like the full character`() {
        val characters = listOf(
            AiCharacterSnapshot("example:named", null, "Named"),
            AiCharacterSnapshot(
                characterId = "example:actor",
                definition = AiCharacterDefinition(id = "example:actor", nameKey = "character.example.actor", face = AiCharacterFace.Tile("example:face"), worldCapabilityId = "example:world", preview = null),
            ),
            AiCharacterSnapshot(BuiltInAiCharacters.TILE_MASCOT_ID, AiCharacterDefinition(BuiltInAiCharacters.TILE_MASCOT_ID, "character.mascot", null, null, null)),
            AiCharacterSnapshot("example:plain", null),
        )

        characters.forEach { character ->
            val restored = character.toResultNameDto(Uuid.random().toString()).toCharacterSnapshot()
            assertEquals(character.characterId, restored.characterId)
            assertEquals(character.displayName, restored.displayName)
            assertEquals(character.definition?.nameKey, restored.definition?.nameKey)
            assertEquals(character.usesNumberedAiName(), restored.usesNumberedAiName())
        }
    }

    /** 同一場只記第一次，之後角色改變不影響已記下的描述。 */
    @Test
    fun `a match keeps the first descriptor`() {
        var characters = emptyMap<Uuid, AiCharacterSnapshot>()
        val descriptors = ResultNameDescriptors { metadata(game.matchId to characters) }
        descriptors.remember(key, game, venues)
        characters = game.aiPlayerIds.associateWith { AiCharacterSnapshot("example:actor", null, "Actor") }

        descriptors.remember(key, game, venues)

        assertEquals(emptyList(), assertNotNull(descriptors.find(game.id, key)).players)
    }

    /** 沒有保存 session 時仍記下 AI 座位順序。 */
    @Test
    fun `a descriptor without saved characters keeps the ai order`() {
        val descriptors = ResultNameDescriptors { null }

        descriptors.remember(key, game, venues)

        assertEquals(game.aiPlayerIds.map(Uuid::toString), assertNotNull(descriptors.find(game.id, key)).aiPlayerIds)
    }

    /** 場地記下別場時換掉舊的一場，其他場地記再多場也不影響。 */
    @Test
    fun `each venue keeps its latest match`() {
        val descriptors = ResultNameDescriptors { null }
        val others = List(ResultNameDescriptors.CAPACITY + 1) { game.copy(tableState = game.tableState.copy(id = Uuid.random()), matchId = Uuid.random()) }
        val allVenues = venues + others.map { it.id }
        descriptors.remember(key, game, allVenues)

        others.forEach { other -> descriptors.remember(ResultMatchKey(loadGeneration = 1, matchId = other.matchId), other, allVenues) }
        assertNotNull(descriptors.find(game.id, key))

        val next = game.copy(matchId = Uuid.random())
        val nextKey = ResultMatchKey(loadGeneration = 1, matchId = next.matchId)
        descriptors.remember(nextKey, next, allVenues)
        assertNull(descriptors.find(game.id, key))
        assertNotNull(descriptors.find(game.id, nextKey))
        assertNull(descriptors.find(others.first().id, nextKey))

        descriptors.clear()
        assertNull(descriptors.find(game.id, nextKey))
    }

    /** 記下時清掉已不存在的場地的描述。 */
    @Test
    fun `a removed venue is forgotten on the next remember`() {
        val descriptors = ResultNameDescriptors { null }
        val other = game.copy(tableState = game.tableState.copy(id = Uuid.random()), matchId = Uuid.random())
        val otherKey = ResultMatchKey(loadGeneration = 1, matchId = other.matchId)
        descriptors.remember(key, game, venues + other.id)
        descriptors.remember(otherKey, other, venues + other.id)

        descriptors.remember(otherKey, other, setOf(other.id))

        assertNull(descriptors.find(game.id, key))
        assertNotNull(descriptors.find(other.id, otherKey))
    }

    /**
     * 只有一場固定角色描述的角色資料。
     *
     * @param match 場次與該場的角色描述。
     * @return 角色資料。
     */
    private fun metadata(match: Pair<Uuid, Map<Uuid, AiCharacterSnapshot>>) = AiCharacterMetadata(selections = emptyMap(), matches = mapOf(match))
}
