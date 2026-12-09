package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher

/**
 * 對局中止後通知房間的真人成員中止原因。
 *
 * - [GameAbortEffects] 的呼叫端已把權威狀態中的對局改回房間；客戶端的桌況由觀察者視圖同步跟著改回房間。
 * - 中止那一場留下的呈現資源由中止收尾另外交出的 [GamePresentationPublisher.clearRemovedMatch] 清除，不在這裡。
 *
 * @property store 供主執行緒確認場地沒有新的對局，以及房間仍是中止時建立的房間。
 * @property serverHolder 目前 Minecraft server 與啟動 session 的來源。
 * @property feedbackPublisher 發送本地化中止通知。
 * @property dispatchers 伺服器主執行緒調度器。
 */
class TablePresentationGameAbortEffects(
    private val store: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val dispatchers: CoroutineDispatchers,
) : GameAbortEffects {
    /** 記錄中止通知的略過。步驟失敗由 [CleanupSteps] 回報。 */
    private val logger = mahjongCraftLogger(TablePresentationGameAbortEffects::class)

    /**
     * 在主執行緒依當下的權威狀態決定是否送中止通知，並送給房間的真人成員。
     *
     * - 伺服器已替換時略過。
     * - 場地有對局，或房間已不是中止時建立的房間（例如有人離開）時不送。
     * - 每位收件者是 [steps] 的獨立步驟，一位失敗不影響其他人。
     * - 派送見 [runOnMainThread]，排隊期間呼叫端被取消也會執行一次。
     */
    override suspend fun apply(
        game: Game,
        room: Room,
        reasonId: String,
        steps: CleanupSteps,
    ) {
        val expectedServer = serverHolder.current() ?: return
        steps.runOnMainThread("abort-feedback-batch", dispatchers.main) {
            if (serverHolder.current() !== expectedServer) {
                logger.debug("Skipped the abort notice gameId={} reason={}: the server was replaced", game.id, reasonId)
                return@runOnMainThread
            }
            val currentState = store.state.value
            if (game.id in currentState.games || currentState.rooms[game.id] !== room) return@runOnMainThread
            room.humanPlayerIds.forEach { playerId ->
                steps.runSynchronously("abort-feedback", playerId) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.MatchAborted(reasonId))
                }
            }
        }
    }
}
