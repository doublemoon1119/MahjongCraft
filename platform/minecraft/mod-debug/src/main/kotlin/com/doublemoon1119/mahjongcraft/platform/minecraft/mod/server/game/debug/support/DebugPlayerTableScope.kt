package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.guarding
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 解析 debug 指令呼叫者目前入座的牌桌，供需要牌桌身分的 debug 子指令共用。
 *
 * 兩個入口的錯誤語意相同——非玩家執行時回報必須由入座玩家執行，查無牌桌時回報未入座——但動作的執行
 * 執行緒不同，呼叫端必須依自己的需求選擇：
 *
 * - [runOnMain] 的動作在 main thread 執行，適合只讀寫程序內 debug 狀態、不呼叫 suspend service 的指令。
 * - [runSuspending] 的動作在協程中執行，適合需要呼叫 suspend flow service 的指令。只有最後送出回饋才回到
 *   main thread。
 * - [runGameplay] 與 [runSuspending] 相同，但排除場次與動作在遊戲推進的守門下執行（見 [GameplayAdmission.guarding]），用於改變對局的指令：
 *   世界暫停時不排除場次，回覆世界暫停中。
 *
 * 每個入口都立即回傳 Brigadier 結果碼，實際訊息稍後才非同步送出。
 *
 * 經過這裡的 debug 指令會讓該桌執行前後的場次不再產生進度、統計、事件掛勾與歷史紀錄。
 *
 * @param authority 這個世界 session 的權威狀態、對局、房間與玩家佔用關係，全部屬於同一個 session。
 * @property exclusions 排除使用過 debug 指令的場次，不再產生成就與事件掛勾。
 * @property statistics 不列入使用過 debug 指令的場次的個人戰績。
 * @property scope 執行查詢與動作的協程 scope。
 * @property dispatchers 取得回到 main thread 送出回饋的 dispatcher。
 * @property gameplayAdmission 是否准許遊戲推進，見 [runGameplay]。
 */
class DebugPlayerTableScope(
    authority: ServerSessionAuthority,
    private val exclusions: GameEventExclusions,
    private val statistics: MatchStatisticsService,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val gameplayAdmission: GameplayAdmission,
) {
    /** [authority] 的對局倉庫。 */
    private val gameRepository = authority.games

    /** [authority] 的權威狀態儲存。 */
    private val stateStore = authority.store

    /** [authority] 的玩家佔用關係。 */
    private val membershipRepository = authority.memberships

    /**
     * 解析呼叫者的牌桌後，在 main thread 執行 [action] 並送出它回傳的訊息。
     *
     * @param source 指令呼叫來源。
     * @param action 以牌桌識別碼產生回饋文字的動作。
     * @return Brigadier 命令成功或失敗代碼。玩家查詢與動作在背景協程執行。
     */
    fun runOnMain(source: CommandSourceStack, action: (tableId: Uuid) -> String): Int {
        val player = requirePlayer(source) ?: return COMMAND_FAILURE
        scope.launch {
            val tableId = membershipRepository.getVenueId(player.uuid.toKotlinUuid())
            tableId?.let { excludeCurrentMatch(it) }
            withContext(dispatchers.main) {
                if (tableId == null) {
                    sendNotSeated(source)
                } else {
                    source.sendSuccess({ Component.literal(action(tableId)) }, true)
                }
            }
        }
        return COMMAND_SUCCESS
    }

    /**
     * 解析呼叫者的牌桌後，在協程中執行 [action]，再回到 main thread 送出它回傳的訊息。
     *
     * @param source 指令呼叫來源。
     * @param action 以牌桌與玩家識別碼執行掛起動作並產生回饋文字。
     * @return Brigadier 命令成功或失敗代碼。查詢與動作在背景協程執行。
     */
    fun runSuspending(
        source: CommandSourceStack,
        action: suspend (tableId: Uuid, playerId: Uuid) -> String,
    ): Int = launchForSeatedPlayer(source) { tableId, playerId -> excludedAround(tableId) { action(tableId, playerId) } }

    /**
     * 與 [runSuspending] 相同，但排除場次與 [action] 都在遊戲推進的守門下執行（見 [GameplayAdmission.guarding]），用於改變對局的指令。
     *
     * - 世界暫停時在排除場次之前停下，回覆世界暫停中。
     * - 動作中有讀取或寫入被擋下：被擋下的寫入沒有發生，之前已生效的寫入與場次的排除維持，回覆世界暫停中。
     *
     * @param source 指令呼叫來源。
     * @param action 以牌桌與玩家識別碼改變對局並產生回饋文字。
     * @return Brigadier 命令成功或失敗代碼。查詢與動作在背景協程執行。
     */
    fun runGameplay(
        source: CommandSourceStack,
        action: suspend (tableId: Uuid, playerId: Uuid) -> String,
    ): Int = launchForSeatedPlayer(source) { tableId, playerId -> gameplayCommandReply(tableId) { action(tableId, playerId) } }

    /**
     * [runGameplay] 在解析出牌桌之後做的事：守門下排除場次並執行 [action]。
     *
     * @param tableId 牌桌識別碼。
     * @param action 改變對局並產生回饋文字的動作。
     * @return 動作的回饋文字；世界暫停時為 [WORLD_PAUSED_REPLY]。
     */
    internal suspend fun gameplayCommandReply(tableId: Uuid, action: suspend () -> String): String = gameplayReply(gameplayAdmission) {
        checkGameplayAdmission()
        excludedAround(tableId, action)
    }

    /**
     * 執行 [action]，前後都排除 [tableId] 當時的場次。
     *
     * @param tableId 牌桌識別碼。
     * @param action 動作。
     * @return 動作回傳的回饋文字。
     */
    private suspend fun excludedAround(tableId: Uuid, action: suspend () -> String): String {
        excludeCurrentMatch(tableId)
        val result = action()
        excludeCurrentMatch(tableId)
        return result
    }

    /**
     * 解析呼叫者的牌桌後，在協程中執行 [action]，再回到 main thread 送出它回傳的訊息；呼叫者沒有入座時告知。[action] 失敗時回覆
     * 失敗，見 [replyingOnFailure]。
     *
     * @param source 指令呼叫來源。
     * @param action 以牌桌與玩家識別碼產生回饋文字。
     * @return Brigadier 命令成功或失敗代碼。
     */
    private fun launchForSeatedPlayer(
        source: CommandSourceStack,
        action: suspend (tableId: Uuid, playerId: Uuid) -> String,
    ): Int {
        val player = requirePlayer(source) ?: return COMMAND_FAILURE
        scope.launch {
            val playerId = player.uuid.toKotlinUuid()
            val message = replyingOnFailure(source, dispatchers) { membershipRepository.getVenueId(playerId)?.let { id -> action(id, playerId) } }
            withContext(dispatchers.main) {
                if (message == null) {
                    sendNotSeated(source)
                } else {
                    source.sendSuccess({ Component.literal(message) }, true)
                }
            }
        }
        return COMMAND_SUCCESS
    }

    /**
     * 讓 [tableId] 目前的場次不再產生進度、統計、事件掛勾與歷史紀錄。
     *
     * 讀對局、排除與停錄在同一次場地寫入持有內完成，排除與停錄的是同一場；排除之後取消也完成停錄。
     *
     * @param tableId 要排除目前場次的牌桌識別碼。
     */
    internal suspend fun excludeCurrentMatch(tableId: Uuid) {
        stateStore.writeVenue(tableId) {
            val game = gameRepository.getGame(tableId) ?: return@writeVenue
            exclusions.exclude(game.matchId)
            statistics.exclude(game)
            withContext(NonCancellable) { stateStore.stopHistoryRecording(game.matchId) }
        }
    }

    /**
     * 取得執行指令的玩家。由非玩家執行時回報錯誤並回傳 `null`。
     *
     * @param source 指令呼叫來源。
     * @return 指令來源中的玩家。非玩家來源時為 null。
     */
    private fun requirePlayer(source: CommandSourceStack) = source.player ?: run {
        source.sendFailure(Component.literal("This debug subcommand must be run by a player seated at a table"))
        null
    }

    /**
     * 回報呼叫者目前沒有入座任何牌桌。
     *
     * @param source 指令呼叫來源。
     */
    private fun sendNotSeated(source: CommandSourceStack) {
        source.sendFailure(Component.literal("You are not seated at any mahjong table"))
    }

    companion object {
        /** 世界暫停而沒有改變對局時的回覆。 */
        const val WORLD_PAUSED_REPLY = "The world is paused; run the command again after it resumes"

        /** Brigadier 成功回傳值。 */
        private const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        private const val COMMAND_FAILURE: Int = 0
    }
}

/**
 * 在 [admission] 的守門下執行改變對局的指令動作 [action]，見 [GameplayAdmission.guarding]。
 *
 * @param admission 是否准許遊戲推進。
 * @param action 改變對局並產生回饋文字的動作。
 * @return [action] 的回饋文字；動作中有讀取或寫入被擋下時為 [DebugPlayerTableScope.WORLD_PAUSED_REPLY]。
 */
internal suspend fun gameplayReply(admission: GameplayAdmission, action: suspend () -> String): String = admission.guarding(action) ?: DebugPlayerTableScope.WORLD_PAUSED_REPLY
