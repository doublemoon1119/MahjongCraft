package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/**
 * 讓自動測試宣告指定場地中哪些決策的倒數可以跟著伺服器加速，例如測試就是要等倒數用完。只影響自動測試的刻速，不影響計時本身。
 *
 * - 每次 [open] 交出一個宣告，任一個沒關的宣告允許時就可以加速；關掉一個宣告不影響其他宣告。
 * - 可在任何執行緒呼叫。
 */
internal class DebugFastCountdown {
    /** 沒關的宣告。 */
    private val declarations = CopyOnWriteArrayList<Declaration>()

    /**
     * 讓場地中符合條件的決策的倒數可以加速，直到交出的宣告關掉。
     *
     * @param venueId 場地。
     * @param allowed 一個決策的倒數是否可以加速。在伺服器執行緒呼叫，須快、不得丟錯。
     * @return 宣告。
     */
    fun open(venueId: Uuid, allowed: (PlayerDecisionIdentity) -> Boolean): AutoCloseable = Declaration(venueId, allowed).also(declarations::add)

    /**
     * 場地中一個決策的倒數目前是否可以加速。
     *
     * @param venueId 場地。
     * @param decision 倒數中的決策。
     * @return 有沒關的宣告允許時為 true。
     */
    fun allows(venueId: Uuid, decision: PlayerDecisionIdentity): Boolean = declarations.any { it.venueId == venueId && it.allowed(decision) }

    /**
     * 一個宣告。以物件本身區分。
     *
     * @property venueId 場地。
     * @property allowed 一個決策的倒數是否可以加速。
     */
    private inner class Declaration(val venueId: Uuid, val allowed: (PlayerDecisionIdentity) -> Boolean) : AutoCloseable {
        override fun close() {
            declarations -= this
        }
    }
}
