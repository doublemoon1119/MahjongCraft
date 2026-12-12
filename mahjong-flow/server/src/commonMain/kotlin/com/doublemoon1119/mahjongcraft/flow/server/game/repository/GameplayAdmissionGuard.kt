package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameplayAdmission
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** 推進對局的讀取或寫入遇到不准許遊戲推進，這筆寫入沒有發生。由 [GameplayAdmission.guarding] 的呼叫端得知，不外流。 */
internal class GameplayHeldException : VenueWorkSupersededException("Gameplay is held; the progression write did not happen")

/**
 * 遊戲推進的守門：這段流程的每一筆權威寫入，以及作為依據的讀取，都要在准許遊戲推進時發生。
 *
 * - 在權威交易內、執行修改區塊之前檢查；不准許時記下並丟出 [GameplayHeldException]，這筆寫入不生效。
 * - 只在單一協程內依序使用。
 *
 * @property admission 准許狀態。
 */
internal class GameplayAdmissionGuard(private val admission: GameplayAdmission) : AbstractCoroutineContextElement(Key) {
    /** 這段流程是否曾因不准許而停止一筆讀取或寫入。 */
    var held = false
        private set

    /**
     * 檢查現在是否准許。
     *
     * @throws GameplayHeldException 不准許。
     */
    fun check() {
        if (admission.isOpen()) return
        held = true
        throw GameplayHeldException()
    }

    /** 在協程情境中查詢 [GameplayAdmissionGuard] 的 key。 */
    companion object Key : CoroutineContext.Key<GameplayAdmissionGuard>
}

/**
 * 依目前協程的守門（見 [GameplayAdmission.guarding]）檢查這筆讀取或寫入。沒有守門時不做任何事。
 *
 * 權威交易已在交易內檢查；交易之前就會造成可見改變的步驟（例如開局前讓玩家入座）也在那之前呼叫。
 *
 * @throws VenueWorkSupersededException 不准許遊戲推進。由 [GameplayAdmission.guarding] 轉成 null。
 */
suspend fun checkGameplayAdmission() {
    currentCoroutineContext()[GameplayAdmissionGuard]?.check()
}

/**
 * 在 [this] 的守門下執行推進對局的流程 [block]，見 [GameplayAdmissionGuard]。
 *
 * - 流程內被守門擋下的讀取或寫入沒有發生；不論流程自己把它轉成停止結果或往外丟，這裡都回傳 null。
 * - 已經生效的寫入維持生效，呼叫端等到再次准許後重新讀取並判斷。
 *
 * @param T 結果型別。
 * @param block 流程。
 * @return [block] 的結果。流程曾被守門擋下時為 null。
 */
suspend fun <T> GameplayAdmission.guarding(block: suspend () -> T): T? {
    val guard = GameplayAdmissionGuard(this)
    val result = try {
        withContext(guard) { block() }
    } catch (_: GameplayHeldException) {
        return null
    }
    return result.takeUnless { guard.held }
}

/**
 * 等到准許遊戲推進，在 [this] 的守門下執行 [block]（見 [guarding]）；被擋下時等到再次准許後重新執行。
 *
 * [block] 的權威寫入只在准許時發生；每次重新執行都要從新的讀取開始，不沿用被擋下那次的結果。
 *
 * @param T 結果型別。
 * @param block 推進遊戲的工作。
 * @return [block] 沒有被擋下的那一次結果。
 */
suspend fun <T : Any> GameplayAdmission.runAdmitted(block: suspend () -> T): T {
    while (true) {
        awaitOpen()
        guarding(block)?.let { return it }
    }
}
