package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerState
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.serverDecisionKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.selectFirstHotbarSlot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestPacketRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.findManagedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import org.koin.core.context.GlobalContext
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在真實的收送路徑上確認：同一個 ID 的桌子在舊桌移除送出之前重新登記時，客戶端先套用舊桌的移除，再收到新桌的內容。
 *
 * - 開始時中止本機玩家參與中的對局並離開房間，不依賴之前的步驟留下的狀態。
 * - 使用範例模組的單格麻將桌。內建桌子的擺牌層就是桌子自己的上層，不會被擋住；單格桌子的擺牌層是空氣，可以放方塊擋住。
 *   用戶端自動測試一律在含範例模組的版本執行。
 * - 每一輪先在擺牌層放一個方塊、裝上除錯掛鉤，再以非玩家的方式拆掉舊桌的控制方塊；清理確定移除後，掛鉤在移除排入之前擋住它。
 *   擋住期間在同一位置放回控制方塊並沿用同一個 ID，成為新桌；本機玩家建立新桌的房間、右鍵新桌要求開啟畫面，再加入一位 AI。
 *   新桌是被擋住的等待房間，伺服器會送出它的阻擋標示。
 * - 放行後以伺服器送出的封包順序確認：這張桌子第一個封包是移除，新桌的角色外觀與房間內容在移除之後，開啟回覆在房間內容之後，
 *   阻擋標示在移除之後，期間沒有清除標示。客戶端開著新桌的房間畫面，持有新桌的房間、AI 角色，阻擋標示正好是那一個方塊。
 * - 第一輪的舊桌是開著房間畫面的等待房間，在同一個伺服器工作內拆掉並放回，客戶端的桌子方塊一直都在：擋住期間畫面與房間都還在，
 *   放行後舊畫面關掉、換成新桌的房間畫面。
 * - 第二輪的舊桌是本機玩家與三位 AI 的對局，決策時限拉長：擋住期間客戶端仍有舊局的視圖，操作提示、計時與自動操作都跟換桌前
 *   相同；放行後全部清掉。
 * - 清掉阻擋、讓第二輪的新桌開局，確認本機玩家收到第一個操作提示與計時。
 * - 保留政策下以非玩家的方式拆掉對局中的桌子：對局留著、場地不可用、桌上的牌清掉、決策計時暫停寫回。放回同一個 ID 的桌子後
 *   場地重建：同一局、同一個桌況，牌的數量與拆掉前相同，計時恢復，本機玩家仍收到同一個操作提示。
 * - 同樣的保留政策下載入血戰到底的場景並自摸，和牌演出一排定就拆掉桌子：放回後贏家的手牌已經蓋好、牌的數量與拆掉前相同，
 *   沒有還在播放或隱形的牌，其他玩家繼續打牌。
 * - 最後中止這一局，在東邊兩格（兩張桌子的搜尋範圍重疊）複製一張同 ID 的桌子；複製的桌子登記後開局，確認有些牌也在舊桌附近，
 *   再以非玩家的方式拆掉原位置的舊桌：複製的桌子仍是同一個位置登記項目、同一局還在、它的牌一張都沒被移除。之後中止對局並移除
 *   複製的桌子。
 */
internal object AutotestTableReplacementStep : AutotestStep {
    override val id: String = "table-replacement"

    override suspend fun run(context: AutotestContext) {
        if (!endPlayerMatches(context)) return
        if (!leaveRooms(context)) return
        val tableId = placeTableWithRoom(context) ?: return
        val firstObstruction = obstructTable(context) ?: return
        val oldScreen = openWaitingRoomScreen(context, tableId) ?: return
        if (!replace(context, tableId, OldTable.WaitingRoom(oldScreen, serverAiIds(context, tableId)), firstObstruction)) return
        if (!clearObstruction(context, tableId, firstObstruction)) return
        if (!startMatch(context, tableId)) return
        val match = OldTable.Match(promptKey = prompts().prompt?.decisionKey, timer = timers().state, control = automaticControl().snapshot())
        val secondObstruction = obstructTable(context) ?: return
        if (!replace(context, tableId, match, secondObstruction)) return
        if (!clearObstruction(context, tableId, secondObstruction)) return
        if (!startMatch(context, tableId)) return
        if (!pauseAndRebuildRetainedTable(context, tableId)) return
        if (!rebuildDuringWinPresentation(context, tableId)) return
        if (!removeStaleCopy(context, tableId)) return
        cleanUp(context, tableId)
    }

    /**
     * 保留政策下拆掉 [TABLE] 的對局中桌子，確認暫停；放回同一個 ID 的桌子，確認重建後同一局繼續。結束時還原伺服器設定。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 每一項都成立時為 true。
     */
    private suspend fun pauseAndRebuildRetainedTable(context: AutotestContext, tableId: Uuid): Boolean {
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        return retainingTables(context) {
            val promptKey = context.currentPrompt?.decisionKey
            val before = context.onServer { server ->
                Triple(server.overworld().getBlockState(TABLE), AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId], managedTiles(server, tableId).size)
            }
            val (placedState, game, tileCount) = before
            if (!context.check("The retained match lays out its tiles", game != null && tileCount > 0 && promptKey != null, "game ${game != null}, tiles $tileCount, prompt $promptKey")) return false
            val match = checkNotNull(game)
            context.onServer { server -> server.overworld().setBlock(TABLE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL) }
            val paused = context.waitUntil {
                context.onServer { server ->
                    val services = AutotestWorldServices.services(server)
                    val current = services.authoritativeStore.state.value.games[tableId]
                    services.tableSourceRegistry.get(tableId) is TableSource.Missing &&
                        current?.tableState == match.tableState &&
                        playerId in current.interruptedBaseByPlayerId &&
                        services.decisionTimerManager.getStatuses(tableId).isEmpty() &&
                        managedTiles(server, tableId).isEmpty()
                }
            }
            if (!context.check("Removing the retained table keeps the match, clears its tiles and pauses its timers", paused, describeSource(context, tableId))) return false
            context.onServer { server -> placeReplacement(server, tableId, placedState) }
            val rebuilt = context.waitUntil {
                context.onServer { server ->
                    val services = AutotestWorldServices.services(server)
                    services.tableSourceRegistry.get(tableId) is TableSource.Ready &&
                        services.authoritativeStore.state.value.games[tableId]?.let { it.matchId == match.matchId && it.tableState == match.tableState } == true &&
                        services.decisionTimerManager.getStatuses(tableId)[playerId] != null &&
                        managedTiles(server, tableId).size == tileCount
                }
            }
            if (!context.check("The returned table is rebuilt with the same match and tiles and its timers resume", rebuilt, describeSource(context, tableId))) return false
            context.check("The player still has the same decision after the rebuild", awaitDecision(context, tableId) && context.currentPrompt?.decisionKey == promptKey, "prompt ${context.currentPrompt?.decisionKey} (was $promptKey)")
        }
    }

    /**
     * 在保留失去桌子的對局的政策下執行 [block]，結束時還原伺服器設定。
     *
     * @param context 自動測試的環境。
     * @param block 要執行的檢查。
     * @return [block] 的結果。
     */
    private suspend inline fun retainingTables(context: AutotestContext, block: () -> Boolean): Boolean {
        val configState = context.onServer { server -> AutotestWorldServices.services(server).configState }
        val original = configState.current
        context.onServer { configState.replace(original.copy(orphanedTablePolicy = OrphanedTablePolicy.KEEP_AND_WARN)) }
        return try {
            block()
        } finally {
            withContext(NonCancellable) { context.onServer { configState.replace(original) } }
        }
    }

    /**
     * 保留政策下，在和牌演出播放途中拆掉 [TABLE] 的桌子再放回，確認重建後的牌桌是演出結束的樣子，而且對局繼續。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 每一項都成立時為 true。
     */
    private suspend fun rebuildDuringWinPresentation(context: AutotestContext, tableId: Uuid): Boolean {
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        if (!context.runCheckedCommand("${MinecraftModMetadata.MOD_ID} debug scenario load $CONTINUING_WIN_SCENARIO_ID")) return false
        val tsumo = context.waitForAction(BuiltInGameActionIds.TSUMO, tableId)
        if (!context.check("Tsumo is offered before the rebuild", tsumo != null, context.offeredActions()) || tsumo == null) return false
        return retainingTables(context) {
            val removal = CompletableDeferred<WinRemoval>()
            context.onServer {
                AutotestWorldServices.debug().winPresentationProbe.afterNextWinInstalled(tableId) { server ->
                    val level = server.overworld()
                    val busyUntil = (level.getBlockEntity(TABLE) as? MahjongTableController)?.mahjongTableState?.continuingWinPresentationBusyUntilGameTime
                    val removed = WinRemoval(
                        placedState = level.getBlockState(TABLE),
                        game = AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId],
                        tileCount = managedTiles(server, tableId).size,
                        playing = busyUntil != null && busyUntil > level.gameTime,
                    )
                    level.setBlock(TABLE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                    removal.complete(removed)
                }
            }
            if (!context.check("Tsumo is accepted before the rebuild", context.submit(tsumo))) return false
            if (!context.check("The table is removed when the win presentation starts", context.waitUntil { removal.isCompleted })) return false
            val removed = removal.await()
            val hand = removed.game?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.tiles.orEmpty()
            val won = removed.game != null && playerId in removed.game.tableState.finishedPlayerIds && hand.isNotEmpty()
            if (!context.check("The win presentation is still playing when the table is removed", won && removed.playing, "won $won, playing ${removed.playing}")) return false
            val matchId = checkNotNull(removed.game).matchId
            val paused = context.waitUntil {
                context.onServer { server -> AutotestWorldServices.services(server).tableSourceRegistry.get(tableId) is TableSource.Missing && managedTiles(server, tableId).isEmpty() }
            }
            if (!context.check("Removing the table during the win clears its tiles", paused, describeSource(context, tableId))) return false
            context.onServer { server -> placeReplacement(server, tableId, removed.placedState) }
            val rebuilt = context.waitUntil {
                context.onServer { server ->
                    val tiles = managedTiles(server, tableId)
                    val winnerTiles = hand.map { tile -> findManagedTile(server, matchId, tile.id) }
                    AutotestWorldServices.services(server).tableSourceRegistry.get(tableId) is TableSource.Ready &&
                        winnerTiles.all { it != null && it.tilePose == MahjongTilePose.FACE_DOWN && !it.isAnimating } &&
                        tiles.none { it.isInvisible } &&
                        tiles.size == removed.tileCount
                }
            }
            if (!context.check("The rebuilt table shows the winner's hand put away and all its tiles", rebuilt, describeSource(context, tableId))) return false
            val discardsAtRemoval = removed.game.tableState.players.sumOf { it.discardPile.entries.size }
            val continued = context.waitUntil {
                val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
                game?.matchId == matchId && game.tableState.players.sumOf { it.discardPile.entries.size } > discardsAtRemoval
            }
            context.check("The others play on after the rebuild", continued, describeSource(context, tableId))
        }
    }

    /**
     * 桌子來源、對局與計時的診斷文字。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 診斷文字。
     */
    private suspend fun describeSource(context: AutotestContext, tableId: Uuid): String = context.onServer { server ->
        val services = AutotestWorldServices.services(server)
        val game = services.authoritativeStore.state.value.games[tableId]
        "source ${services.tableSourceRegistry.get(tableId)}, game ${game?.matchId}, interrupted ${game?.interruptedBaseByPlayerId?.keys}, " +
            "timers ${services.decisionTimerManager.getStatuses(tableId).keys}, tiles ${managedTiles(server, tableId).size}"
    }

    /**
     * 中止 [TABLE] 的對局，在 [COPY] 複製同 ID 的桌子並等它登記、開局，再拆掉 [TABLE] 的舊桌，確認複製的桌子不受影響。
     *
     * @param context 自動測試的環境。
     * @param tableId 兩張桌子共用的 ID。
     * @return 每一項都成立時為 true。
     */
    private suspend fun removeStaleCopy(context: AutotestContext, tableId: Uuid): Boolean {
        if (!context.check("The match before the copy returns to its room", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the match before copying the table"))) return false
        context.onServer { server -> placeReplacement(server, tableId, server.overworld().getBlockState(TABLE), COPY) }
        val moved = context.waitUntil {
            context.onServer { server -> AutotestWorldServices.services(server).tableLocationRegistry.get(tableId)?.location == locationOf(server, COPY) }
        }
        if (!context.check("The copied table registers at its own position", moved)) return false
        if (!startMatch(context, tableId)) return false
        val before = context.onServer { server ->
            val services = AutotestWorldServices.services(server)
            Triple(services.tableLocationRegistry.get(tableId), services.authoritativeStore.state.value.games[tableId]?.matchId, managedTiles(server, tableId))
        }
        val (entryBefore, matchBefore, tilesBefore) = before
        // 舊桌附近也找得到的牌：只有排除目前那張桌子找得到的實體，這些牌才會留下。
        val sharedTiles = tilesBefore.filter { tile -> tile.boundingBox.intersects(AABB(TABLE).inflate(SHARED_TILE_RADIUS)) }
        if (!context.check("The copied table's match has tiles next to the old table", sharedTiles.isNotEmpty(), "tiles ${tilesBefore.size}")) return false
        context.onServer { server -> server.overworld().setBlock(TABLE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL) }
        val after = context.onServer { server ->
            val services = AutotestWorldServices.services(server)
            val remaining = managedTiles(server, tableId).map { it.uuid }.toSet()
            listOf(
                services.tableLocationRegistry.get(tableId) === entryBefore,
                matchBefore != null && services.authoritativeStore.state.value.games[tableId]?.matchId == matchBefore,
                server.overworld().getBlockEntity(COPY) is MahjongTableController,
                remaining.containsAll(tilesBefore.map { it.uuid }),
            )
        }
        return context.check(
            name = "Removing the stale table keeps the copy's location, match, block and tiles",
            passed = after.all { it },
            detail = "location, match, block, tiles: $after",
        )
    }

    /**
     * 找出兩張桌子附近屬於這個 ID 的牌。
     *
     * @param server 伺服器。
     * @param tableId 桌子 ID。
     * @return 還在世界中的牌。
     */
    private fun managedTiles(server: MinecraftServer, tableId: Uuid): List<MahjongTileEntity> = server.overworld().getEntitiesOfClass(
        MahjongTileEntity::class.java,
        AABB(TABLE).minmax(AABB(COPY)).inflate(TILE_SEARCH_RADIUS),
    ) { tile -> !tile.isRemoved && tile.managedTableId == tableId }

    /**
     * 主世界中一格的桌子位置。
     *
     * @param server 伺服器。
     * @param pos 方塊位置。
     * @return 桌子位置。
     */
    private fun locationOf(server: MinecraftServer, pos: BlockPos): TableLocation = TableLocation(server.overworld().dimension().keyId.toString(), pos.x, pos.y, pos.z)

    /**
     * 中止本機玩家參與中的對局，讓那些桌子回到房間，之後由 [leaveRooms] 離開。在對局中的玩家不能在別的桌子建立房間。
     *
     * @param context 自動測試的環境。
     * @return 每一局都回到房間時為 true。
     */
    private suspend fun endPlayerMatches(context: AutotestContext): Boolean {
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val tables = context.onServer { server ->
            AutotestWorldServices.services(server).authoritativeStore.state.value.games
                .filterValues { game -> game.tableState.players.any { it.id == playerId } }
                .keys
        }
        return tables.all { tableId ->
            context.check(
                name = "The player's match at $tableId returns to its room",
                passed = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the player's match before replacing a table"),
            )
        }
    }

    /**
     * 以真的離開封包離開本機玩家所在的房間。
     *
     * @param context 自動測試的環境。
     * @return 本機玩家已不在任何房間時為 true。
     */
    private suspend fun leaveRooms(context: AutotestContext): Boolean {
        val json = GlobalContext.get().get<NetworkJson>()
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        context.onServer { server -> roomsWith(server, playerId) }.forEach { venue -> MahjongChannels.roomAction.sendToServer(json, RoomActionDto.Leave(venue.toString())) }
        return context.check("The player is in no room", context.waitUntil { context.onServer { server -> roomsWith(server, playerId).isEmpty() } })
    }

    /**
     * 放一張新的麻將桌，右鍵取得 ID，建立房間並加入一位 AI，等客戶端持有房間與 AI 角色。
     *
     * @param context 自動測試的環境。
     * @return 桌子 ID；任何一步失敗時為 null。
     */
    private suspend fun placeTableWithRoom(context: AutotestContext): Uuid? {
        val client = context.client
        val player = checkNotNull(client.player)
        if (!context.teleport(x = TABLE.x + 0.5, y = -60.0, z = TABLE.z - 2.5, yaw = 0f, pitch = 30f)) return null
        player.selectFirstHotbarSlot()
        if (!context.clearInventory()) return null
        if (!context.runCheckedCommand("give @s $TABLE_ITEM")) return null
        if (!context.check("Holding a one-block table", context.waitUntil { BuiltInRegistries.ITEM.getKey(player.mainHandItem.item).toString() == TABLE_ITEM })) return null
        val below = TABLE.below()
        val placement = client.gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false))
        var registered: Uuid? = null
        val placed = context.waitUntil {
            isTableAt(context) && context.onServer { server -> registeredTableId(server) }.also { registered = it } != null
        }
        if (!checkWithTable(context, "The server places and registers the table to replace", placed, "local placement $placement, table $registered")) return null
        val tableId = checkNotNull(registered)
        if (!context.clearInventory()) return null
        client.setScreen(null)
        val use = rightClickTable(context)
        val opened = context.waitUntil { (client.screen as? RoomScreen)?.tableId == tableId }
        val screenDetail = "expected $tableId, local use $use, screen ${screenTableId(client.screen)}"
        if (!checkWithTable(context, "Right-clicking the table opens its room screen", opened, screenDetail)) return null
        client.setScreen(null)
        val koin = GlobalContext.get()
        MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.Create(tableId.toString()))
        val inRoom = context.waitUntil { koin.get<ClientMahjongStateStore>().roomSnapshot(tableId)?.isInRoom == true }
        if (!context.check("The player creates a room at the table", inRoom)) return null
        if (!context.runCheckedCommand("${MinecraftModMetadata.MOD_ID} room ai add")) return null
        val withCharacter = context.waitUntil { characterPlayers(tableId) == serverAiIds(context, tableId) && characterPlayers(tableId).isNotEmpty() }
        return tableId.takeIf { context.check("The client has the room's AI character", withCharacter, "client ${characterPlayers(tableId)}, server ${serverAiIds(context, tableId)}") }
    }

    /**
     * 右鍵等待中的桌子打開它的房間畫面，並等客戶端收到它的阻擋標示。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 打開的房間畫面；任何一步失敗時為 null。
     */
    private suspend fun openWaitingRoomScreen(context: AutotestContext, tableId: Uuid): Screen? {
        val client = context.client
        if (!context.check("The waiting table shows its marker", context.waitUntil { obstructions().isObstructed(tableId) })) return null
        rightClickTable(context)
        val opened = context.waitUntil { (client.screen as? RoomScreen)?.tableId == tableId }
        return client.screen.takeIf { context.check("Right-clicking the waiting table opens its room screen", opened, "screen ${client.screen}") }
    }

    /**
     * 拉長決策時限、補滿 AI 讓桌子開局，等本機玩家收到第一個操作提示，並確認客戶端持有這一局的視圖、自動操作與跟伺服器一致的計時。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 每一項都成立時為 true。
     */
    private suspend fun startMatch(context: AutotestContext, tableId: Uuid): Boolean {
        context.client.setScreen(null)
        val current = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId]?.gameConfig }
        if (!context.check("The room has a config", current != null)) return false
        val config = checkNotNull(current).let { it.copy(flowConfig = it.flowConfig.copy(timeControl = ActionTimeControl.VeryLong)) }
        if (!context.applyRoomSettings(tableId, config, "The room waits long for decisions")) return false
        if (!fillWithAi(context, tableId)) return false
        if (!context.runCheckedCommand("${MinecraftModMetadata.MOD_ID} debug room start 0")) return false
        if (!context.check("The table starts a match", context.waitUntil { AutotestWorldServices.services().gameRepository.getGame(tableId) != null })) return false
        if (!context.check("The player receives the match's first decision", awaitDecision(context, tableId), "client ${context.currentPrompt?.decisionKey}")) return false
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val phase = AutotestWorldServices.services().decisionTimerManager.getStatuses(tableId)[playerId]?.phase
        val states = GlobalContext.get().get<ClientMahjongStateStore>()
        val timer = timers().state
        val held = states.gameSnapshot(tableId) != null &&
            timer?.gameId == tableId &&
            phase != null &&
            timer.phase == phase &&
            automaticControl().snapshot()?.gameId == tableId
        val detail = "game ${states.gameSnapshot(tableId) != null}, timer ${timer?.gameId} ${timer?.phase}, server $phase, automatic control ${automaticControl().snapshot()?.gameId}"
        return context.check("The client holds the match's view, automatic control and the server's timer", held, detail)
    }

    /**
     * 在擺牌層放一個石頭。對局中的桌子不送阻擋標示；等待房間會收到標示。
     *
     * @param context 自動測試的環境。
     * @return 放石頭的位置；失敗時為 null。
     */
    private suspend fun obstructTable(context: AutotestContext): BlockPos? {
        val cell = context.onServer { server -> MahjongTables.playSpaceCells(TABLE).firstOrNull { server.overworld().getBlockState(it).isAir } }
        if (!context.check("The play space has an empty cell", cell != null)) return null
        val stone = checkNotNull(cell)
        return stone.takeIf { context.runCheckedCommand("setblock ${stone.x} ${stone.y} ${stone.z} minecraft:stone") }
    }

    /**
     * 關掉畫面、拿掉擋住擺牌層的石頭，等客戶端清掉阻擋標示。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @param obstruction 石頭的位置。
     * @return 每一項都成立時為 true。
     */
    private suspend fun clearObstruction(context: AutotestContext, tableId: Uuid, obstruction: BlockPos): Boolean {
        context.client.setScreen(null)
        if (!context.runCheckedCommand("setblock ${obstruction.x} ${obstruction.y} ${obstruction.z} minecraft:air")) return false
        return context.check("The client clears the marker", context.waitUntil { !obstructions().isObstructed(tableId) })
    }

    /**
     * 擋住舊桌的移除、換上沿用同一個 ID 的新桌，放行後確認客戶端與封包順序。
     *
     * @param context 自動測試的環境。
     * @param tableId 舊桌與新桌共用的 ID。
     * @param old 舊桌的情況與擋住期間要確認的內容。
     * @param obstruction 擋住擺牌層的石頭位置，新桌的標示只有這一格。
     * @return 每一項都成立時為 true。
     */
    private suspend fun replace(context: AutotestContext, tableId: Uuid, old: OldTable, obstruction: BlockPos): Boolean {
        val recorder = context.onServer { _ ->
            AutotestPacketRecorder(checkNotNull(context.client.player).uuid, RECORDED_CHANNELS).also { it.install() }
        }
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var heldAt = 0
        val previous = context.onServer { server ->
            val sender = AutotestWorldServices.services(server).observerViewSender
            sender.beforeRemovalSent.also { earlier ->
                sender.beforeRemovalSent = { removedId ->
                    if (removedId == tableId) {
                        if (!reached.isCompleted) {
                            heldAt = recorder.packets.size
                            reached.complete(Unit)
                        }
                        release.await()
                    }
                    earlier?.invoke(removedId)
                }
            }
        }
        try {
            if (!replaceTableWhileRemovalIsHeld(context, tableId, reached, old)) return false
            release.complete(Unit)
            return checkReplacementArrival(context, tableId, recorder, heldAt, old, obstruction)
        } finally {
            release.complete(Unit)
            withContext(NonCancellable) {
                context.onServer { server ->
                    AutotestWorldServices.services(server).observerViewSender.beforeRemovalSent = previous
                    recorder.uninstall()
                }
            }
        }
    }

    /**
     * 拆掉控制方塊、等移除被擋住，在同一位置放回沿用同一個 ID 的桌子，建立房間、右鍵要求開啟畫面並加入 AI。
     *
     * - 舊桌是等待房間時，拆掉與放回在同一個伺服器工作內完成，客戶端看到的桌子方塊一直都在；房間畫面在桌子方塊消失時會自己
     *   關掉，這樣舊畫面只會因為移除而關閉。
     * - 舊桌是對局時，拆掉後等伺服器清掉舊的房間與對局，再放回新桌。
     * - 加入 AI 的指令在右鍵之後經同一條連線送出，伺服器處理它時已處理過右鍵。
     * - 擋住期間客戶端仍持有舊桌的內容：新桌的內容排在移除之後。舊桌是對局時，提示與倒數在桌子消失時已因暫停收起。
     *
     * @param context 自動測試的環境。
     * @param tableId 舊桌與新桌共用的 ID。
     * @param reached 移除被擋住時完成。
     * @param old 舊桌的情況。
     * @return 每一步都成功時為 true。
     */
    private suspend fun replaceTableWhileRemovalIsHeld(context: AutotestContext, tableId: Uuid, reached: CompletableDeferred<Unit>, old: OldTable): Boolean {
        val client = context.client
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val placedState = context.onServer { server -> server.overworld().getBlockState(TABLE) }
        val sameTick = old is OldTable.WaitingRoom
        if (sameTick) {
            context.onServer { server ->
                server.overworld().setBlock(TABLE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                placeReplacement(server, tableId, placedState)
            }
        } else if (!context.runCheckedCommand("setblock ${TABLE.x} ${TABLE.y} ${TABLE.z} minecraft:air")) {
            return false
        }
        if (!context.check("The committed removal is held before it is queued", context.waitUntil { reached.isCompleted })) return false
        val removed = context.waitUntil {
            context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.let { it.rooms[tableId] == null && it.games[tableId] == null } }
        }
        if (!context.check("The server removes the old room and its match", removed)) return false
        if (!sameTick) context.onServer { server -> placeReplacement(server, tableId, placedState) }
        val registered = context.waitUntil {
            context.onServer { server -> AutotestWorldServices.services(server).tableLocationRegistry.get(tableId) != null } && isTableAt(context)
        }
        if (!context.check("The replacement table registers the same ID", registered)) return false
        val koin = GlobalContext.get()
        MahjongChannels.roomAction.sendToServer(koin.get<NetworkJson>(), RoomActionDto.Create(tableId.toString()))
        val created = context.waitUntil { context.onServer { server -> roomsWith(server, playerId) == listOf(tableId) } }
        if (!context.check("The player creates a room at the replacement table", created)) return false
        rightClickTable(context)
        context.runClientCommand("${MinecraftModMetadata.MOD_ID} room ai add")
        val aiAdded = context.waitUntil { serverAiIds(context, tableId).size == 1 }
        if (!context.check("The replacement room has an AI after the right-click", aiAdded)) return false
        val states = koin.get<ClientMahjongStateStore>()
        return when (old) {
            is OldTable.WaitingRoom -> {
                val stillOld = client.screen === old.screen && states.roomSnapshot(tableId)?.aiPlayerIds?.toSet() == old.aiIds
                context.check("While the removal is held the client keeps the old room and its screen", stillOld, "screen ${client.screen}, room ${states.roomSnapshot(tableId)?.aiPlayerIds}")
            }
            is OldTable.Match -> {
                // 桌子消失時先暫停計時並收起提示與倒數，之後才排入移除；擋住期間沒有其他東西會收起它們。
                val withdrawn = old.promptKey != null &&
                    old.timer?.gameId == tableId &&
                    context.waitUntil { prompts().prompt == null && timers().state == null }
                val withdrawnDetail = "prompt ${prompts().prompt?.decisionKey} (was ${old.promptKey}), timer ${timers().state} (was ${old.timer})"
                if (!context.check("The disappearing table withdraws the old prompt and timer before its removal", withdrawn, withdrawnDetail)) return false
                val stillOld = states.gameSnapshot(tableId) != null && old.control?.gameId == tableId && automaticControl().snapshot() == old.control
                val detail = "game ${states.gameSnapshot(tableId) != null}, automatic control ${automaticControl().snapshot()} (was ${old.control})"
                context.check("While the removal is held the client keeps the old match and automatic control", stillOld, detail)
            }
        }
    }

    /**
     * 在 [pos] 放回控制方塊、寫回 [tableId]，並以放置流程觸發位置登記。登記完成由呼叫端另外等待。
     *
     * @param server 整合伺服器。
     * @param tableId 沿用的桌子 ID。
     * @param placedState 舊桌的方塊狀態。
     * @param pos 放置的位置。
     */
    private fun placeReplacement(server: MinecraftServer, tableId: Uuid, placedState: BlockState, pos: BlockPos = TABLE) {
        val level = server.overworld()
        level.setBlock(pos, placedState, Block.UPDATE_ALL)
        checkNotNull(level.getBlockEntity(pos) as? MahjongTableController).mahjongTableState.restore(
            tableId = tableId,
            presentationBusyUntilGameTime = 0L,
            continuingWinPresentationBusyUntilGameTime = 0L,
            presentedMatchId = null,
        )
        placedState.block.setPlacedBy(level, pos, placedState, null, ItemStack.EMPTY)
    }

    /**
     * 放行後確認客戶端的狀態與伺服器送出的順序。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @param recorder 記下送給本機玩家的封包。
     * @param heldAt 移除被擋住時已記下的封包數。
     * @param old 舊桌的情況。
     * @param obstruction 擋住擺牌層的石頭位置。
     * @return 每一項都成立時為 true。
     */
    private suspend fun checkReplacementArrival(
        context: AutotestContext,
        tableId: Uuid,
        recorder: AutotestPacketRecorder,
        heldAt: Int,
        old: OldTable,
        obstruction: BlockPos,
    ): Boolean {
        val client = context.client
        val states = GlobalContext.get().get<ClientMahjongStateStore>()
        val newAi = serverAiIds(context, tableId)
        val oldScreen = (old as? OldTable.WaitingRoom)?.screen
        val arrived = context.waitUntil {
            client.screen !== oldScreen &&
                (client.screen as? RoomScreen)?.tableId == tableId &&
                states.roomSnapshot(tableId)?.aiPlayerIds?.toSet() == newAi &&
                characterPlayers(tableId) == newAi &&
                obstructions().isObstructed(tableId) &&
                markerCells() == setOf(obstruction)
        }
        val detail = "screen ${client.screen}, room ${states.roomSnapshot(tableId)?.aiPlayerIds}, characters ${characterPlayers(tableId)}, new AI $newAi, " +
            "table marker ${obstructions().isObstructed(tableId)}, marker ${markerCells()}, stone $obstruction"
        if (!context.check("The client shows a new room screen for the replacement room with its AI character and marker", arrived, detail)) return false
        if (old is OldTable.Match) {
            val prompts = prompts()
            val oldMatchGone = states.gameSnapshot(tableId) == null &&
                (prompts.prompt == null || prompts.gameId != tableId) &&
                timers().state?.gameId != tableId &&
                automaticControl().snapshot()?.gameId != tableId
            val leftovers = "game ${states.gameSnapshot(tableId) != null}, prompt ${prompts.gameId}, timer ${timers().state?.gameId}, automatic control ${automaticControl().snapshot()?.gameId}"
            if (!context.check("The client keeps nothing of the old match", oldMatchGone, leftovers)) return false
        }

        val json = GlobalContext.get().get<NetworkJson>()
        val packets = recorder.packets.drop(heldAt).map { decode(json, it) }.filter { it.tableId == tableId.toString() }
        val kinds = packets.map { it.kind }
        val removed = kinds.indexOf(PacketKind.REMOVED)
        val characters = kinds.indexOf(PacketKind.CHARACTERS)
        val room = kinds.indexOf(PacketKind.ROOM)
        val reply = kinds.indexOf(PacketKind.OPEN_REPLY)
        val marker = kinds.indexOf(PacketKind.MARKER)
        val ordered = removed == 0 && characters > removed && room > characters && reply > room && marker > removed
        if (!context.check("The removal arrives first, then characters, room and open reply, and the marker after the removal", ordered, "$kinds")) return false
        return context.check("No marker clear arrives after the removal", PacketKind.MARKER_CLEAR !in kinds, "$kinds")
    }

    /**
     * 一次加入一位 AI 直到房間坐滿，每次都等伺服器的房間名單多一位 AI。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 房間坐滿時為 true；房間消失或名單沒有增加時為 false。
     */
    private suspend fun fillWithAi(context: AutotestContext, tableId: Uuid): Boolean {
        while (true) {
            val room = context.onServer { server -> AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId] }
            if (!context.check("The room still exists while adding AI", room != null)) return false
            if (checkNotNull(room).isFull) return true
            val before = room.aiPlayerIds.size
            if (!context.runCheckedCommand("${MinecraftModMetadata.MOD_ID} room ai add")) return false
            val grew = context.waitUntil { serverAiIds(context, tableId).size > before }
            if (!context.check("The room gains an AI", grew, "before $before, now ${serverAiIds(context, tableId).size}")) return false
        }
    }

    /**
     * 等本機玩家收到伺服器目前等他做的操作提示。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 收到時為 true。
     */
    private suspend fun awaitDecision(context: AutotestContext, tableId: Uuid): Boolean = context.waitUntil {
        val expected = serverDecisionKey(context, tableId)
        expected != null && context.currentPrompt?.decisionKey == expected
    }

    /**
     * 中止複製的桌子的對局、離開房間並移除它，不留給之後的步驟。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     */
    private suspend fun cleanUp(context: AutotestContext, tableId: Uuid) {
        if (!context.check("The copied table's match returns to its room", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the copied table's match"))) return
        if (!leaveRooms(context)) return
        if (!context.runCheckedCommand("setblock ${COPY.x} ${COPY.y} ${COPY.z} minecraft:air")) return
        val forgotten = context.waitUntil { GlobalContext.get().get<ClientMahjongStateStore>().tableOccupancy(tableId) == null && !isTableAt(context, COPY) }
        context.check("The client forgets the copied table", forgotten)
    }

    /**
     * 解讀一份記下的封包。
     *
     * @param json 線路序列化設定。
     * @param packet 記下的封包。
     * @return 封包所屬的桌子與種類。
     */
    private fun decode(json: NetworkJson, packet: AutotestPacketRecorder.RecordedPacket): DecodedPacket = when (packet.channelId) {
        MahjongChannels.observerView.channelId -> json.decodeFromString(ObserverViewPayloadDto.serializer(), packet.payload).let { view ->
            val kind = when (view.base) {
                ObserverBaseDto.Removed -> PacketKind.REMOVED
                is ObserverBaseDto.Room -> PacketKind.ROOM
                else -> PacketKind.OTHER_VIEW
            }
            DecodedPacket(view.venueId, kind)
        }
        MahjongChannels.aiCharacterSnapshot.channelId -> DecodedPacket(json.decodeFromString(AiCharacterSyncPayload.serializer(), packet.payload).tableId, PacketKind.CHARACTERS)
        MahjongChannels.tableOccupancy.channelId -> DecodedPacket(json.decodeFromString(TableOccupancyPayloadDto.serializer(), packet.payload).tableId, PacketKind.OPEN_REPLY)
        MahjongChannels.tableSpaceObstruction.channelId -> json.decodeFromString(TableSpaceObstructionPayloadDto.serializer(), packet.payload).let { marker ->
            DecodedPacket(marker.tableId, if (marker.cells.isEmpty()) PacketKind.MARKER_CLEAR else PacketKind.MARKER)
        }
        else -> DecodedPacket(tableId = null, kind = PacketKind.OTHER_VIEW)
    }

    /** 以本機玩家的視角右鍵桌子的控制方塊。 */
    private fun rightClickTable(context: AutotestContext): InteractionResult? {
        val client = context.client
        return client.gameMode?.useItemOn(checkNotNull(client.player), InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(TABLE), Direction.UP, TABLE, false))
    }

    /** 客戶端在 [pos] 看到這個步驟的麻將桌時為 true。 */
    private fun isTableAt(context: AutotestContext, pos: BlockPos = TABLE): Boolean = BuiltInRegistries.BLOCK.getKey(checkNotNull(context.client.level).getBlockState(pos).block).toString() == TABLE_ITEM

    /**
     * 伺服器在 [TABLE] 的麻將桌已登記在這個位置時的桌子 ID。
     *
     * @param server 伺服器。
     * @return 桌子 ID；那裡沒有麻將桌，或它的位置登記不在主世界的 [TABLE] 時為 null。
     */
    private fun registeredTableId(server: MinecraftServer): Uuid? {
        val tableId = (server.overworld().getBlockEntity(TABLE) as? MahjongTableController)?.mahjongTableState?.tableId ?: return null
        val location = AutotestWorldServices.services(server).tableLocationRegistry.get(tableId)?.location ?: return null
        val atTable = location.dimensionId == server.overworld().dimension().keyId.toString() &&
            location.x == TABLE.x &&
            location.y == TABLE.y &&
            location.z == TABLE.z
        return tableId.takeIf { atTable }
    }

    /**
     * 記錄一項跟 [TABLE] 這一格有關的檢查，沒通過時在細節加上 [describeTable] 的描述。
     *
     * @param context 自動測試的環境。
     * @param name 檢查內容。
     * @param passed 是否通過。
     * @param detail 不論是否通過都記下的細節。
     * @return [passed]。
     */
    private suspend fun checkWithTable(context: AutotestContext, name: String, passed: Boolean, detail: String): Boolean = context.check(name, passed, if (passed) detail else "$detail; ${describeTable(context)}")

    /**
     * 描述 [TABLE] 這一格與本機玩家在客戶端和伺服器上的樣子，給沒通過的檢查當細節。
     *
     * - 客戶端：遊戲時間、這一格的方塊、玩家位置與主手物品。
     * - 伺服器：遊戲時間、這一格與它下面一格的方塊、有沒有實體擋住麻將桌放進這一格、桌子 ID 與位置登記、
     *   與這一格重疊的實體（種類與範圍，是讀取當下的樣子）、玩家位置、主手物品、遊戲模式，以及能否在這一格操作。
     * - 伺服器上這一格的區塊沒有載入時只記下這件事，不讀取格子內容，避免讀取本身載入區塊。
     * - 伺服器那一半在時限內讀不到或讀取時丟錯時，改記讀不到的原因，客戶端那一半照常記下。
     *
     * @param context 自動測試的環境。
     * @return 一行描述。
     */
    private suspend fun describeTable(context: AutotestContext): String {
        val client = context.client
        val clientPlayer = client.player
        val clientPart = "client time ${client.level?.gameTime}, block ${client.level?.let { blockId(it.getBlockState(TABLE)) }}, " +
            "player ${clientPlayer?.position()}, holding ${clientPlayer?.mainHandItem}"
        val serverPart = try {
            context.onServer { server -> describeServerTable(server, clientPlayer?.uuid) }
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: Exception) {
            "server state unavailable: $cause"
        }
        return "$clientPart; $serverPart"
    }

    /**
     * [describeTable] 的伺服器那一半，在伺服器執行緒上讀取。
     *
     * @param server 伺服器。
     * @param playerId 本機玩家；沒有時為 null。
     * @return 一行描述。
     */
    private fun describeServerTable(server: MinecraftServer, playerId: UUID?): String {
        val level = server.overworld()
        if (!level.isLoaded(TABLE)) return "server time ${level.gameTime}, the chunk of the cell is not loaded"
        val tableId = (level.getBlockEntity(TABLE) as? MahjongTableController)?.mahjongTableState?.tableId
        val location = tableId?.let { AutotestWorldServices.services(server).tableLocationRegistry.get(it) }
        val tableBlock = BuiltInRegistries.BLOCK.firstOrNull { blockId(it.defaultBlockState()) == TABLE_ITEM }
        val unobstructed = tableBlock?.let { level.isUnobstructed(it.defaultBlockState(), TABLE, CollisionContext.empty()) }
        val entities = level.getEntities(null as Entity?, AABB(TABLE)).map { "${EntityType.getKey(it.type)} ${it.boundingBox}" }
        val player = playerId?.let { server.playerList.getPlayer(it) }
        val playerPart = player?.let {
            "player ${it.position()}, holding ${it.mainHandItem}, mode ${it.gameMode.gameModeForPlayer}, may interact ${level.mayInteract(it, TABLE)}"
        } ?: "player missing"
        return "server time ${level.gameTime}, block ${level.getBlockState(TABLE)}, " +
            "below ${level.getBlockState(TABLE.below())}, no entity blocks a table $unobstructed, table $tableId, location $location, " +
            "entities in the cell $entities, $playerPart"
    }

    /** 方塊狀態的方塊 ID。 */
    private fun blockId(state: BlockState): String = BuiltInRegistries.BLOCK.getKey(state.block).toString()

    /** 房間畫面所屬的桌子 ID；不是房間畫面時記下畫面本身。 */
    private fun screenTableId(screen: Screen?): String = (screen as? RoomScreen)?.let { "room ${it.tableId}" } ?: screen.toString()

    /** 客戶端的決策計時。 */
    private fun timers(): ClientDecisionTimerStateStore = GlobalContext.get().get()

    /** 客戶端的操作提示。 */
    private fun prompts(): ClientDecisionPromptStore = GlobalContext.get().get()

    /** 客戶端的自動操作。 */
    private fun automaticControl(): ClientAutomaticControlUpdateCoordinator = GlobalContext.get().get()

    /** 客戶端的阻擋標示。 */
    private fun obstructions(): ClientTableSpaceObstructionStore = GlobalContext.get().get()

    /** 客戶端在主世界持有的阻擋標示格子。 */
    private fun markerCells(): Set<BlockPos> = obstructions().cellsIn(OVERWORLD).mapTo(mutableSetOf()) { BlockPos(it.x, it.y, it.z) }

    /** 客戶端持有角色外觀的 AI。 */
    private fun characterPlayers(tableId: Uuid): Set<Uuid> = GlobalContext.get().get<AiCharacterClientStateStore>().find(tableId)?.players?.keys.orEmpty()

    /** 伺服器上這張桌子房間的 AI。 */
    private suspend fun serverAiIds(context: AutotestContext, tableId: Uuid): Set<Uuid> = context.onServer { server ->
        AutotestWorldServices.services(server).authoritativeStore.state.value.rooms[tableId]?.aiPlayerIds?.toSet().orEmpty()
    }

    /**
     * 伺服器目前等本機玩家在這張桌子做的操作提示識別碼。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @return 操作提示識別碼。伺服器沒有等本機玩家操作時為 null。
     */
    private suspend fun serverDecisionKey(context: AutotestContext, tableId: Uuid): String? {
        val playerId = context.client.player?.uuid?.toKotlinUuid() ?: return null
        val services = AutotestWorldServices.services()
        val status = services.decisionTimerManager.getStatuses(tableId)[playerId] ?: return null
        val game = services.gameRepository.getGame(tableId) ?: return null
        return services.decisionPromptFactory.create(game, playerId, status.phase)?.decisionKey
    }

    /**
     * 找出權威狀態中有這位玩家的房間。
     *
     * @param server 整合伺服器。
     * @param playerId 玩家。
     * @return 房間所在的場地 UUID。
     */
    private fun roomsWith(server: MinecraftServer, playerId: Uuid): List<Uuid> = AutotestWorldServices.services(server).authoritativeStore.state.value.rooms.values.filter { playerId in it.playerIds }.map { it.id }

    /**
     * 和牌演出播放途中拆掉桌子的那一刻。
     *
     * @property placedState 拆掉前的方塊狀態。
     * @property game 當時的對局。
     * @property tileCount 拆掉前桌上的牌數。
     * @property playing 演出是否還沒播完。
     */
    private class WinRemoval(val placedState: BlockState, val game: Game?, val tileCount: Int, val playing: Boolean)

    /** 被換掉的舊桌在換桌前的情況。 */
    private sealed interface OldTable {
        /**
         * 開著房間畫面的等待房間。
         *
         * @property screen 舊桌的房間畫面。
         * @property aiIds 舊桌房間的 AI。
         */
        data class WaitingRoom(val screen: Screen, val aiIds: Set<Uuid>) : OldTable

        /**
         * 本機玩家正在等決定的對局，記下換桌前客戶端的狀態，擋住期間必須完全不變。
         *
         * @property promptKey 操作提示的識別碼。
         * @property timer 決策計時。
         * @property control 自動操作的快照。
         */
        data class Match(val promptKey: String?, val timer: ClientDecisionTimerState?, val control: PlayerAutomaticControlSnapshot?) : OldTable
    }

    /**
     * 一份記下的封包所屬的桌子與種類。
     *
     * @property tableId 桌子 ID 的字串。不屬於任何桌子時為 null。
     * @property kind 封包種類。
     */
    private data class DecodedPacket(val tableId: String?, val kind: PacketKind)

    /** 檢查順序用的封包種類。 */
    private enum class PacketKind {
        /** 桌子移除。 */
        REMOVED,

        /** 房間內容。 */
        ROOM,

        /** 其他視圖。 */
        OTHER_VIEW,

        /** 角色外觀。 */
        CHARACTERS,

        /** 開啟畫面的回覆。 */
        OPEN_REPLY,

        /** 有格子的阻擋標示。 */
        MARKER,

        /** 清除阻擋標示。 */
        MARKER_CLEAR,
    }

    /** 記錄的頻道。用到時才讀取，沒有網路傳輸時也能載入這個步驟。 */
    private val RECORDED_CHANNELS by lazy {
        setOf(
            MahjongChannels.observerView.channelId,
            MahjongChannels.aiCharacterSnapshot.channelId,
            MahjongChannels.tableOccupancy.channelId,
            MahjongChannels.tableSpaceObstruction.channelId,
        )
    }

    /** 這個步驟的麻將桌位置，離其他步驟的桌子夠遠。 */
    private val TABLE: BlockPos = BlockPos(14, -60, 6)

    /** 同 ID 複製桌的位置，與 [TABLE] 的搜尋範圍重疊。 */
    private val COPY: BlockPos = TABLE.east(2)

    /** 判斷一張牌在舊桌附近的範圍，在正式搜尋牌的範圍之內。 */
    private const val SHARED_TILE_RADIUS = 1.0

    /** 找牌的範圍，涵蓋桌面與牌河。 */
    private const val TILE_SEARCH_RADIUS = 8.0

    /** 這個步驟的麻將桌所在的維度。 */
    private const val OVERWORLD = "minecraft:overworld"

    /** 範例模組單格麻將桌的物品與方塊 ID。 */
    private const val TABLE_ITEM = "mahjongcraft_example:one_block_table"

    /** 血戰到底自摸的場景，和牌後本局繼續。 */
    private const val CONTINUING_WIN_SCENARIO_ID = "mahjongcraft:sichuan/debug/blood_battle_win"

    /** 中止新桌對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_table_replacement"
}
