package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import kotlin.uuid.Uuid

/**
 * 一次和牌演出結算前的內容，交給 [WinPresentationProbe.winPresentationSettled]。
 *
 * @property roundContinues 和牌後本局是否繼續。
 * @property completedNormally 演出本體是否沒有丟錯就結束。
 * @property startGameTime 演出最早開始的絕對世界遊戲時間。
 * @property latestEndGameTime 已安裝各段中最晚的結束時間。什麼都沒安裝時為 null。
 * @property showcaseEndGameTime 展示舞台的結束時間。舞台沒有生成時為 null。
 * @property cleanupStartGameTime 收尾開始的絕對世界遊戲時間。
 * @property celebratedTileIds 慶祝演出排入動畫的牌。
 * @property hiddenTiles 展示排入隱形的牌與排入的隱形步驟物件。
 */
data class WinPresentationSettlement(
    val roundContinues: Boolean,
    val completedNormally: Boolean,
    val startGameTime: Long,
    val latestEndGameTime: Long?,
    val showcaseEndGameTime: Long?,
    val cleanupStartGameTime: Long,
    val celebratedTileIds: Set<Uuid>,
    val hiddenTiles: Map<Uuid, AnimationStep.SetInvisible>,
)
