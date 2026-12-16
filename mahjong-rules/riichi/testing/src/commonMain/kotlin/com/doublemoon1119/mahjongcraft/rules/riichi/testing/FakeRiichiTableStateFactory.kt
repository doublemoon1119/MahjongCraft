package com.doublemoon1119.mahjongcraft.rules.riichi.testing

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.uuid.Uuid

/**
 * 用於日麻單元測試的 [TableState] 工廠：與 [FakeTableStateFactory] 相同，只多了日麻的預設桌況組件。
 */
object FakeRiichiTableStateFactory {

    /**
     * 建立一個測試用的 [TableState]，參數意義與 [FakeTableStateFactory.create] 相同。
     *
     * - [tileWall] 預設包含牌張，符合 [RiichiLegalActionValidator] 對河底、海底鳴牌與立直摸牌機會的檢查。
     * - 日麻系設定（[RiichiFamilyRuleConfig]）預設建立零供託與本局初始進度的組件，其他設定為空集合。
     *
     * @param id 桌況識別碼，預設隨機產生。
     * @param players 玩家清單。
     * @param dealerPlayerId 莊家玩家識別碼，預設使用首位玩家的識別碼，清單為空時隨機產生。
     * @param config 此桌況使用的規則設定。
     * @param tileWall 牌山，預設包含 70 張測試牌。摸盡情境請明確傳入空牌山。
     * @param prevalentWind 場風，預設為東風。
     * @param roundNumber 局數，預設為 1。
     * @param comboCount 連莊／本場數，預設為 0。
     * @param currentPlayerIndex 目前行動玩家在清單中的索引，預設為 0。
     * @param pendingReaction 尚待處理的鳴牌反應。
     * @param pendingRobbingReaction 尚待處理的搶槓反應。
     * @param turnPhase 明確指定的回合階段。
     * @param reservedWallTiles 從牌山預留的牌，預設為空清單。
     * @param physicalWallLayout 實體牌牆配置，預設為 null。
     * @param finishedPlayerIds 已完成本局的玩家識別碼，預設為空集合。
     * @param components 初始桌況組件。日麻系設定預設建立零供託與本局初始進度，其他設定為空集合。
     * @param discardOrder 本局打牌順序。為 null 時由各家牌河排出。
     * @return 測試用桌況。
     */
    fun create(
        id: Uuid = Uuid.random(),
        players: List<MahjongPlayer> = listOf(
            FakeMahjongPlayerFactory.create(Wind.EAST),
            FakeMahjongPlayerFactory.create(Wind.SOUTH),
        ),
        dealerPlayerId: Uuid = players.firstOrNull()?.id ?: Uuid.random(),
        config: MahjongRuleConfig = FakeMahjongRuleConfig(),
        tileWall: TileWall = TileWall(List(DEFAULT_WALL_SIZE) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)) }),
        prevalentWind: Wind = Wind.EAST,
        roundNumber: Int = 1,
        comboCount: Int = 0,
        currentPlayerIndex: Int = 0,
        pendingReaction: PendingReaction? = null,
        pendingRobbingReaction: PendingRobbingReaction? = null,
        turnPhase: TurnPhase? = null,
        reservedWallTiles: List<IdentifiedTile> = emptyList(),
        physicalWallLayout: TileWallPhysicalLayout? = null,
        finishedPlayerIds: Set<Uuid> = emptySet(),
        components: ComponentSet = if (config is RiichiFamilyRuleConfig) riichiTableComponents() else ComponentSet.EMPTY,
        discardOrder: List<Uuid>? = null,
    ): TableState = FakeTableStateFactory.create(
        id = id,
        players = players,
        dealerPlayerId = dealerPlayerId,
        config = config,
        tileWall = tileWall,
        prevalentWind = prevalentWind,
        roundNumber = roundNumber,
        comboCount = comboCount,
        currentPlayerIndex = currentPlayerIndex,
        pendingReaction = pendingReaction,
        pendingRobbingReaction = pendingRobbingReaction,
        turnPhase = turnPhase,
        reservedWallTiles = reservedWallTiles,
        physicalWallLayout = physicalWallLayout,
        finishedPlayerIds = finishedPlayerIds,
        components = components,
        discardOrder = discardOrder,
    )

    /** [TileWall] 預設牌張數，與 [FakeTableStateFactory] 相同。 */
    private const val DEFAULT_WALL_SIZE = 70
}
