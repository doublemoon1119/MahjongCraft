package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorldWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/*
 * 結算面板各階段完整顯示時的截圖。
 *
 * - 面板有淡入淡出與逐列揭曉，剛確認顯示的那一刻還是透明的，所以停在每個階段內容全部出現、還沒開始淡出的那一刻再截圖。
 * - 停的時刻以伺服器上的結算實體計算，在觀察暫停中推進世界，與加速或原速無關。
 * - 呼叫後世界停在觀察暫停中，由呼叫端放行。
 */

/** 停住的時刻與階段結束之間保留的刻數，落在淡出之前。 */
private const val BEFORE_FADE_OUT_TICKS = 20L

/** 最後一列揭曉之後等它的揭曉動畫播完的刻數。 */
private const val AFTER_REVEAL_TICKS = 20L

/** 排行落定之後等名次動畫停下、收付明細展開完的刻數。 */
internal const val AFTER_RANKING_SETTLED_TICKS = SettlementBreakdownTiming.EXPAND_DELAY_TICKS + SettlementBreakdownTiming.EXPAND_TICKS + 10L

/**
 * 依序停在和牌結算每位贏家的詳情與分數排行完整顯示的時刻，各截兩張牌桌的圖。
 *
 * @param name 截圖名稱的前綴。
 * @param tableId 牌桌。
 * @return 每一次都停好時為 true；失敗時已記為檢查。
 */
internal suspend fun AutotestContext.winSettlementScreenshots(name: String, tableId: Uuid): Boolean {
    val winners = onServer { server -> winSettlement(server, tableId)?.winners?.size } ?: 0
    if (!check("A win settlement is on table $tableId for $name", winners > 0)) return false
    for (index in 0 until winners) {
        val subject = "$name winner ${index + 1}"
        val held = holdWorldWhen(subject) { server ->
            winSettlement(server, tableId)?.let { entity ->
                server.overworld().gameTime >= entity.startGameTime + entity.fullyShownTick(index)
            } == true
        }
        if (!held) return false
        tableScreenshots("$name-winner-${index + 1}")
    }
    val ranked = holdWorldWhen("$name ranking") { server ->
        winSettlement(server, tableId)?.let { entity ->
            val settled = entity.rankingSettledTick() + AFTER_RANKING_SETTLED_TICKS
            server.overworld().gameTime >= entity.startGameTime + settled
        } == true
    }
    if (!ranked) return false
    tableScreenshots("$name-ranking")
    return true
}

/**
 * 依序停在流局結算聽牌資訊（有的話）與分數排行完整顯示的時刻，各截兩張牌桌的圖。
 *
 * @param name 截圖名稱的前綴。
 * @param tableId 牌桌。
 * @return 每一次都停好時為 true；失敗時已記為檢查。
 */
internal suspend fun AutotestContext.drawSettlementScreenshots(name: String, tableId: Uuid): Boolean {
    val confirmed = holdWorldWhen("$name shown") { server -> drawSettlement(server, tableId) != null }
    if (!confirmed) return false
    val information = onServer { server -> drawSettlement(server, tableId)?.let { it.hasInformationPhase to it.players.size } }
    if (!check("A draw settlement is on table $tableId for $name", information != null) || information == null) return false
    val (hasInformationPhase, players) = information
    if (hasInformationPhase) {
        val revealed = ExhaustiveDrawSettlementPresentationEntity.informationRowRevealTick(players - 1) + AFTER_REVEAL_TICKS
        if (!holdWorldWhen("$name information") { server -> reached(server, tableId, revealed) }) return false
        tableScreenshots("$name-information")
    }
    val settled = ExhaustiveDrawSettlementPresentationEntity.rankingSettledSoundTick(hasInformationPhase) + AFTER_RANKING_SETTLED_TICKS
    if (!holdWorldWhen("$name ranking") { server -> reached(server, tableId, settled) }) return false
    tableScreenshots("$name-ranking")
    return true
}

/**
 * 流局結算是否已演出到第 [tick] 刻。
 *
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @param tick 從演出開始算起的刻數。
 * @return 已演出到時為 true。
 */
private fun reached(server: MinecraftServer, tableId: Uuid, tick: Long): Boolean = drawSettlement(server, tableId)?.let { entity ->
    server.overworld().gameTime >= entity.startGameTime + tick
} == true

/**
 * 一位贏家的詳情全部揭曉、還沒開始淡出的時刻。
 *
 * @param winnerIndex 第幾位贏家，從 0 開始。
 * @return 從演出開始算起的刻數。
 */
internal fun WinSettlementPresentationEntity.fullyShownTick(winnerIndex: Int): Long {
    val end = if (winnerIndex + 1 < winners.size) winnerStartTick(winnerIndex + 1) else rankingStartTick()
    return end - BEFORE_FADE_OUT_TICKS
}

/**
 * 牌桌上已確認顯示的和牌結算。
 *
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @return 結算實體。沒有時為 null。
 */
internal fun winSettlement(server: MinecraftServer, tableId: Uuid): WinSettlementPresentationEntity? = confirmedOn<WinSettlementPresentationEntity>(server, tableId)

/**
 * 牌桌上已確認顯示的流局結算。
 *
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @return 結算實體。沒有時為 null。
 */
internal fun drawSettlement(server: MinecraftServer, tableId: Uuid): ExhaustiveDrawSettlementPresentationEntity? = confirmedOn<ExhaustiveDrawSettlementPresentationEntity>(server, tableId)

/**
 * 牌桌上指定種類、已確認顯示的演出實體。
 *
 * @param T 演出實體的種類。
 * @param server 伺服器。
 * @param tableId 牌桌。
 * @return 演出實體。沒有時為 null。
 */
internal inline fun <reified T : TablePresentationEntity> confirmedOn(server: MinecraftServer, tableId: Uuid): T? = server.overworld().allEntities
    .filterIsInstance<T>()
    .firstOrNull { entity -> entity.managedTableId == tableId && entity.displayConfirmed }
