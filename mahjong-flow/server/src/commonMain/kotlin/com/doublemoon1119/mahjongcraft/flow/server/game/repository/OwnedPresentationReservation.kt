package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 呼叫端為自己接下來的寫入取得的呈現預備，放在這筆寫入的協程情境中。
 *
 * 命令與推進對局的寫入守門核對呈現忙碌時只排除這一個預備，見 [CommandWriteGuard]、[PresentationIdleGuard] 與
 * [GamePresentationBusyGate.isBusyFor]。
 *
 * @property gameId 預備所屬的場地。
 * @property reservation 預備。
 */
internal class OwnedPresentationReservation(val gameId: Uuid, val reservation: PresentationReservation) : AbstractCoroutineContextElement(Key) {
    /** 協程情境中的鍵。 */
    companion object Key : CoroutineContext.Key<OwnedPresentationReservation>
}

/**
 * 以 [reservation] 作為 [gameId] 這筆寫入自己的預備執行 [block]。
 *
 * @param T 結果型別。
 * @param gameId 預備所屬的場地。
 * @param reservation 呼叫端為 [block] 的寫入取得的預備。
 * @param block 寫入。
 * @return [block] 的結果。
 */
internal suspend fun <T> withOwnedPresentationReservation(gameId: Uuid, reservation: PresentationReservation, block: suspend () -> T): T = withContext(OwnedPresentationReservation(gameId, reservation)) { block() }

/**
 * 目前協程中 [gameId] 這筆寫入自己的預備。沒有時為 null。
 *
 * @param gameId 即將寫入的場地。
 * @return 預備。沒有時為 null。
 */
internal suspend fun ownedPresentationReservationFor(gameId: Uuid): PresentationReservation? = currentCoroutineContext()[OwnedPresentationReservation]?.takeIf { it.gameId == gameId }?.reservation
