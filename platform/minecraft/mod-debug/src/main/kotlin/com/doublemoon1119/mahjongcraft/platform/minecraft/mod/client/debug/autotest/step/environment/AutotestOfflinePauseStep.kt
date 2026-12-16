package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchLeaves
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestBotPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable.Companion.playerId
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 一位機器人玩家在另一張牌桌開局後離線，本機玩家站在旁邊旁觀。
 *
 * - 局況顯示應加上「所有玩家離線，對局暫停中」，截圖確認文字與紅色的「暫停中」。
 * - 之後把離線暫停時限縮短，確認這一場因此中止，再恢復原本的設定。
 * - 牌桌、房間與離線的機器人留在世界中，所以排在用到共用牌桌的步驟之後；之後的步驟不依賴這些留下的東西。
 */
internal object AutotestOfflinePauseStep : AutotestStep {
    override val id: String = "offline-pause"

    override suspend fun run(context: AutotestContext) {
        val table = AutotestServerTable(rule = RiichiRuleModuleIds.RIICHI, botName = BOT_NAME, position = TABLE_POSITION, seedNumbers = listOf(1))
        val bot = context.onServer { server -> AutotestBotPlayer.join(server, BOT_NAME) }
        val tableId = context.onServer { table.place(bot) }
        if (!context.check("The bot places a table", tableId != null)) return
        val id = checkNotNull(tableId)
        if (!context.check("The table location is registered", context.waitUntil { AutotestWorldServices.services().tableLocationRegistry.get(id) != null })) return
        if (!openRoom(context, table, bot, id)) return
        val matchId = startMatch(context, table, bot, id) ?: return

        val standing = table.standingPosition
        if (!context.teleport(x = standing.x, y = standing.y, z = standing.z, yaw = 0f, pitch = 30f)) return
        context.onServer { AutotestBotPlayer.leave(bot) }
        val paused = context.awaitWhileMatchAt("The match pauses once its seated player is offline", id, matchId) {
            AutotestWorldServices.services().offlineMatchPause.isPaused(id)
        }
        if (!paused) return
        if (!context.awaitWhileMatchAt("The spectator's round info shows the pause", id, matchId) { context.roundInfo(id)?.offlinePaused == true }) return
        val panel = checkNotNull(context.roundInfo(id)).position()
        // 局況顯示永遠面向鏡頭，從南方平視即可看到整塊面板。
        context.screenshotFrom("offline-pause", eye = Vec3(panel.x, panel.y, panel.z + CAMERA_DISTANCE), yaw = CAMERA_YAW, pitch = 0f)

        abortPausedMatch(context, id, matchId)
    }

    /**
     * 機器人開房、改成日麻的預設設定並補滿 AI。
     *
     * @param context 步驟環境。
     * @param table 機器人的牌桌。
     * @param bot 機器人玩家。
     * @param tableId 牌桌識別碼。
     * @return 房間已經坐滿時為 true。
     */
    private suspend fun openRoom(context: AutotestContext, table: AutotestServerTable, bot: ServerPlayer, tableId: Uuid): Boolean {
        val koin = GlobalContext.get()
        val created = context.onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).createFromScreen(tableId, bot) }
        if (!context.awaitJob("The bot's room request finishes", created)) return false
        if (!context.check("The bot opens a room", room(tableId) != null)) return false
        val config = table.gameConfig(koin, checkNotNull(room(tableId)).gameConfig)
        val configured = context.onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).updateConfig(bot, config) }
        if (!context.awaitJob("The bot's settings request finishes", configured)) return false
        if (!context.check("The room uses riichi", AutotestServerTable.hasConfig(AutotestWorldServices.services(), tableId, config))) return false
        for (count in 2..config.ruleConfig.maxPlayers) {
            val added = context.onServer { server -> AutotestServerTable.rooms(AutotestWorldServices.services(server)).addAi(bot, AutotestServerTable.AI_STRATEGY) }
            if (!context.awaitJob("The bot's request for AI player ${count - 1} finishes", added)) return false
            val players = room(tableId)?.playerIds
            if (!context.check("AI player ${count - 1} joins the room", players?.size == count, "players $players")) return false
        }
        return true
    }

    /**
     * 機器人坐莊開局，等它的決策時間開始倒數。
     *
     * @param context 步驟環境。
     * @param table 機器人的牌桌。
     * @param bot 機器人玩家。
     * @param tableId 牌桌識別碼。
     * @return 機器人的決策時間開始倒數時為開好的那一場；失敗時為 null，已記錄。
     */
    private suspend fun startMatch(context: AutotestContext, table: AutotestServerTable, bot: ServerPlayer, tableId: Uuid): Uuid? {
        val runtime = AutotestWorldServices.runtime()
        val members = checkNotNull(runtime.services.roomRepository.getRoom(tableId)).playerIds
        val seatOrder = listOf(bot.playerId()) + (members - bot.playerId())
        val matchId = Uuid.random()
        val started = context.onServer { server ->
            // 目前的執行環境與讀取名單時相同，才用這份名單開局。
            val current = AutotestWorldServices.runtime(server)
            if (current === runtime) {
                AutotestServerTable.rooms(current.services).start(player = bot, seatOrder = seatOrder, matchSeed = table.matchSeed(0), matchId = matchId)
            } else {
                null
            }
        }
        if (!context.awaitJob("The bot's match start finishes", started)) return null
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!context.check("The bot starts a match", game?.matchId == matchId, "match ${game?.matchId}")) return null
        val counting = context.awaitWhileMatchAt("The bot's decision time is counting down", tableId, matchId) {
            AutotestWorldServices.services().decisionTimerManager.getStatuses(tableId)[bot.playerId()] != null
        }
        return matchId.takeIf { counting }
    }

    /**
     * 把離線暫停時限縮短，確認暫停中的這一場因此中止，再恢復原本的設定。
     *
     * @param context 步驟環境。
     * @param tableId 牌桌識別碼。
     * @param matchId 暫停中的那一場。
     */
    private suspend fun abortPausedMatch(context: AutotestContext, tableId: Uuid, matchId: Uuid) {
        // 先記下原本的設定與這次的整合伺服器，再修改暫停時限。
        val (server, original) = context.onServer { server -> server to AutotestWorldServices.services(server).configState.current }
        try {
            context.onServer { current ->
                if (current === server) AutotestWorldServices.services(current).configState.replace(original.copy(offlinePauseTimeout = 1.seconds))
            }
            context.awaitMatchLeaves("The paused match is aborted once the pause limit has passed", tableId, matchId)
        } finally {
            withContext(NonCancellable) {
                context.onServer { current ->
                    // 只在仍是原本的整合伺服器時還原設定。
                    if (current === server) AutotestWorldServices.services(current).configState.replace(original)
                }
            }
        }
    }

    /**
     * 目前開啟的存檔中這張牌桌的房間。每次使用時查找。
     *
     * @param tableId 牌桌識別碼。
     * @return 房間。還沒開房時為 null。
     */
    private suspend fun room(tableId: Uuid) = AutotestWorldServices.services().roomRepository.getRoom(tableId)

    /**
     * 用戶端世界中這張牌桌的局況顯示。
     *
     * @param tableId 牌桌識別碼。
     * @return 局況顯示。用戶端還沒收到時為 null。
     */
    private fun AutotestContext.roundInfo(tableId: Uuid): MahjongRoundInfoEntity? = client.level
        ?.getEntitiesOfClass(MahjongRoundInfoEntity::class.java, AABB(TABLE_POSITION).inflate(ROUND_INFO_SEARCH_RADIUS)) { it.managedTableId == tableId }
        ?.firstOrNull()

    /** 機器人玩家的名稱。 */
    private const val BOT_NAME = "MahjongBot1"

    /** 機器人牌桌的位置，離前面步驟的牌桌夠遠，互不干擾。 */
    private val TABLE_POSITION = BlockPos(24, -60, 6)

    /** 從牌桌控制方塊找局況顯示的範圍。 */
    private const val ROUND_INFO_SEARCH_RADIUS = 8.0

    /** 鏡頭在局況顯示南方的距離。 */
    private const val CAMERA_DISTANCE = 2.5

    /** 鏡頭朝北，與原版相同：180 朝北（z 減少的方向）。 */
    private const val CAMERA_YAW = 180f
}
