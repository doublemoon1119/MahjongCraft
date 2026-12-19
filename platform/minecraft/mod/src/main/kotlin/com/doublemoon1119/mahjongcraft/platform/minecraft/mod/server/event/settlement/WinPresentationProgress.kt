package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationSettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationInstallRecorder
import kotlin.uuid.Uuid

/**
 * 一次和牌演出已經安裝的部分。各呈現元件在安裝點記錄，演出結束時（成功或丟錯）依這份紀錄延展時間軸與收尾。
 *
 * - 慶祝演出在改動牌的動畫佇列之前，先記下要動到的牌與保守的結束時間；特效、展示舞台與結算面板在確實生成後才記錄；
 *   每張牌排入隱形之後才記錄。
 * - 時間軸只延展到已記錄的結束時間；恢復可見只處理已記錄的隱形牌。
 * - 續打時的蓋牌對象不靠這份紀錄，依桌況取所有贏家的立牌，什麼都沒記錄時也照樣蓋牌。
 */
internal class WinPresentationProgress : WinCelebrationInstallRecorder {
    /** 慶祝演出排入動畫的牌。 */
    private val celebrated = linkedSetOf<Uuid>()

    /** 展示排入隱形的牌，與排入的那個隱形步驟。 */
    private val hidden = linkedMapOf<Uuid, AnimationStep.SetInvisible>()

    /** 已記錄的各段中最晚的結束時間。什麼都還沒安裝時為 null。 */
    var latestEndGameTime: Long? = null
        private set

    /** 不含只列分數變化的面板，已記錄的各段中最晚的結束時間。續打時的收尾從這裡開始。什麼都還沒安裝時為 null。 */
    private var latestHoldingEndGameTime: Long? = null

    /** 展示舞台的結束時間。舞台沒有生成時為 null。 */
    var showcaseEndGameTime: Long? = null
        private set

    /** 慶祝演出排入動畫的牌。 */
    val celebratedTileIds: Set<Uuid> get() = celebrated

    /** 展示排入隱形的牌，與可交給 `removeQueuedStep` 精準移除的隱形步驟。 */
    val hiddenTiles: Map<Uuid, AnimationStep.SetInvisible> get() = hidden

    override fun recordTiles(tileIds: Collection<Uuid>, endGameTime: Long) {
        celebrated += tileIds
        recordEnd(endGameTime)
    }

    /**
     * 記下一段已經生成的演出（例如慶祝特效或結算面板）的結束時間。
     *
     * @param endGameTime 這一段結束的絕對世界遊戲時間。
     */
    fun recordEnd(endGameTime: Long) {
        latestEndGameTime = maxOf(latestEndGameTime ?: endGameTime, endGameTime)
        latestHoldingEndGameTime = maxOf(latestHoldingEndGameTime ?: endGameTime, endGameTime)
    }

    /**
     * 記下只列分數變化的面板（例如中途胡牌）的結束時間。它照樣是整段演出的一部分，但續打不等它播完，見
     * [continuingCleanupStartGameTime]。
     *
     * @param endGameTime 面板結束的絕對世界遊戲時間。
     */
    fun recordScoreOnlyPanel(endGameTime: Long) {
        latestEndGameTime = maxOf(latestEndGameTime ?: endGameTime, endGameTime)
    }

    /**
     * 記下已經生成的展示舞台。
     *
     * @param endGameTime 舞台結束的絕對世界遊戲時間。
     */
    fun recordShowcaseStage(endGameTime: Long) {
        showcaseEndGameTime = endGameTime
        recordEnd(endGameTime)
    }

    /**
     * 記下一張已經排入隱形的牌。
     *
     * @param tileId 被隱形的真實牌。
     * @param hideStep 排入的隱形步驟物件。
     */
    fun recordHidden(tileId: Uuid, hideStep: AnimationStep.SetInvisible) {
        hidden[tileId] = hideStep
    }

    /**
     * 收尾開始的時間：演出開始時間與已記錄各段結束時間中最晚的。
     *
     * @param startGameTime 演出最早開始的絕對世界遊戲時間。
     * @return 收尾開始的絕對世界遊戲時間。
     */
    fun cleanupStartGameTime(startGameTime: Long): Long = maxOf(startGameTime, latestEndGameTime ?: startGameTime)

    /**
     * 續打時收尾開始的時間：同 [cleanupStartGameTime]，但不等只列分數變化的面板，面板與續打同時進行。
     *
     * @param startGameTime 演出最早開始的絕對世界遊戲時間。
     * @return 收尾開始的絕對世界遊戲時間。
     */
    fun continuingCleanupStartGameTime(startGameTime: Long): Long = maxOf(startGameTime, latestHoldingEndGameTime ?: startGameTime)

    /**
     * 這份紀錄的快照，交給開發工具的探針。
     *
     * @param roundContinues 和牌後本局是否繼續。
     * @param completedNormally 演出本體是否沒有丟錯就結束。
     * @param startGameTime 演出最早開始的絕對世界遊戲時間。
     * @return 快照。
     */
    fun settlement(roundContinues: Boolean, completedNormally: Boolean, startGameTime: Long): WinPresentationSettlement = WinPresentationSettlement(
        roundContinues = roundContinues,
        completedNormally = completedNormally,
        startGameTime = startGameTime,
        latestEndGameTime = latestEndGameTime,
        showcaseEndGameTime = showcaseEndGameTime,
        cleanupStartGameTime = if (roundContinues) continuingCleanupStartGameTime(startGameTime) else cleanupStartGameTime(startGameTime),
        celebratedTileIds = celebrated.toSet(),
        hiddenTiles = hidden.toMap(),
    )
}
