package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [WinPresentationProbe]，依登記順序通知。沒有登記時什麼都不做。 */
class WinPresentationProbes : WinPresentationProbe {
    /** 依登記順序通知的探針。 */
    private val probes = CopyOnWriteArrayList<WinPresentationProbe>()

    /**
     * 登記一個探針。
     *
     * @param probe 要登記的探針。
     */
    fun register(probe: WinPresentationProbe) {
        probes += probe
    }

    /** 有沒有登記任何探針。呼叫端沒有登記時可略過只為探針準備的資料。 */
    val isActive: Boolean
        get() = probes.isNotEmpty()

    override fun afterReorderInstalled(tableId: Uuid, tileIds: List<Uuid>) = probes.forEach { it.afterReorderInstalled(tableId, tileIds) }

    override fun afterShowcaseTileHidden(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible) = probes.forEach {
        it.afterShowcaseTileHidden(tableId, tileId, hideStep)
    }

    override fun beforeVisibilityRestore(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible?) = probes.forEach {
        it.beforeVisibilityRestore(tableId, tileId, hideStep)
    }

    override fun winPresentationSettled(tableId: Uuid, settlement: WinPresentationSettlement) = probes.forEach { it.winPresentationSettled(tableId, settlement) }

    override fun exhaustiveDrawScheduled(publication: ExhaustiveDrawPublication) = probes.forEach { it.exhaustiveDrawScheduled(publication) }

    override fun suppressesExhaustiveDrawCapture(publication: ExhaustiveDrawPublication): Boolean = probes.any {
        it.suppressesExhaustiveDrawCapture(publication)
    }

    override fun exhaustiveDrawStarted(publication: ExhaustiveDrawPublication) = probes.forEach { it.exhaustiveDrawStarted(publication) }

    override fun beforeExhaustiveDrawPreparation(publication: ExhaustiveDrawPublication) = probes.forEach {
        it.beforeExhaustiveDrawPreparation(publication)
    }

    override fun exhaustiveDrawBodyEnded(publication: ExhaustiveDrawPublication) = probes.forEach { it.exhaustiveDrawBodyEnded(publication) }

    override fun exhaustiveDrawFinished(publication: ExhaustiveDrawPublication, outcome: ExhaustiveDrawOutcome) = probes.forEach {
        it.exhaustiveDrawFinished(publication, outcome)
    }

    override fun exhaustiveDrawPublicationFailed(tableId: Uuid, failure: Throwable) = probes.forEach {
        it.exhaustiveDrawPublicationFailed(tableId, failure)
    }
}
