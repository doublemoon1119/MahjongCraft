package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_CAMERA_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.MOUSE_MODE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.botRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.enterMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.leaveMouseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.loadBotScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.mouseModeCameraSettled
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.openBotRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.screenPoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.shownCenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startBotMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilDecisionSynced
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式的宣傳圖：自己對局時指著一張手牌，以及旁觀別人的對局。畫面上的面板使用預設值。
 *
 * @property context 拍攝使用的環境。
 * @property robots 固定機器人的外觀。
 * @property loadScenario 載入日麻 debug 場景並等演出播完，失敗時已記錄並回傳 false。
 */
internal class ShowcaseMouseMode(
    private val context: AutotestContext,
    private val robots: ShowcaseRobots,
    private val loadScenario: suspend (String) -> Boolean,
) {
    /** 正在旁觀的對局中，以誰的座位為準。沒有在旁觀時為 null。 */
    var watchedPlayerId: Uuid? = null
        private set

    /** 個人設定。 */
    private val configStore: MahjongClientConfigStore get() = GlobalContext.get().get()

    /** 用戶端的牌桌狀態。 */
    private val states: ClientMahjongStateStore get() = GlobalContext.get().get()

    /**
     * 進入滑鼠模式，游標指著剛摸到的牌，列出打出後聽的牌。
     *
     * @param tableId 牌桌 ID。
     * @return 拍到時為 true。
     */
    suspend fun shootPlaying(tableId: Uuid): Boolean {
        if (!loadScenario(ShowcaseScenarios.MIDGAME)) return false
        val client = context.client
        return AutotestWorldServices.debug().decisionTimeoutHold.open(tableId).use {
            if (!context.check("The discard prompt reaches the mouse mode", context.waitUntilDecisionSynced(), context.offeredActions())) return@use false
            try {
                if (!context.enterMouseMode("showcase match")) return@use false
                val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
                val drawn = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn
                val tile = drawn?.let { currentMatchTiles(client, tableId)[it.id] }
                val point = tile?.let { context.screenPoint(shownCenter(it)) }
                if (!context.check("The drawn tile is on the screen", point != null) || point == null) return@use false
                AutotestCursor.placeAt(client, point.first, point.second)
                val pointed = context.waitUntil(MOUSE_MODE_TICKS) { (client.hitResult as? EntityHitResult)?.entity === tile }
                if (!context.check("The cursor points at the drawn tile", pointed)) return@use false
                shoot("ui-mouse-mode")
            } finally {
                withContext(NonCancellable) { leave() }
            }
        }
    }

    /**
     * 第二位玩家在同一張牌桌另開一場，本機玩家站在旁邊以滑鼠模式旁觀，其他三家的手牌攤開。
     *
     * @param tableId 牌桌 ID。
     * @param site 牌桌的位置。
     * @param guest 第二位玩家。
     * @return 拍到時為 true。
     */
    suspend fun shootSpectating(tableId: Uuid, site: BlockPos, guest: ServerPlayer): Boolean {
        if (!context.check("The own match ends", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "The showcase frees the table"))) return false
        // 本機玩家是房主，離開時房間解散，第二位玩家才能用同一張牌桌開房。
        val ownRoom: Room? = botRoom(tableId)
        MahjongChannels.roomAction.sendToServer(GlobalContext.get().get<NetworkJson>(), RoomActionDto.Leave(tableId.toString()))
        if (!context.check("The own room closes", ownRoom != null && context.waitUntil { botRoom(tableId) == null })) return false
        val table = AutotestServerTable(rule = RiichiRuleModuleIds.RIICHI, botName = guest.scoreboardName, position = site, seedNumbers = listOf(1))
        val config = configStore.current
        watchedPlayerId = guest.uuid.toKotlinUuid()
        return try {
            if (!context.openBotRoom(table, guest, tableId)) return false
            val matchId = context.startBotMatch(table, guest, tableId) ?: return false
            val synced = context.awaitWhileMatchAt("The match reaches the spectator", tableId, matchId) {
                states.allowsSpectating(tableId) &&
                    context.client.level?.entitiesForRendering()?.any { it is MahjongTableStatusEntity && it.managedTableId == tableId } == true
            }
            if (!synced || !context.check("The opening presentation finishes", context.waitUntilIdle(tableId))) return false
            if (!context.loadBotScenario(guest, "mahjongcraft:riichi/debug/${ShowcaseScenarios.SPECTATE}")) return false
            AutotestWorldServices.debug().decisionTimeoutHold.open(tableId).use {
                if (!context.check("The scenario presentation finishes", context.waitUntilIdle(tableId))) return@use false
                if (!moveBehindSeat(site, guest)) return@use false
                configStore.save(config.copy(mouseMode = config.mouseMode.copy(laidHandsEnabled = true)))
                if (!context.enterMouseMode("spectated match")) return@use false
                val shown = context.waitUntil(MOUSE_MODE_CAMERA_TICKS) {
                    mouseModeCamera.handTarget != null && mouseModeCameraSettled() && states.spectatorHandAnalysis(tableId)?.readiness.orEmpty().size >= WAITING_PLAYERS
                }
                if (!context.check("The hands and the waits reach the spectator", shown)) return@use false
                AutotestCursor.placeAt(context.client, 1, 1)
                shoot("ui-spectate")
            }
        } finally {
            configStore.save(config)
            withContext(NonCancellable) { leave() }
        }
    }

    /**
     * 把第二位玩家移到自己座位的後方、鏡頭拍不到的地方，不和坐在原本凳子上的機器人重疊。
     *
     * @param site 牌桌的位置。
     * @param guest 第二位玩家。
     * @return 用戶端看到移動後的位置時為 true。
     */
    private suspend fun moveBehindSeat(site: BlockPos, guest: ServerPlayer): Boolean {
        val center = Vec3.atBottomCenterOf(site)
        val level = checkNotNull(context.client.level)
        context.waitUntil { robots.emptySide(level, center) != null }
        val side = robots.emptySide(level, center)
        if (!context.check("The robots leave one side of the table to the watched player", side != null) || side == null) return false
        val target = center.add(side.stepX * GUEST_DISTANCE, 0.0, side.stepZ * GUEST_DISTANCE)
        context.onServer {
            guest.stopRiding()
            guest.teleportTo(target.x, target.y, target.z)
        }
        val moved = context.waitUntil { level.getPlayerByUUID(guest.uuid)?.let { it.vehicle == null && it.position().distanceTo(target) < GUEST_TOLERANCE } == true }
        return context.check("The watched player stands behind the seat", moved, "${level.getPlayerByUUID(guest.uuid)?.position()}, expected $target")
    }

    /**
     * 等光影的畫面穩定後截圖。
     *
     * @param name 截圖名稱。
     * @return 拍到時為 true。
     */
    private suspend fun shoot(name: String): Boolean {
        context.waitTicks(SETTLE_TICKS)
        return context.screenshot(name, context.client.screen)
    }

    /** 放開游標並離開滑鼠模式。 */
    private suspend fun leave() {
        AutotestCursor.release()
        context.leaveMouseMode()
    }

    private companion object {
        /** 被旁觀的玩家離牌桌中心幾格。 */
        const val GUEST_DISTANCE = 8.0

        /** 被旁觀的玩家與目標位置最多差幾格，落在高低不平的地面上時高度會改變。 */
        const val GUEST_TOLERANCE = 4.0

        /** 中止本機玩家對局的原因。 */
        const val ABORT_REASON_ID = "mahjongcraft:showcase_spectate"

        /** 鏡頭停好後再等幾刻才截圖，讓光影的時間累積效果收斂。 */
        const val SETTLE_TICKS = 60

        /** 旁觀的情境中至少有幾家已經聽牌：下家與對家。 */
        const val WAITING_PLAYERS = 2
    }
}
