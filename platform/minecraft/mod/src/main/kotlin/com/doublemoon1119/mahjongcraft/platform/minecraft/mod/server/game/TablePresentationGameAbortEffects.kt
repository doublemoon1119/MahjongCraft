@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.MatchOrigin
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.ImmediatePlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback

/**
 * 對局中止後在伺服器主執行緒直接通知房間的真人成員中止原因。
 *
 * - 被移除那一場的呈現由先前交出的 [GamePresentationPublisher.clearRemovedMatch] 清除；通知不等它執行。
 * - 伺服器在呼叫時擷取；主執行緒步驟開頭從這個伺服器目前的執行期取一份發布狀態，對整批收件者做一次決定：
 *   狀態出自 [MatchOrigin] 記下的發行者（見 [AuthoritativeStateStore.publishedFrom]）、場地沒有對局、房間仍是中止時建立的
 *   同一個房間。決定之後逐位送出，送出之間不再重新判斷。
 * - 送出不經協程，呈現佇列或通知用的協程範圍已關閉時照常送出。
 *
 * @property serverHolder 呼叫時擷取目前的伺服器。
 * @property runtimes 找出擷取的伺服器目前的執行期與它的權威狀態。
 * @property feedback 在主執行緒直接送出中止通知。
 * @property dispatchers 伺服器主執行緒調度器。
 */
class TablePresentationGameAbortEffects(
    private val serverHolder: ServerHolder,
    private val runtimes: WorldRuntimeHolder,
    private val feedback: ImmediatePlayerFeedback,
    private val dispatchers: CoroutineDispatchers,
) : GameAbortEffects {
    /** 記錄中止通知的略過。步驟失敗由 [CleanupSteps] 回報。 */
    private val logger = mahjongCraftLogger(TablePresentationGameAbortEffects::class)

    /**
     * 在主執行緒決定是否送出中止通知，並逐位送給房間的真人成員。
     *
     * - 呼叫時沒有伺服器、擷取的伺服器已沒有執行期，或狀態已不是 [origin] 發行的時不送。
     * - 場地有對局，或房間已不是 [room]（例如有人離開）時不送。
     * - 每位收件者是 [steps] 的獨立步驟，一位失敗不影響其他人。
     * - 派送見 [runOnMainThread]，排隊期間呼叫端被取消也會執行一次。
     */
    override suspend fun apply(
        game: Game,
        room: Room,
        origin: MatchOrigin,
        reasonId: String,
        steps: CleanupSteps,
    ) {
        val server = serverHolder.current() ?: return
        steps.runOnMainThread("abort-feedback-batch", dispatchers.main) {
            val published = runtimes.findOwnedBy(server)?.services?.authoritativeStore?.publishedFrom(origin)
            if (published == null) {
                logger.debug("Skipped the abort notice gameId={} reason={}: the state is no longer from the abort's origin", game.id, reasonId)
                return@runOnMainThread
            }
            val snapshot = published.snapshot
            if (game.id in snapshot.games || snapshot.rooms[game.id] !== room) return@runOnMainThread
            room.humanPlayerIds.forEach { playerId ->
                steps.runSynchronously("abort-feedback", playerId) {
                    feedback.publishNow(server, playerId, MinecraftPlayerFeedback.MatchAborted(reasonId))
                }
            }
        }
    }
}
