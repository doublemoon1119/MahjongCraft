package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DecisionTimerUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.PlayerDecisionPromptFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * [DecisionTimerUpdatePublisher] 的 S2C 實作。
 *
 * @property serverHolder 尋找目前在線的目標玩家。
 * @property gameRepository 讀取場地目前的對局，確認計時仍屬於它。
 * @property promptFactory 建立目標玩家可見的決策提示。
 * @property tableStateDelivery 以讀取內容時的桌子來源送出，並記下收件連線供桌子移除通知使用。
 * @property connections 玩家目前的連線。
 * @property dispatchers 伺服器主執行緒排程器。
 * @property json 編碼計時 payload。
 */
class DecisionTimerUpdatePublisherImpl(
    private val serverHolder: ServerHolder,
    private val gameRepository: GameRepository,
    private val promptFactory: PlayerDecisionPromptFactory,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
) : DecisionTimerUpdatePublisher {
    /**
     * 只向目前在線的目標玩家送出權威計時更新。
     *
     * - 有效計時只在場地仍是它所屬的那一場時送出，否則略過，由之後的同步更正。
     * - 決策提示以同一次讀到的對局建立，階段相同時才附上，不讓舊場的時間配上新場的提示。
     * - 以讀取對局之前取得的桌子來源送出；桌子已開始移除或已換成新的位置條目時不送，客戶端的計時由移除通知清除。
     */
    override suspend fun publish(targetPlayerId: Uuid, update: DecisionTimerUpdate) {
        val gameId = when (update) {
            is DecisionTimerUpdate.Active -> update.gameId
            is DecisionTimerUpdate.Stopped -> update.gameId
        }
        val ticket = tableStateDelivery.capture(gameId) ?: return
        val payload = when (update) {
            is DecisionTimerUpdate.Active -> {
                val game = gameRepository.getGame(update.gameId)?.takeIf { it.matchId == update.matchId } ?: return
                DecisionTimerUpdatePayloadDto(
                    gameId = update.gameId.toString(),
                    status = DecisionTimerStatusDto(
                        phase = update.phase.toDto(),
                        baseRemaining = update.baseRemaining,
                        reserveRemaining = update.reserveRemaining,
                        prompt = promptFactory.create(game, targetPlayerId, update.phase),
                    ),
                )
            }

            is DecisionTimerUpdate.Stopped -> DecisionTimerUpdatePayloadDto(
                gameId = update.gameId.toString(),
                status = null,
            )
        }
        withContext(dispatchers.main) {
            val player = serverHolder.findPlayer(targetPlayerId) ?: return@withContext
            val connection = connections.of(player) ?: return@withContext
            tableStateDelivery.sendRecorded(ticket, connection) { MahjongChannels.decisionTimerUpdate.sendTo(player, json, payload) }
        }
    }
}
