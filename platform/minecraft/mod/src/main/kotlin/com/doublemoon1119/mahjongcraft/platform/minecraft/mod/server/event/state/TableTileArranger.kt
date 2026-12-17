package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileReadContext
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.publicFaceUpWallTileIds
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.resolveTileComponents
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTileFaces
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.cornerWidthsBySeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTableWallClearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangementInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.toArrangementState
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlin.uuid.Uuid

/**
 * 依桌況算出整桌牌的擺放，以及擺放用到的規則資料（牌位配置、牌牆、桌面物件描述）。只讀登記表，不碰世界。
 *
 * @property moduleRegistry 解析對局採用的規則模組。
 * @property componentRegistry 解析所有來源的牌張組件。
 * @property tableTileLayoutProfileRegistry 依規則模組查詢桌面牌位配置。
 * @property tablePropDescriberRegistry 依規則模組查詢桌上應擺哪些物件的描述。
 */
class TableTileArranger(
    private val moduleRegistry: MahjongModuleRegistry,
    private val componentRegistry: ComponentRegistry,
    private val tableTileLayoutProfileRegistry: TableTileLayoutProfileRegistry,
    private val tablePropDescriberRegistry: TablePropDescriberRegistry,
) {
    /**
     * 依桌況算出整桌每張牌的擺放。
     *
     * @param location 桌子位置。
     * @param facing 桌子的水平朝向。
     * @param state 要擺放的桌況。
     * @param unsortedTileIds 直接補進立牌、還沒理過的牌，依補進的順序排列。
     * @param wallReach 手牌、副露與移出的牌要讓開的牌牆位置。
     * @return 依牌識別碼索引的擺放。
     */
    fun arrange(
        location: TableLocation,
        facing: MahjongTableFacing,
        state: TableState,
        unsortedTileIds: List<Uuid>,
        wallReach: Collection<TileWallPlacement>,
    ): Map<Uuid, ArrangedTile> {
        val module = moduleRegistry.getModule(state.config)
        val stacksPerSide = wallStacksPerSide(state)
        val projection = stacksPerSide?.let {
            MahjongTileWallProjectionContext(
                controllerX = location.x,
                controllerY = location.y,
                controllerZ = location.z,
                tableFacing = facing,
                sideLayout = wallSideLayout(state, state.dealerIndex),
                tileLayout = tileLayoutFor(state),
                stacksPerSide = it,
            )
        }
        return TableTileArrangement.arrange(
            input = TableTileArrangementInput(
                controllerX = location.x,
                controllerY = location.y,
                controllerZ = location.z,
                tableFacing = facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                table = state.toArrangementState(),
                tileLayout = tileLayoutFor(state),
                cornerWidthBySeat = describerFor(state).cornerWidthsBySeat(state),
                handPoseStates = tilePoseStates(state, module),
                wallProjection = projection,
                wallClearance = projection?.clearance(wallReach),
                faceUpWallTileIds = module.publicFaceUpWallTileIds(state, componentRegistry),
                unsortedTileIds = unsortedTileIds,
            ),
        )
    }

    /**
     * 手牌與摸牌位每張牌的姿態，依共用契約驗證逐張描述，不含授權名單。
     *
     * @param tableState 桌況。
     * @param module 桌況採用的規則模組。
     * @return 手牌與摸牌位的姿態。
     */
    fun tilePoseStates(tableState: TableState, module: MahjongRuleModule<*>): List<TilePoseState> = module.resolveTileComponents(tableState, componentRegistry).filter { it.area.region == TileRegion.HAND || it.area.region == TileRegion.DRAWN }.map { TilePoseState(it.area.tile.id, it.pose) }

    /**
     * 查詢桌況所採用規則的桌面物件描述。
     *
     * @param tableState 決定規則模組的桌況。
     * @return 規則登記的桌面物件描述。規則沒有登記描述時為 null。
     */
    fun describerFor(tableState: TableState): TablePropDescriber? = tablePropDescriberRegistry.find(moduleRegistry.getModule(tableState.config).id)

    /**
     * 以不代表任何玩家的公共讀取者查詢牌張公開牌面。同一次描述只解析一次桌況，沒有用到時不解析。
     *
     * @param state 描述桌上物件時的桌況。
     * @return 牌張識別碼到公開牌面的查詢。
     */
    fun publicTileFaces(state: TableState): TablePropTileFaces {
        val module = moduleRegistry.getModule(state.config)
        val resolved by lazy { module.resolveTileComponents(state, componentRegistry).associateBy { it.area.tile.id } }
        return TablePropTileFaces { tileId -> resolved[tileId]?.faceViewFor(TileReadContext.Public(), module.id, state, componentRegistry) }
    }

    /**
     * 查詢桌況所採用規則的桌面牌位配置。
     *
     * @param tableState 決定規則模組的桌況。
     * @return 規則登記的牌位配置。規則沒有登記配置時為標準配置。
     */
    fun tileLayoutFor(tableState: TableState): TableTileLayoutProfile = tableTileLayoutProfileRegistry.profileFor(moduleRegistry.getModule(tableState.config).id)

    /**
     * 本局牌牆第一面的墩數，見 [MahjongTileTableLayout.wallStacksPerSide]。
     *
     * @param tableState 本局權威桌況。
     * @return 第一面牌牆的墩數。規則沒有牌牆布局時為 null。
     */
    fun wallStacksPerSide(tableState: TableState): Int? = MahjongTileTableLayout.wallStacksPerSide(moduleRegistry.getModule(tableState.config), tableState.playerCount)

    /**
     * 規則回報牌牆在這一局剩下時間裡可能佔到的位置。
     *
     * @param tableState 本局權威桌況。
     * @return 牌牆可能佔到的位置。規則沒有牌牆布局或不砌牌牆時為空集合。
     */
    fun roundWallReach(tableState: TableState): Set<TileWallPlacement> = moduleRegistry.getModule(tableState.config).createPhysicalWallLayoutPolicy()?.roundReach(tableState).orEmpty()

    /**
     * 依牌牆位置建立讓位範圍。
     *
     * @param tableState 本局權威桌況，提供牌牆尺寸與桌邊對應。
     * @param placements 要讓開的牌牆位置。
     * @return 讓位範圍。規則沒有牌牆布局時為 null。
     */
    fun wallClearance(
        tableState: TableState,
        placements: Collection<TileWallPlacement>,
    ): MahjongTableWallClearance? = wallStacksPerSide(tableState)?.let { stacksPerSide ->
        MahjongTileTableLayout.wallClearance(
            sideLayout = wallSideLayout(tableState, tableState.dealerIndex),
            tileLayout = tileLayoutFor(tableState),
            stacksPerSide = stacksPerSide,
            placements = placements,
        )
    }

    /**
     * 牌牆在這一局剩下時間裡可能佔到的範圍，依規則回報的位置建立。
     *
     * @param tableState 本局權威桌況。
     * @return 讓位範圍。規則沒有牌牆布局時為 null。
     */
    fun roundWallClearance(tableState: TableState): MahjongTableWallClearance? = wallClearance(tableState, roundWallReach(tableState))

    /**
     * 規則的桌面物件占用的各座位角落寬度。
     *
     * @param tableState 用來查詢規則描述與桌面物件的桌況。
     * @return 以座位為鍵的寬度。規則沒有描述時每個座位都是 0。
     */
    fun cornerWidthsBySeat(tableState: TableState): Map<Int, Double> = describerFor(tableState).cornerWidthsBySeat(tableState)

    /**
     * 從同一份規則配置與完整玩家名單重建牌牆的桌邊對應。
     *
     * @param state 此局完整權威桌況，只讀取規則配置與座位資料。
     * @param dealerSeatIndex 此次牌牆呈現使用的莊家座位。
     * @return 與砌牆、開門及後續更新共用的桌邊對應。
     */
    fun wallSideLayout(state: TableState, dealerSeatIndex: Int): MahjongTileWallSideLayout = checkNotNull(
        MahjongTileWallSideLayout.forRule(moduleRegistry.getModule(state.config), state.players.size, dealerSeatIndex),
    ) { "Rule provides no wall layout" }
}
