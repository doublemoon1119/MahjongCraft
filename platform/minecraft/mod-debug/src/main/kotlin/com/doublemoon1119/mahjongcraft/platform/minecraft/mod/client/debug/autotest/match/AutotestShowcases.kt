package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import kotlin.uuid.Uuid

/**
 * 等展示演到指定的刻數。展示舞台提早消失時以失敗結束。
 *
 * @param showcase 展示舞台。
 * @param tick 從展示開始算起的刻數。
 * @return 演到時為 true。結果已記為一項檢查。
 */
internal suspend fun AutotestContext.awaitShowcaseTick(showcase: WinCelebrationShowcaseEntity, tick: Long): Boolean = awaitCheck(
    name = "The showcase reaches tick $tick",
    operation = "showcase tick $tick",
) {
    when {
        showcase.isRemoved -> AutotestWaitOutcome.Failed("The showcase stage disappeared")
        showcase.elapsedTicks(0f) >= tick -> AutotestWaitOutcome.Ready(Unit)
        else -> AutotestWaitOutcome.Pending("At tick ${showcase.elapsedTicks(0f)}")
    }
} != null

/**
 * 等和牌的展示舞台出現。結算面板先出現時以失敗結束。
 *
 * @param tableId 牌桌。
 * @param name 檢查名稱。
 * @return 展示舞台。沒有等到時為 null，失敗已記為檢查。
 */
internal suspend fun AutotestContext.awaitShowcaseStage(tableId: Uuid, name: String): WinCelebrationShowcaseEntity? = awaitCheck(
    name = name,
    operation = "the showcase stage",
) {
    val entities = client.level?.entitiesForRendering()?.toList().orEmpty()
    val stage = entities.filterIsInstance<WinCelebrationShowcaseEntity>().firstOrNull { it.managedTableId == tableId }
    when {
        stage != null -> AutotestWaitOutcome.Ready(stage)
        entities.any { it is WinSettlementPresentationEntity && it.managedTableId == tableId } -> AutotestWaitOutcome.Failed("The settlement panel spawned without a showcase")
        else -> AutotestWaitOutcome.Pending("No showcase stage yet")
    }
}
