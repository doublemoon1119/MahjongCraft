package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestObservationPauses
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer

/*
 * 步驟使用觀察暫停（見 [AutotestObservationPauses]）的用戶端操作。
 *
 * - 暫停開始後，等用戶端處理到這一次的凍結通知（見 [AutotestClientFreezes]）才算停好：之前的狀態都已送達，畫面不再變化。
 * - 加速與原速的一輪都用同一套暫停，所以兩者在同一個遊戲時間觀察。
 * - 有期限的事在暫停中一刻一刻推進著等（見 [stepHeldWorldUntil]），用掉的刻數每次都一樣，不靠世界照常運行時的時間餘裕。
 */

/**
 * 這個伺服器能不能使用觀察暫停。
 *
 * @return 能使用時為 true。
 */
internal suspend fun AutotestContext.observationPauseAvailable(): Boolean = onServer(AutotestObservationPauses::available)

/**
 * 當場暫停世界並等用戶端套用。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @return 停好時為 true；失敗時已記為一項檢查。
 */
internal suspend fun AutotestContext.holdWorld(subject: String): Boolean {
    val before = AutotestClientFreezes.count()
    if (!check("The world holds for $subject", onServer(AutotestObservationPauses::hold))) return false
    return awaitClientHold(subject, before)
}

/**
 * 放行目前的暫停，讓世界推進到主世界遊戲時間 [gameTime] 的那一刻結束時再暫停，並等用戶端套用，見 [holdWorldWhen]。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param gameTime 要停在的主世界遊戲時間。
 * @return 停好時為 true；失敗時已記為一項檢查。
 */
internal suspend fun AutotestContext.advanceHeldWorldTo(subject: String, gameTime: Long): Boolean = holdWorldWhen("$subject at world time $gameTime") { server -> server.overworld().gameTime >= gameTime }

/**
 * 登記在 [condition] 成立的那一刻結束時暫停世界，放行目前的暫停（有的話），等暫停開始並等用戶端套用。
 *
 * - 登記與放行在同一個伺服器工作內完成，所以不會錯過那一刻。
 * - 條件在伺服器每一刻結束時檢查，適合由伺服器端的事件觸發，例如某個限時演出已確認顯示。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param condition 在伺服器主執行緒呼叫的條件。
 * @return 停好時為 true；失敗時已記為一項檢查。
 */
internal suspend fun AutotestContext.holdWorldWhen(subject: String, condition: (MinecraftServer) -> Boolean): Boolean {
    val before = AutotestClientFreezes.count()
    val reached = onServer { server -> AutotestObservationPauses.holdWhen(server, condition).also { AutotestObservationPauses.release(server) } }
    return awaitHold(subject, ArmedHold(reached, before))
}

/**
 * 登記好、還沒開始的暫停，見 [armHold]。
 *
 * @property reached 暫停開始時以 true 完成。
 * @property before 登記之前讀到的用戶端凍結次數。
 */
internal class ArmedHold(val reached: Deferred<Boolean>, val before: Long)

/**
 * 登記在 [condition] 成立的那一刻結束時暫停世界，不等它開始；之後以 [awaitHold] 等。適合在觸發演出的操作之前先登記，
 * 不會錯過演出出現的那一刻。世界正在暫停時不放行。
 *
 * @param condition 在伺服器主執行緒呼叫的條件。
 * @return 登記的暫停。
 */
internal suspend fun AutotestContext.armHold(condition: (MinecraftServer) -> Boolean): ArmedHold {
    val before = AutotestClientFreezes.count()
    return ArmedHold(onServer { server -> AutotestObservationPauses.holdWhen(server, condition) }, before)
}

/**
 * 觸發一件有期限的事，在它出現的那一刻觀察。
 *
 * 先登記 [condition]，執行 [trigger]，在伺服器上 [condition] 第一次成立的刻末停住世界，用戶端套用後執行 [observe]，最後放行。
 * 用戶端一定在那件事到期前收到，加速與原速截到的也是同一個畫面。伺服器不能觀察暫停時記為失敗的檢查。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param condition 伺服器上該停住的條件，在伺服器執行緒上判斷。
 * @param trigger 觸發那件事；失敗時回傳 false，失敗已記錄。
 * @param observe 觀察那件事；失敗時回傳 false，失敗已記錄。
 * @return 全部完成時為 true；失敗已記為檢查。
 */
internal suspend fun AutotestContext.observeWhen(
    subject: String,
    condition: (MinecraftServer) -> Boolean,
    trigger: suspend () -> Boolean,
    observe: suspend () -> Boolean,
): Boolean {
    if (!check("The world can hold for $subject", observationPauseAvailable())) return false
    val armed = armHold(condition)
    try {
        return trigger() && awaitHold(subject, armed) && observe()
    } finally {
        withContext(NonCancellable) { releaseWorld() }
    }
}

/**
 * 等 [armed] 的暫停開始並等用戶端套用。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param armed 登記的暫停。
 * @return 停好時為 true；失敗時已記為一項檢查。
 */
internal suspend fun AutotestContext.awaitHold(subject: String, armed: ArmedHold): Boolean {
    val held = awaitDeferred("the hold for $subject", armed.reached)
    if (!check("The world holds for $subject", (held as? AutotestWaitResult.Ready)?.value == true, "$held")) return false
    return awaitClientHold(subject, armed.before)
}

/**
 * 在觀察暫停中一刻一刻推進世界，每停一次就判斷 [outcome]，直到它等到或不可能等到。
 *
 * - 每次推進一刻，停在那一刻結束時並等用戶端套用，所以判斷時用戶端已處理伺服器在那一刻之前送出的狀態。結果只取決於經過的
 *   刻數，與加速、原速或機器快慢無關。
 * - 推進 [maxTicks] 刻仍沒有等到時失敗。
 * - 呼叫前世界要已在觀察暫停中；結束時世界仍在暫停中（推進失敗時除外），由呼叫端放行。
 *
 * @param T 等到時得到的值的型別。
 * @param subject 要觀察的對象，寫入等待紀錄與失敗原因。
 * @param maxTicks 最多推進的刻數。
 * @param outcome 每次停住時的判斷。
 * @return 等到的值或失敗原因。
 */
internal suspend fun <T> AutotestContext.stepHeldWorldUntil(subject: String, maxTicks: Long, outcome: suspend () -> AutotestWaitOutcome<T>): AutotestWaitResult<T> {
    var stepped = 0L
    while (true) {
        when (val current = outcome()) {
            is AutotestWaitOutcome.Ready -> return AutotestWaitResult.Ready(current.value)
            is AutotestWaitOutcome.Failed -> return AutotestWaitResult.Failed(current.reason)
            is AutotestWaitOutcome.Pending -> if (stepped >= maxTicks) return AutotestWaitResult.Failed("$subject: still pending after $stepped held ticks, ${current.observation}")
        }
        holdNextTick(subject)?.let { reason -> return AutotestWaitResult.Failed(reason) }
        stepped++
    }
}

/**
 * 等條件成立，依 [pace] 決定世界怎麼前進：照常運行時見 [AutotestContext.waitUntil]，停在觀察暫停中時見 [stepHeldWorldUntil]。
 *
 * @param pace 世界前進的方式。
 * @param condition 每次檢查的條件。
 * @return 條件成立時為 true。
 */
internal suspend fun AutotestContext.waitUntil(pace: WorldPace, condition: suspend () -> Boolean): Boolean = when (pace) {
    WorldPace.Running -> waitUntil(condition = condition)
    is WorldPace.Held -> {
        val result = stepHeldWorldUntil(pace.subject, pace.maxTicks) { if (condition()) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Not yet") }
        result is AutotestWaitResult.Ready
    }
}

/**
 * 放行目前的暫停，停在下一刻結束時並等用戶端套用。不記檢查。
 *
 * @param subject 要觀察的對象，寫入等待紀錄與失敗原因。
 * @return 停好時為 null；否則為失敗原因。
 */
private suspend fun AutotestContext.holdNextTick(subject: String): String? {
    val before = AutotestClientFreezes.count()
    val reached = onServer { server ->
        AutotestObservationPauses.holdAt(server, server.overworld().gameTime + 1).also { AutotestObservationPauses.release(server) }
    }
    val held = awaitDeferred("the next held tick for $subject", reached)
    if ((held as? AutotestWaitResult.Ready)?.value != true) return "The world does not hold the next tick for $subject: $held"
    val applied = awaitOutcome("the client applies the next held tick for $subject") {
        if (AutotestClientFreezes.count() > before) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("${AutotestClientFreezes.count()} freezes applied")
    }
    return (applied as? AutotestWaitResult.Failed)?.reason
}

/**
 * 結束暫停並取消登記中的暫停時刻，等到伺服器重新准許遊戲推進。伺服器已停止時不做事。在 `finally` 呼叫時由呼叫端放在
 * [NonCancellable] 中。
 *
 * 解除凍結到下一刻開始之間，伺服器仍拒絕玩家的操作；不等的話，放行後立刻送出的操作可能在這段空檔被拒絕。
 */
internal suspend fun AutotestContext.releaseWorld() {
    val server = client.singleplayerServer ?: return
    if (!server.isRunning) return
    val released = onServer { current ->
        AutotestObservationPauses.cancelTarget(current)
        AutotestObservationPauses.release(current)
    }
    if (!released) return
    val admission = AutotestWorldServices.debug().gameplayAdmission
    val admitted = awaitOutcome("the server admits gameplay after the hold") {
        if (admission.isOpen()) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Gameplay is still held")
    }
    if (admitted is AutotestWaitResult.Failed) check("The server admits gameplay after the hold", passed = false, detail = admitted.reason)
}

/**
 * 步驟結束時確認沒有留下觀察暫停：留下的暫停或登記的時刻一律放行並取消，並記為一項失敗的檢查。伺服器已停止時不做事。
 * 在 `finally` 呼叫時由呼叫端放在 [NonCancellable] 中。
 */
internal suspend fun AutotestContext.checkWorldReleased() {
    val server = client.singleplayerServer ?: return
    if (!server.isRunning) return
    val left = onServer { current ->
        val pending = AutotestObservationPauses.holding(current) || AutotestObservationPauses.pending(current)
        AutotestObservationPauses.cancelTarget(current)
        AutotestObservationPauses.release(current)
        pending
    }
    if (left) check("The step releases its observation pause", passed = false)
}

/**
 * 在暫停中執行 [block]：先當場暫停，結束時（含失敗與取消）一定放行。
 *
 * @param T 結果型別。
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param block 暫停期間的工作。
 * @return [block] 的結果；暫停失敗時為 null。
 */
internal suspend fun <T : Any> AutotestContext.whileWorldHeld(subject: String, block: suspend () -> T?): T? {
    try {
        if (!holdWorld(subject)) return null
        return block()
    } finally {
        withContext(NonCancellable) { releaseWorld() }
    }
}

/**
 * 等用戶端處理到 [before] 之後的下一次凍結通知。
 *
 * @param subject 要觀察的對象，寫入檢查名稱。
 * @param before 暫停之前讀到的次數。
 * @return 處理到時為 true；失敗時已記為一項檢查。
 */
private suspend fun AutotestContext.awaitClientHold(subject: String, before: Long): Boolean = check("The client applies the hold for $subject", waitUntil { AutotestClientFreezes.count() > before })
