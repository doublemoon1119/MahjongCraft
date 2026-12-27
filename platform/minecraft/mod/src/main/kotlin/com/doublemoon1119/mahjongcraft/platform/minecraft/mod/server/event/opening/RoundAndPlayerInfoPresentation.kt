package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresentationFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPresenter
import kotlin.uuid.Uuid

/**
 * 交付桌面中央的局況、桌面局況面板與各座位的玩家資訊。
 *
 * @property moduleRegistry 解析對局採用的規則模組。
 * @property roundInfoLineDisplayRegistry 依規則模組建立局況行。
 * @property roundInfoPresenter 桌面中央局況顯示的實際呈現邏輯。
 * @property tableStatusPresenter 桌面局況面板的呈現邏輯。
 * @property aiDisplayNames 以當場角色描述及房間順序解析 AI 名稱。
 * @property playerIdentities 真人最後已知普通名稱來源。
 * @property playerInfoPresenter 座位玩家資訊的呈現邏輯。
 */
class RoundAndPlayerInfoPresentation(
    private val moduleRegistry: MahjongModuleRegistry,
    private val roundInfoLineDisplayRegistry: RoundInfoLineDisplayRegistry,
    private val roundInfoPresenter: MahjongRoundInfoPresenter,
    private val tableStatusPresenter: TableStatusPresenter,
    private val aiDisplayNames: ServerAiPlayerDisplayNameResolver,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val playerInfoPresenter: MahjongPlayerInfoPresenter,
) {
    /**
     * 交付局況與玩家資訊。開局擲骰揭示完成後也會使用這個共用路徑。
     *
     * @param gameId 桌子識別碼。
     * @param game 確認過屬於這一場的對局，提供 AI 名單與玩家名稱。
     * @param resolved 已解析的桌子與世界。
     * @param tableState 要顯示的局況。
     */
    fun present(gameId: Uuid, game: Game, resolved: ResolvedTableContext, tableState: TableState) {
        val ruleModuleId = moduleRegistry.getModule(tableState.config).id
        val lines = roundInfoLineDisplayRegistry.buildLines(ruleModuleId, tableState)
        roundInfoPresenter.present(
            presentation = MahjongRoundInfoPresentation(
                tableId = gameId,
                matchId = game.matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                lines = lines,
                maximumFaceUpWallTiles = roundInfoLineDisplayRegistry.maximumFaceUpWallTiles(ruleModuleId, tableState),
            ),
        )
        presentTableStatus(gameId, game, resolved, tableState)
        val module = moduleRegistry.getModule(game.tableState.config)
        val playerInfo = MahjongPlayerInfoPresentationFactory.create(game.tableState, game.matchId, module, game.aiPlayerIds) { player ->
            if (game.isAi(player.id)) aiDisplayNames.resolve(game, player.id) else playerIdentities.resolveKnownName(player.id)
        }
        playerInfoPresenter.present(playerInfo, resolved.location, resolved.facing)
    }

    /**
     * 只交付桌面局況面板。接手存檔中的桌面時使用，讓沒有面板的舊存檔也補上。
     *
     * @param gameId 桌子識別碼。
     * @param game 確認過屬於這一場的對局。
     * @param resolved 已解析的桌子與世界。
     * @param tableState 要顯示的局況。
     */
    fun presentTableStatus(gameId: Uuid, game: Game, resolved: ResolvedTableContext, tableState: TableState) {
        val lines = roundInfoLineDisplayRegistry.buildTableLines(moduleRegistry.getModule(tableState.config).id, tableState)
        tableStatusPresenter.present(
            presentation = TableStatusPresentation(
                tableId = gameId,
                matchId = game.matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                content = TableStatusContent.of(tableState, lines),
            ),
        )
    }
}
