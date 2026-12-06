@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.HandOrderSample
import org.koin.core.context.GlobalContext
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在桌面靜止、本人沒有待生效的手牌排列時，比對本人手牌的排列與實際牌位：
 *
 * - 排列的立牌（不含空格）與摸牌位，與快照中本人的立牌與摸牌位相同。
 * - 排列來自伺服器送來的時間軸時，時間軸屬於目前對局的場次；[requireTimeline] 時必須來自時間軸。
 * - 本人每張立牌與摸牌都有本幀的擺放位置：立牌依排列順序在同一列等距排開，摸牌在同一列、最後一張立牌之後一到兩個間距。
 *
 * @param label 檢查名稱中標示時機的文字。
 * @param requireTimeline 排列必須來自時間軸時為 true。
 * @return 全部通過時為 true。失敗時已記錄。
 */
internal suspend fun AutotestContext.checkHandOrderAtRest(label: String, requireTimeline: Boolean): Boolean {
    val tableId = AutotestTable.tableId ?: return check("A table is ready ($label)", passed = false)
    if (!check("The table is idle ($label)", waitUntilTableIdle())) return false
    val settled = waitUntil(SETTLE_TIMEOUT) { handOrderSample(tableId)?.latestEffectiveAt.let { it == null || it <= worldTime() } }
    if (!check("The hand order has no pending entry ($label)", settled, handOrderSample(tableId).toString())) return false
    // 再等一幀，讓擺放位置取自已生效的排列。
    waitTicks(1)
    val sample = handOrderSample(tableId) ?: return check("The hand order is readable ($label)", passed = false)
    val store = GlobalContext.get().get<ClientMahjongStateStore>()
    val localId = checkNotNull(client.player).uuid.toKotlinUuid()
    val hand = store.gameSnapshot(tableId)?.players?.firstOrNull { it.id == localId }?.hand ?: return check("The snapshot has the player's hand ($label)", passed = false)
    val drawnId = hand.lastDrawn?.id
    val snapshotStanding = hand.standingTiles.map { it.id }.filterNot { it == drawnId }.toSet()
    var passed = check(
        name = "The hand order holds the snapshot's tiles ($label)",
        passed = sample.order.standing.none { it == null } &&
            sample.order.standing.size == snapshotStanding.size &&
            sample.order.standing.toSet() == snapshotStanding &&
            sample.order.drawnId == drawnId,
        detail = "order ${sample.order}, snapshot standing $snapshotStanding drawn $drawnId",
    )
    passed = check("The hand order comes from a timeline when required ($label)", !requireTimeline || sample.fromTimeline, sample.toString()) && passed
    if (sample.fromTimeline) {
        passed = check("The hand order timeline belongs to the current match ($label)", sample.timelineMatchId == store.matchId(tableId), sample.toString()) && passed
    }
    return checkTilePositions(label, sample) && passed
}

/**
 * 比對本人手牌在本幀的擺放位置與排列順序。
 *
 * @param label 檢查名稱中標示時機的文字。
 * @param sample 本人手牌的排列。
 * @return 通過時為 true。失敗時已記錄。
 */
internal fun AutotestContext.checkTilePositions(label: String, sample: HandOrderSample): Boolean {
    val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
    val tiles = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>().orEmpty().associateBy { it.uuid.toKotlinUuid() }
    val ids = sample.order.standing.filterNotNull() + listOfNotNull(sample.order.drawnId)
    val positions = ids.map { id -> tiles[id]?.let(controller::display)?.position }
    if (!check("Every tile of the hand has a display position ($label)", positions.none { it == null }, ids.zip(positions).toString())) return false
    val points = positions.map { checkNotNull(it) }
    val standingCount = sample.order.standing.count { it != null }
    if (standingCount < 2) {
        return ids.size < 2 || check("The drawn tile stands apart from the hand ($label)", points.first() != points.last(), points.toString())
    }
    val first = points.first()
    val axisX = points[standingCount - 1].x - first.x
    val axisZ = points[standingCount - 1].z - first.z
    val length = sqrt(axisX * axisX + axisZ * axisZ)
    val along = points.map { ((it.x - first.x) * axisX + (it.z - first.z) * axisZ) / length }
    val across = points.map { ((it.x - first.x) * axisZ - (it.z - first.z) * axisX) / length }
    val gaps = along.take(standingCount).zipWithNext { a, b -> b - a }
    val evenlySpaced = gaps.all { abs(it - gaps.first()) < POSITION_TOLERANCE } && gaps.first() > 0
    val inOneRow = across.take(standingCount).all { abs(it) < POSITION_TOLERANCE }
    val drawnGap = along.last() - along[standingCount - 1]
    val drawnAfter = ids.size == standingCount ||
        (drawnGap > gaps.first() - POSITION_TOLERANCE && drawnGap < 2 * gaps.first() + POSITION_TOLERANCE && abs(across.last()) < POSITION_TOLERANCE)
    val ordered = evenlySpaced && inOneRow && drawnAfter
    return check("The hand tiles stand in the hand order along one row ($label)", ordered, "along $along, across $across")
}

/**
 * 讀取本人在這張桌子的手牌排列。
 *
 * @param tableId 本人所坐的桌子。
 * @return 本人的手牌排列。沒有坐在這張桌子的對局時為 null。
 */
internal fun AutotestContext.handOrderSample(tableId: Uuid): HandOrderSample? {
    val world = client.level ?: return null
    return GlobalContext.get().get<ClientHandTileLayoutController>().seatedHandOrderSample(tableId, checkNotNull(client.player).uuid.toKotlinUuid(), world.gameTime.toDouble())
}

/**
 * 目前的世界時間。
 *
 * @return 世界時間。沒有世界時為 [Long.MAX_VALUE]。
 */
internal fun AutotestContext.worldTime(): Long = client.level?.gameTime ?: Long.MAX_VALUE

/** 比對牌位時允許的誤差（格）。 */
private const val POSITION_TOLERANCE = 1.0e-3

/** 等本人的手牌排列沒有待生效項目的最長時間。 */
private val SETTLE_TIMEOUT = 30.seconds
