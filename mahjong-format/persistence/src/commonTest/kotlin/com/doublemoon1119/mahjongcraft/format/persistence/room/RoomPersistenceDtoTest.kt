package com.doublemoon1119.mahjongcraft.format.persistence.room
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證 Room 權威狀態與 persistence DTO 的 encoded round-trip。 */
class RoomPersistenceDtoTest {
    /** persistence 測試使用的 JSON 編解碼器。 */
    private val json = Json

    /** 驗證自訂日麻規則、成員、準備狀態與 AI strategy key 完整恢復。 */
    @Test
    fun `riichi room round-trips through encoded persistence DTO`() {
        val config = RiichiRuleConfig(
            redDoraCount = 4,
            allowOpenTanyao = false,
            useLocalYaku = true,
            minimumWinConstraint = 2,
            scoreConfig = RiichiScoreConfig(30000, -100, 35000, 1500),
            gameLength = RiichiGameLength.TwoWinds,
            multiRonPolicy = MultiRonPolicy(RonResolution.NEAREST_WINNER, RonResolution.ABORTIVE_DRAW),
            paoLiability = false,
        )
        assertRoomRoundTrip(config)
    }

    /** 沒有包牌欄位的日麻存檔，讀取後採用包牌。 */
    @Test
    fun `riichi rooms saved without the liability field use liability`() {
        val registry = bundledPersistenceRegistries().ruleConfigs
        listOf(RiichiRuleConfig(paoLiability = false), ThreePlayerRiichiRuleConfig(paoLiability = false)).forEach { config ->
            val encoded = json.encodeToString(RoomPersistenceDto.serializer(), createRoom(config).toPersistenceDto(registry))
            val older = encoded.replace(Regex(""","paoLiability":false"""), "")
            assertTrue(older != encoded, encoded)

            val restored = json.decodeFromString(RoomPersistenceDto.serializer(), older).toDomain(registry)

            assertTrue((restored.gameConfig.ruleConfig as RiichiFamilyRuleConfig).paoLiability)
        }
    }

    /** 驗證自訂台麻規則完整恢復，且不依賴 network DTO schema。 */
    @Test
    fun `taiwan room round-trips through encoded persistence DTO`() {
        val config = TaiwanRuleConfig(
            useFlowerTiles = false,
            fourWindsAbortiveDraw = true,
            kanClearsPassedWin = true,
            generalReadyDeclaration = true,
            paoLiability = true,
            minimumWinConstraint = 3,
            scoreConfig = TaiwanScoreConfig(100, 20, 1000, -1),
            gameLength = TaiwanGameLength.FourWinds,
            multiRonPolicy = MultiRonPolicy(RonResolution.ALL_WINNERS, RonResolution.NEAREST_WINNER),
        )
        assertRoomRoundTrip(config)
    }

    /** 驗證第三方規則能以穩定 type key 註冊並完成 Room round-trip。 */
    @Test
    fun `third-party rule config can register without changing persistence module`() {
        val registry = bundledPersistenceRegistries().ruleConfigs.apply {
            register(
                definition = PersistenceDtoDefinition(
                    typeKey = "example:custom_rule_config",
                    domainClass = ThirdPartyRuleConfig::class,
                    serializer = ThirdPartyRuleConfigPersistenceDto.serializer(),
                    toDto = { ThirdPartyRuleConfigPersistenceDto(it.marker) },
                    toDomain = { ThirdPartyRuleConfig(it.marker) },
                ),
            )
        }
        val room = createRoom(ThirdPartyRuleConfig("custom"))
        val encoded = json.encodeToString(RoomPersistenceDto.serializer(), room.toPersistenceDto(registry))
        val restored = json.decodeFromString(RoomPersistenceDto.serializer(), encoded).toDomain(registry)

        assertEquals(room, restored)
    }

    /** 驗證未知第三方 type key 不會被默默忽略或還原成錯誤規則。 */
    @Test
    fun `unknown rule config type key is rejected`() {
        val registry = bundledPersistenceRegistries().ruleConfigs
        val dto = createRoom(RiichiRuleConfig()).toPersistenceDto(registry).copy(
            config = TypedPersistenceDto("missing:rule", buildJsonObject { }),
        )

        assertFailsWith<IllegalStateException> { dto.toDomain(registry) }
    }

    /**
     * 針對指定規則配置驗證房間存檔往返後的完整狀態。
     *
     * @param config 測試房間使用的規則配置。
     */
    private fun assertRoomRoundTrip(config: MahjongRuleConfig) {
        val registry = bundledPersistenceRegistries().ruleConfigs
        val room = createRoom(config)
        val encoded = json.encodeToString(RoomPersistenceDto.serializer(), room.toPersistenceDto(registry))
        val restored = json.decodeFromString(RoomPersistenceDto.serializer(), encoded).toDomain(registry)

        assertEquals(room, restored)
    }

    /**
     * 建立同時包含真人、AI、準備狀態與上一場對局的測試房間。
     *
     * @param config 房間使用的規則配置。
     * @return 帶有房主、另一位真人與 AI 的房間。
     */
    private fun createRoom(config: MahjongRuleConfig): Room {
        val hostId = Uuid.random()
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        return Room(
            id = Uuid.random(),
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, humanId, aiId),
            readyPlayerIds = listOf(humanId, aiId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
            lastMatchId = Uuid.random(),
        )
    }
}

/**
 * 測試第三方存檔註冊表擴充能力的最小規則配置。
 *
 * @property marker 驗證自訂資料往返後保持不變的標記。
 * @property initialHandSize 起始手牌張數。
 * @property reservedTileCount 保留牌張數。
 * @property scoreConfig 計分設定。
 * @property gameLength 對局長度。
 * @property minimumWinConstraint 最低和牌門檻。
 * @property minPlayers 最少玩家數。
 * @property maxPlayers 最多玩家數。
 * @property multiRonPolicy 多家榮和處理政策。
 * @property revealsClosedKanTiles 是否公開暗槓牌面。
 */
private data class ThirdPartyRuleConfig(
    val marker: String,
    override val initialHandSize: Int = 13,
    override val reservedTileCount: Int = 0,
    override val scoreConfig: RiichiScoreConfig = RiichiScoreConfig(),
    override val gameLength: RiichiGameLength = RiichiGameLength.OneGame,
    override val minimumWinConstraint: Int = 0,
    override val minPlayers: Int = 1,
    override val maxPlayers: Int = 4,
    override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(
        doubleRonResolution = RonResolution.ALL_WINNERS,
        tripleRonResolution = RonResolution.ALL_WINNERS,
    ),
    override val revealsClosedKanTiles: Boolean = true,
) : MahjongRuleConfig

/**
 * 測試第三方規則配置的存檔 DTO。
 *
 * @property marker 保存自訂規則資料的測試標記。
 */
@Serializable
private data class ThirdPartyRuleConfigPersistenceDto(val marker: String)
