package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPreviewPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.toDomain
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.ClientDecisionPromptStore
import kotlin.uuid.Uuid

/**
 * 套用伺服器送來的決策狀態：倒數與決策提示。在用戶端主執行緒呼叫。
 *
 * - 對局的決策狀態只在同步輪次等於目前的輪次時套用；其他輪次的狀態可能屬於已取代的同步，直接忽略。
 * - 開發用的決策預覽不比對同步輪次。
 * - 沒有決策時停止該場地的倒數與提示；有決策時以送出當下的剩餘時間與速率取代倒數。
 *
 * @property currentEpoch 目前的同步輪次；還沒有同步時為 null。
 * @property timers 決策倒數。
 * @property prompts 決策提示。
 */
internal class ClientDecisionReceiver(
    private val currentEpoch: () -> Long?,
    private val timers: ClientDecisionTimerStateStore,
    private val prompts: ClientDecisionPromptStore,
) {
    /**
     * 套用一個場地的決策狀態。
     *
     * @param payload 伺服器送來的狀態。
     */
    fun receive(payload: ObserverDecisionPayloadDto) {
        if (payload.epoch != currentEpoch()) return
        val venueId = parseCanonicalUuid(payload.venueId)
        when (val decision = payload.decision) {
            ObserverDecisionDto.None -> stop(venueId)
            is ObserverDecisionDto.Active -> apply(venueId, decision.status)
        }
    }

    /**
     * 套用開發用的決策預覽。
     *
     * @param payload 伺服器送來的預覽。
     */
    fun receivePreview(payload: DecisionPreviewPayloadDto) {
        val previewId = parseCanonicalUuid(payload.previewId)
        val status = payload.status
        if (status == null) stop(previewId) else apply(previewId, status)
    }

    /**
     * 停止一個場地的倒數與提示。
     *
     * @param venueId 場地。
     */
    private fun stop(venueId: Uuid) {
        timers.stop(venueId)
        prompts.stop(venueId)
    }

    /**
     * 以送出當下的剩餘時間、速率與提示更新一個場地。
     *
     * @param venueId 場地。
     * @param status 送出當下的狀態。
     */
    private fun apply(venueId: Uuid, status: DecisionTimerStatusDto) {
        timers.apply(
            gameId = venueId,
            phase = status.phase.toDomain(),
            baseRemaining = status.baseRemaining,
            reserveRemaining = status.reserveRemaining,
            pace = status.pace,
        )
        prompts.apply(venueId, status.prompt)
    }
}
