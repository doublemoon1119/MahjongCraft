@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.Koin
import java.security.MessageDigest
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器自動測試的一張牌桌：一種規則、一位機器人房主，以及照玩家流程進行的開房、加入 AI、開局與開自動操作。
 *
 * 每一場對局都使用固定的種子，所以每次測試發到的牌相同；AI 都用初級策略，它的決定只取決於牌局，因此每次打出同一場對局，
 * 耗時也相同。規則、AI 或發牌方式改動後，同一個種子會打出不同的對局：測試因此變長時，換一個種子編號。
 *
 * @property rule 規則模組識別碼。
 * @property botName 這張牌桌房主的機器人名稱。
 * @property position 牌桌控制方塊的位置。
 * @property seedNumbers 這張牌桌依序開的每一場對局的種子編號。
 */
internal class AutotestServerTable(val rule: String, val botName: String, val position: BlockPos, private val seedNumbers: List<Int>) {
    /** 牌桌識別碼，放好牌桌之前為 null。 */
    var tableId: Uuid? = null

    /** 機器人站在牌桌前方的位置。不在任何一張測試牌桌的範圍內，所以機器人不會擋住放牌桌。 */
    val standingPosition: Vec3
        get() = Vec3(position.x + 0.5, position.y.toDouble(), position.z - 2.5)

    /**
     * 這張牌桌第幾場對局的種子，由規則與種子編號決定。
     *
     * @param matchIndex 這張牌桌的第幾場對局，從 0 起算。
     * @return 這場對局的種子。
     */
    fun matchSeed(matchIndex: Int): MatchSeed {
        val label = "mahjongcraft:autotest/$rule/${seedNumbers[matchIndex]}"
        return MatchSeed.fromByteArray(MessageDigest.getInstance("SHA-256").digest(label.encodeToByteArray()))
    }

    /**
     * 讓機器人走到牌桌前方面向牌桌。
     *
     * @param bot 機器人玩家。
     */
    fun approach(bot: ServerPlayer) {
        bot.teleportTo(bot.serverLevel(), standingPosition.x, standingPosition.y, standingPosition.z, 0f, 30f)
    }

    /**
     * 與玩家相同地手持麻將桌對地面使用，放下牌桌並記下牌桌識別碼。
     *
     * @param bot 機器人玩家。
     * @return 放好時的牌桌識別碼。沒有放好時為 null。
     */
    fun place(bot: ServerPlayer): Uuid? {
        approach(bot)
        val level = bot.serverLevel()
        val stack = ItemStack(BuiltInRegistries.ITEM.get(resourceId(MinecraftModMetadata.MOD_ID, TABLE_ITEM)))
        bot.setItemInHand(InteractionHand.MAIN_HAND, stack)
        val below = position.below()
        bot.gameMode.useItemOn(bot, level, stack, InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false))
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
        tableId = (level.getBlockEntity(position) as? MahjongTableController)?.mahjongTableState?.tableId
        return tableId
    }

    /**
     * 這張牌桌的房間設定：預設的流程設定加上這個規則的預設規則設定。
     *
     * @param koin 取得設定呈現定義。
     * @param current 房間目前的設定。
     * @return 這個規則的預設設定。
     */
    fun gameConfig(koin: Koin, current: GameConfig): GameConfig {
        val presentations = koin.get<GameConfigPresentationRegistry>()
        val ruleConfig = checkNotNull(presentations.find(rule)) { "No settings for rule $rule" }.defaultRuleConfig()
        return GameConfig(ruleConfig = ruleConfig, flowConfig = presentations.defaultFlowConfig(rule, ruleConfig, current.flowConfig))
    }

    /** 牌桌相關的服務與查詢。 */
    companion object {
        /** 放下的麻將桌物品。 */
        private const val TABLE_ITEM = "wooden_mahjong_table"

        /** 測試的三張牌桌：日麻、台麻與三人麻將，各有一位機器人房主。 */
        fun all(): List<AutotestServerTable> = listOf(
            AutotestServerTable(rule = BuiltInRuleModuleIds.RIICHI, botName = "MahjongBot1", position = BlockPos(0, -60, 6), seedNumbers = listOf(1, 1, 1)),
            AutotestServerTable(rule = BuiltInRuleModuleIds.TAIWAN, botName = "MahjongBot2", position = BlockPos(12, -60, 6), seedNumbers = listOf(1, 1, 1)),
            AutotestServerTable(
                rule = BuiltInRuleModuleIds.RIICHI_THREE_PLAYER,
                botName = "MahjongBot3",
                position = BlockPos(24, -60, 6),
                seedNumbers = listOf(1, 1, 1),
            ),
        )

        /** AI 玩家使用的策略：初級策略的決定只取決於牌局，沒有隨機成分。 */
        const val AI_STRATEGY: String = BuiltInAiStrategyKeys.BEGINNER

        /**
         * 機器人玩家的識別碼。
         *
         * @receiver 機器人玩家。
         * @return 玩家識別碼。
         */
        fun ServerPlayer.playerId(): Uuid = uuid.toKotlinUuid()

        /**
         * 替機器人開啟自動操作：自動摸切、自動和牌、不吃碰槓，與玩家在畫面上開啟相同。
         *
         * @param world 所屬存檔的伺服器端服務。
         * @param game 機器人所在的牌局。
         * @param bot 機器人玩家。
         * @return 伺服器接受時為 true。
         */
        suspend fun enableAutomaticControls(world: WorldEntryServices, game: Game, bot: ServerPlayer): Boolean {
            val result = world.automaticControlUpdates.invoke(
                playerId = bot.playerId(),
                request = AutomaticControlUpdateRequestDto(
                    requestId = "autotest-${Uuid.random()}",
                    gameId = game.id.toString(),
                    matchId = game.matchId.toString(),
                    expectedRevision = game.automaticControlRevision,
                    enabledControlIds = AUTOMATIC_CONTROLS,
                ),
            )
            return result != null && game.id.let { world.gameRepository.getGame(it) }?.enabledAutomaticControlIdsByPlayerId?.get(bot.playerId()) == AUTOMATIC_CONTROLS
        }

        /**
         * 查一次這一場是否已封存進牌譜。
         *
         * - 先讀權威紀錄狀態，再查收據：收據沒有 Replay 時，依先前讀到的狀態判斷是否還會封存。
         * - 牌譜 session 換掉或結束時算失敗：同一次等待只認開始時的 session。
         * - 已被清理、資料庫或權威紀錄狀態記下遺失的事件、停止記錄或沒有完成的終點、場次已結束（沒有待寫事件與記錄狀態）卻沒有 Replay，或牌譜管理回報其他錯誤時算失敗。
         *
         * @param world 所屬存檔的伺服器端服務。
         * @param matchId 這一場的識別碼。
         * @param sessionId 等待開始時的牌譜 session。
         * @return 這一次查詢的結果。
         */
        suspend fun archiveOutcome(world: WorldEntryServices, matchId: Uuid, sessionId: Uuid): AutotestArchiveOutcome {
            val writer = world.historyWriter
            if (writer.currentSessionId != sessionId) return AutotestArchiveOutcome.Failed("the history session changed")
            val recording = world.authoritativeStore.state.value.historyRecordingState
            val id = matchId.toString()
            return when (val result = writer.generationReceipt(setOf(matchId), sessionId)) {
                is HistoryManagementResult.Busy -> AutotestArchiveOutcome.Pending
                is HistoryManagementResult.Success -> when {
                    id in result.value.pruned -> AutotestArchiveOutcome.Failed("the match was pruned")
                    id in result.value.replayBytes -> AutotestArchiveOutcome.Archived
                    id in result.value.unarchivable -> AutotestArchiveOutcome.Failed("the history database records a gap, a recording stop or an incomplete end")
                    matchId in recording.firstMissingSequenceByMatchId ->
                        AutotestArchiveOutcome.Failed("the recording misses sequence ${recording.firstMissingSequenceByMatchId[matchId]}")
                    recording.terminalByMatchId[matchId]?.completed == false -> AutotestArchiveOutcome.Failed("the recording did not complete")
                    matchId !in recording.terminalByMatchId &&
                        matchId !in recording.nextSequenceByMatchId &&
                        matchId !in recording.decisionsByMatchId &&
                        recording.pendingEvents.none { it.matchId == matchId } -> AutotestArchiveOutcome.Failed("the recording settled without a replay")
                    else -> AutotestArchiveOutcome.Pending
                }
                else -> AutotestArchiveOutcome.Failed("history management returned $result")
            }
        }

        /**
         * 牌桌是否在等待房間中，也就是沒有進行中的牌局。
         *
         * @param world 所屬存檔的伺服器端服務。
         * @param tableId 牌桌識別碼。
         * @return 房間存在而且沒有牌局時為 true。
         */
        suspend fun isWaitingRoom(world: WorldEntryServices, tableId: Uuid): Boolean = world.roomRepository.getRoom(tableId) != null && world.gameRepository.getGame(tableId) == null

        /**
         * 牌局進度的摘要，重新讀回後應該完全相同。
         *
         * - 局位、莊家、輪到誰、牌山張數、捨牌順序。
         * - 各家的分數、捨牌張數與手牌。
         *
         * @param game 牌局。
         * @return 摘要文字。
         */
        fun fingerprint(game: Game): String {
            val table = game.tableState
            val hands = table.players.joinToString(";") { player ->
                val tiles = (player.hand.tiles.map { it.id.toString() }.sorted() + listOfNotNull(player.hand.lastDrawn?.id?.toString())).joinToString(",")
                "${player.id}:${player.score}:${player.discardPile.entries.size}:$tiles"
            }
            return "round=${table.roundSerial} position=${table.roundPosition} dealer=${table.dealerPlayerId} current=${table.currentPlayerIndex} " +
                "wall=${table.tileWall.getAllTiles().size} discards=${table.discardOrder.joinToString(",")} hands=$hands"
        }

        /** 替機器人開啟的自動操作。 */
        private val AUTOMATIC_CONTROLS = setOf("mahjongcraft:auto_tsumogiri", "mahjongcraft:auto_win", "mahjongcraft:decline_calls")

        /**
         * 房間的牌局設定是否已經是指定的設定。
         *
         * @param world 所屬存檔的伺服器端服務。
         * @param tableId 牌桌識別碼。
         * @param config 指定的設定。
         * @return 相同時為 true。
         */
        suspend fun hasConfig(world: WorldEntryServices, tableId: Uuid, config: GameConfig): Boolean = world.roomRepository.getRoom(tableId)?.gameConfig == config

        /**
         * 房間服務。
         *
         * @param world 所屬存檔的伺服器端服務。
         * @return 房間服務。
         */
        fun rooms(world: WorldEntryServices): MahjongTableRoomService = world.roomService
    }
}
