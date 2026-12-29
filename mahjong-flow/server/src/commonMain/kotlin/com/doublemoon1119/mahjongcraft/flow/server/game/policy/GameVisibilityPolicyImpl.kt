package com.doublemoon1119.mahjongcraft.flow.server.game.policy

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentProjectionContext
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentReadContext
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.mapTiles
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileReadContext
import com.doublemoon1119.mahjongcraft.logic.tile.component.internal.defaultTileRegionComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.ResolvedTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.resolveTileComponents
import kotlin.uuid.Uuid

/**
 * [GameVisibilityPolicy] 的預設實作。
 *
 * @property moduleRegistry 取得規則模組，用來裁切玩家狀態、額外可見牌面與逐張手牌姿態。
 * @property componentRegistry 以明確定義裁切玩家及對局組件。
 */
class GameVisibilityPolicyImpl(
    private val moduleRegistry: MahjongModuleRegistry,
    private val componentRegistry: ComponentRegistry,
) : GameVisibilityPolicy {
    override fun snapshotFor(game: Game, observerId: Uuid): TableStateSnapshot = cut(game, observerId, canSpectate = game.canSpectate())

    override fun publicSnapshotFor(game: Game): TableStateSnapshot = cut(game, observerId = null, canSpectate = false)

    /**
     * 產生只含對局中一位玩家看得到的內容的快照，供只有桌況、沒有完整對局時使用。
     *
     * @param tableState 權威桌況，本局沒有尚未決定是否繼續的和牌。
     * @param playerId 桌況中的玩家。
     * @return 這位玩家可取得的快照。
     */
    fun playerSnapshotFor(tableState: TableState, playerId: Uuid): TableStateSnapshot {
        val winnerIds = tableState.winnerPlayerIds()
        return cut(
            tableState = tableState,
            winnerIds = winnerIds,
            visibleHandPlayerIds = winnerIds + playerId,
            reader = ComponentReadContext.Player(playerId),
            tileReader = TileReadContext.Player(playerId, winnerIds),
        )
    }

    /**
     * 依讀取者裁切對局。
     *
     * @param game 權威遊戲。
     * @param observerId 讀取者。不是參與者時視為旁觀者。null 代表不屬於任何人的公開內容，不會被當成參與者。
     * @param canSpectate 非參與者是否取得旁觀內容。為 false 時非參與者只得到公開內容。
     * @return 讀取者可取得的遊戲快照。
     */
    private fun cut(game: Game, observerId: Uuid?, canSpectate: Boolean): TableStateSnapshot {
        val reader = when {
            observerId == null -> null
            game.tableState.players.any { it.id == observerId } -> ComponentReadContext.Player(observerId)
            canSpectate -> ComponentReadContext.Spectator(observerId)
            else -> null
        }
        return cut(
            tableState = game.tableState,
            winnerIds = game.tableState.winnerPlayerIds(game.winContinuationPending()),
            visibleHandPlayerIds = observerId?.let { visibleHandPlayerIds(game, it, canSpectate) }.orEmpty(),
            reader = reader,
            tileReader = if (reader != null && observerId != null) tileReadContext(game, observerId, canSpectate) else null,
        )
    }

    /**
     * 依已決定的讀取範圍裁切桌況。
     *
     * @param tableState 權威桌況。
     * @param winnerIds 手牌公開的贏家。
     * @param visibleHandPlayerIds 手牌可讀的玩家。
     * @param reader 讀取桌況、玩家與副露組件的情境。只取得公開內容時為 null。
     * @param tileReader 讀取牌面的情境。只取得公開內容時為 null。
     * @return 裁切後的快照。
     */
    private fun cut(
        tableState: TableState,
        winnerIds: Set<Uuid>,
        visibleHandPlayerIds: Set<Uuid>,
        reader: ComponentReadContext?,
        tileReader: TileReadContext?,
    ): TableStateSnapshot {
        val module = moduleRegistry.getModule(tableState.config)
        val snapshot = tableState.toSnapshot(visibleHandPlayerIds)
        val authoritativePlayers = tableState.players.associateBy { it.id }
        val tableViews = if (reader != null) {
            componentRegistry.project(
                context = ComponentProjectionContext(
                    ruleModuleId = module.id,
                    tableState = tableState,
                    ownerType = BuiltInComponentOwners.TABLE,
                    owner = tableState,
                    reader = reader,
                ),
                components = tableState.components,
            )
        } else {
            ComponentViewSet.EMPTY
        }
        val tiles = if (reader != null) resolveTiles(tableState) else emptyList()
        val byId = tiles.associateBy { it.area.tile.id }
        fun projectTile(tile: IdentifiedTileSnapshot): IdentifiedTileSnapshot = tile.copy(
            face = tileReader?.let { byId[tile.id]?.faceViewFor(it, module.id, tableState, componentRegistry) },
        )
        val projected = snapshot.mapTiles(::projectTile)
        return projected.copy(
            componentViews = tableViews,
            publicTileIds = tiles.filter { it.canRead(TileReadContext.Public(winnerIds)) }.mapTo(mutableSetOf()) { it.area.tile.id },
            tilePoseStates = tiles.filter {
                it.pose != defaultTileRegionComponents(tableState, it.area)[BuiltInTileComponents.POSE]
            }.map { TilePoseState(it.area.tile.id, it.pose) }.sortedBy { it.tileId.toString() },
            players = projected.players.map { playerSnapshot ->
                val player = checkNotNull(authoritativePlayers[playerSnapshot.id])
                val playerViews = if (reader != null) {
                    componentRegistry.project(
                        context = ComponentProjectionContext(
                            ruleModuleId = module.id,
                            tableState = tableState,
                            ownerType = BuiltInComponentOwners.PLAYER,
                            owner = player,
                            reader = reader,
                        ),
                        components = player.components,
                    )
                } else {
                    ComponentViewSet.EMPTY
                }
                playerSnapshot.copy(
                    componentViews = playerViews,
                    hand = playerSnapshot.hand.copy(
                        melds = playerSnapshot.hand.melds.map { meldSnapshot ->
                            val meld = player.hand.melds.single { it.id == meldSnapshot.id }
                            val views = if (reader != null) {
                                componentRegistry.project(
                                    context = ComponentProjectionContext(
                                        ruleModuleId = module.id,
                                        tableState = tableState,
                                        ownerType = BuiltInComponentOwners.MELD,
                                        owner = meld,
                                        reader = reader,
                                    ),
                                    components = meld.components,
                                )
                            } else {
                                ComponentViewSet.EMPTY
                            }
                            meldSnapshot.copy(componentViews = views)
                        },
                    ),
                )
            },
        )
    }

    override fun tileFacesFor(
        game: Game,
        observerId: Uuid,
        tileIds: Collection<Uuid>,
    ): Map<Uuid, TileFaceView> {
        val canObserve = game.tableState.players.any { it.id == observerId } || game.canSpectate()
        if (!canObserve) return emptyMap()
        return readableFaces(game.tableState, tileReadContext(game, observerId, game.canSpectate()), tileIds)
    }

    override fun publicTileFaces(tableState: TableState, tileIds: Collection<Uuid>): Map<Uuid, TileFaceView> = readableFaces(tableState, TileReadContext.Public(tableState.winnerPlayerIds()), tileIds)

    /**
     * 以同一份解算結果裁切指定牌張。讀取者看不到的牌不列入結果。
     *
     * @param tableState 目前權威桌況。
     * @param reader 已決定的讀取情境。
     * @param tileIds 要讀取的牌張。
     * @return 讀取者可知的牌面與特徵。
     */
    private fun readableFaces(
        tableState: TableState,
        reader: TileReadContext,
        tileIds: Collection<Uuid>,
    ): Map<Uuid, TileFaceView> {
        val wanted = tileIds.toSet()
        if (wanted.isEmpty()) return emptyMap()
        val moduleId = moduleRegistry.getModule(tableState.config).id
        return resolveTiles(tableState)
            .filter { it.area.tile.id in wanted }
            .mapNotNull { resolved -> resolved.faceViewFor(reader, moduleId, tableState, componentRegistry)?.let { resolved.area.tile.id to it } }
            .toMap()
    }

    /**
     * 解算所有牌區的組件。規則描述無效時依規則契約錯誤處理。
     *
     * @param tableState 目前權威桌況。
     * @return 合併後的逐張組件。
     */
    private fun resolveTiles(tableState: TableState): List<ResolvedTileComponents> = try {
        moduleRegistry.getModule(tableState.config).resolveTileComponents(tableState, componentRegistry)
    } catch (invalid: IllegalArgumentException) {
        violation(invalid.message ?: "Invalid tile components")
    }

    /**
     * 讀取者可看到哪些玩家的手牌：參與者看自己與和牌者，旁觀者依觀戰設定。
     *
     * @param game 權威遊戲。
     * @param observerId 讀取者識別碼。
     * @param canSpectate 非參與者是否取得旁觀內容。
     * @return 手牌可讀的玩家識別碼。
     */
    private fun visibleHandPlayerIds(game: Game, observerId: Uuid, canSpectate: Boolean): Set<Uuid> {
        val playerIds = game.tableState.players.mapTo(linkedSetOf()) { it.id }
        val winnerIds = game.tableState.winnerPlayerIds(game.winContinuationPending())
        if (observerId in playerIds) return winnerIds + observerId
        return when {
            !canSpectate -> emptySet()
            game.flowConfig.spectatorHandVisibility == SpectatorHandVisibility.REVEALED -> playerIds
            else -> winnerIds
        }
    }

    /** 對局是否允許非參與者旁觀。 */
    private fun Game.canSpectate(): Boolean = flowConfig.spectatingPolicy == SpectatingPolicy.ENABLED

    /**
     * 建立參與者或旁觀者的牌張讀取情境。
     *
     * @param game 權威遊戲。
     * @param observerId 讀取者識別碼。
     * @param canSpectate 非參與者是否取得旁觀內容。
     * @return 對應的讀取情境。
     */
    private fun tileReadContext(game: Game, observerId: Uuid, canSpectate: Boolean): TileReadContext = if (game.tableState.players.any { it.id == observerId }) {
        TileReadContext.Player(observerId, game.tableState.winnerPlayerIds(game.winContinuationPending()))
    } else {
        TileReadContext.Spectator(observerId, visibleHandPlayerIds(game, observerId, canSpectate))
    }

    /** 以規則契約錯誤中止投影，避免輸出錯誤的公開範圍。 */
    private fun violation(diagnostic: String): Nothing = throw RuleContractViolationException(
        reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
        diagnostic = diagnostic,
    )
}
