package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionPrompt
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import kotlin.uuid.Uuid

/**
 * 由場地的權威對局與決策計時器算出觀察者的決策元件。
 *
 * 規則提供的程式碼拋出可隔離的失敗時降級並通知，不可隔離的失敗照常往外傳：
 *
 * - 判斷目前的決策失敗：視為沒有決策。
 * - 產生提示失敗：沒有提示，只顯示倒數。
 *
 * @property authorityResolver 解析對局目前需要計時的決策，與計時器使用同一個解析規則。
 * @property promptProjector 產生決策提示。
 * @property failurePolicy 判斷規則程式碼的失敗能否隔離。
 * @property failureListener 降級時的通知。
 */
class ObserverDecisionProjector(
    private val authorityResolver: GameDecisionAuthorityResolver,
    private val promptProjector: ObserverDecisionPromptProjector,
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureListener: ObserverViewProjectionFailureListener,
) {
    /**
     * 判斷觀察者的決策元件。
     *
     * - [DecisionResolution.Active]：觀察者是對局的在場真人，他的計時器屬於目前的載入代數，計時器的決策就是對局目前計時等他做的決策。
     * - [DecisionResolution.Unsettled]：只在以下全部成立時：
     *   - 觀察者是在場真人，計時器屬於目前的載入代數；
     *   - 對局正在計時等他做另一個決策，與計時器的決策屬於同一場、同一局、同一個開局世代；
     *   - 客戶端持有的就是計時器的那一個決策（[held]）。
     * - 其他情況都是 [DecisionResolution.None]，例如不是在場真人、對局已結束、沒有計時器、沒有計時資格或換局換場。
     *
     * @param game 場地的權威對局。沒有對局時為 `null`。
     * @param observerId 觀察者。
     * @param timers 場地目前以玩家索引的計時器。
     * @param loadGeneration 讀到 [game] 的權威狀態載入代數。
     * @param held 客戶端目前持有的決策。沒有時為 `null`。
     * @return 觀察者的決策元件。
     */
    fun resolve(
        game: Game?,
        observerId: Uuid,
        timers: Map<Uuid, ActiveDecisionTimer>,
        loadGeneration: Long,
        held: PlayerDecisionIdentity?,
    ): DecisionResolution {
        if (game == null || !isSeated(game, observerId)) return DecisionResolution.None
        val timer = timers[observerId]?.takeIf { it.loadGeneration == loadGeneration } ?: return DecisionResolution.None
        val target = isolated(game, observerId) { authorityResolver.resolve(game)[observerId] } ?: return DecisionResolution.None
        if (target == timer.decision) return DecisionResolution.Active(timer)
        val sameOpening = target.matchId == timer.decision.matchId &&
            target.roundSerial == timer.decision.roundSerial &&
            target.openingGeneration == timer.decision.openingGeneration
        return if (sameOpening && held == timer.decision) DecisionResolution.Unsettled else DecisionResolution.None
    }

    /**
     * 產生決策提示。
     *
     * @param game 判斷決策時讀到的對局。
     * @param observerId 做決策的觀察者。
     * @param decision 對局正在等他做的決策。
     * @return 決策提示。平台不提供或規則程式碼失敗時為 `null`。
     */
    fun prompt(game: Game, observerId: Uuid, decision: PlayerDecisionIdentity): ObserverDecisionPrompt? = isolated(game, observerId) {
        promptProjector.project(game, observerId, decision)
    }

    /** 執行規則提供的程式碼。可隔離的失敗通知後回傳 `null`，不可隔離的失敗往外傳。 */
    private inline fun <T : Any> isolated(game: Game, observerId: Uuid, block: () -> T?): T? = try {
        block()
    } catch (failure: Throwable) {
        if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
        failureListener.onDegradedProjection(game, observerId, failure)
        null
    }

    /** [Companion.isSeated] 所在的伴生物件。 */
    companion object {
        /**
         * 判斷觀察者是不是對局的在場真人，見 [ObserverRole.SEATED]。
         *
         * @param game 對局。
         * @param observerId 觀察者。
         * @return 是在場真人時為 true。
         */
        fun isSeated(game: Game, observerId: Uuid): Boolean = ObserverRole.roleOf(game, observerId, isTracking = false, isInteracting = false) == ObserverRole.SEATED
    }
}
