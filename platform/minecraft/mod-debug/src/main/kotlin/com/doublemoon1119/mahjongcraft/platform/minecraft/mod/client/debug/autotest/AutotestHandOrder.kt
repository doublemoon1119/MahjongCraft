package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.SeatedHandFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.HandOrderSample
import net.minecraft.client.Minecraft
import org.koin.core.context.GlobalContext
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在桌面靜止、本人沒有待生效的手牌排列時，比對本人手牌的排列與實際牌位。以下都以畫出牌位的那一幀依據的排列、快照與場次檢查，
 * 等到那一份排列在那一幀的世界時間沒有待生效的項目、立牌與摸牌位和那一幀的快照相同、[requireTimeline] 時取自時間軸為止，
 * 見 [checkTilePositions]。快照可能比記錄同一次摸牌的時間軸項目早一幀送達，所以等到兩者一致才比對：
 *
 * - 排列的立牌（不含空格）與摸牌位，與快照中本人的立牌與摸牌位相同。
 * - 排列來自伺服器送來的時間軸時，時間軸屬於那一幀的場次；[requireTimeline] 時必須來自時間軸。
 * - 本人每張立牌與摸牌都有擺放位置：立牌依排列順序在同一列等距排開，摸牌在同一列、最後一張立牌之後一到兩個間距。
 *
 * @param label 檢查名稱中標示時機的文字。
 * @param requireTimeline 排列必須來自時間軸時為 true。
 * @param accept 畫出牌位的那一幀依據的資料另外必須符合的條件，例如等到伺服器已整理過的手牌送達。
 * @return 全部通過時為畫出牌位的那一幀依據的資料，呼叫端可在同一幀繼續讀取擺放位置。有失敗時為 null，失敗已記錄。
 */
internal suspend fun AutotestContext.checkHandOrderAtRest(
    label: String,
    requireTimeline: Boolean,
    accept: (SeatedHandFrame) -> Boolean = { true },
): SeatedHandFrame? {
    val tableId = AutotestTable.tableId ?: return null.also { check("A table is ready ($label)", passed = false) }
    if (!check("The table is idle ($label)", waitUntilTableIdle())) return null
    val settled = waitUntil { handOrderSample(tableId)?.let { isSettledAt(it, worldTime().toDouble()) } ?: true }
    if (!check("The hand order has no pending entry ($label)", settled, handOrderSample(tableId).toString())) return null
    val frame = checkTilePositions(label, tableId) {
        isSettledAt(it.sample, it.worldTime) && (!requireTimeline || it.sample.fromTimeline) && holdsSnapshotTiles(it) && accept(it)
    } ?: return null
    val sample = frame.sample
    val drawnId = frame.player.hand.lastDrawn?.id
    var passed = check(
        name = "The hand order holds the snapshot's tiles ($label)",
        passed = holdsSnapshotTiles(frame),
        detail = "order ${sample.order}, snapshot standing ${frame.player.hand.standingTiles.map { it.id }} drawn $drawnId",
    )
    passed = check("The hand order comes from a timeline when required ($label)", !requireTimeline || sample.fromTimeline, sample.toString()) && passed
    if (sample.fromTimeline) {
        passed = check("The hand order timeline belongs to the current match ($label)", sample.timelineMatchId == frame.matchId, sample.toString()) && passed
    }
    return frame.takeIf { passed }
}

/**
 * 判斷一幀依據的排列是否和同一幀快照中本人的手牌一致：排列的立牌沒有空格、與快照的立牌（不含摸牌）相同，摸牌位與快照的摸牌相同。
 *
 * @param frame 畫出牌位的那一幀依據的資料。
 * @return 一致時為 true。
 */
private fun holdsSnapshotTiles(frame: SeatedHandFrame): Boolean {
    val order = frame.sample.order
    val hand = frame.player.hand
    val drawnId = hand.lastDrawn?.id
    val snapshotStanding = hand.standingTiles.map { it.id }.filterNot { it == drawnId }.toSet()
    return order.standing.none { it == null } &&
        order.standing.size == snapshotStanding.size &&
        order.standing.toSet() == snapshotStanding &&
        order.drawnId == drawnId
}

/**
 * 等用戶端畫出一幀，其中擺放本人手牌依據的資料符合 [accept]、排列中每一張牌都有擺放位置，再比對那一幀的擺放位置與那份排列。
 *
 * - 擺放位置與依據的資料都在每一幀開始繪製時算出，讀取的是同一幀記下的結果，見 [ClientHandTileLayoutController.seatedHandFrame]。
 * - 每次都等新的一幀畫出後再讀，直到符合條件或逾時。
 *
 * @param label 檢查名稱中標示時機的文字。
 * @param tableId 本人所坐的桌子。
 * @param accept 這一幀依據的資料必須符合的條件。
 * @return 畫出那一幀依據的資料。沒等到或位置不符時為 null，失敗已記錄。
 */
internal suspend fun AutotestContext.checkTilePositions(
    label: String,
    tableId: Uuid,
    accept: (SeatedHandFrame) -> Boolean = { true },
): SeatedHandFrame? {
    val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
    var rendered: SeatedHandFrame? = null
    var detail = "no frame rendered"
    val ready = waitUntil {
        if (!waitForWorldRenderStart()) return@waitUntil false
        val inspected = controller.seatedHandFrame(tableId)
        val tiles = tileEntities()
        val unplaced = inspected?.sample?.tileIds().orEmpty().filter { id -> tiles[id]?.let(controller::display) == null }
        val accepted = inspected != null && accept(inspected)
        detail = "frame ${inspected?.sample}, accepted $accepted, without display position $unplaced"
        rendered = inspected?.takeIf { accepted && unplaced.isEmpty() }
        rendered != null
    }
    val frame = rendered.takeIf { ready }
    if (!check("The client renders a frame whose hand order is accepted and places every tile ($label)", frame != null, detail) || frame == null) return null
    return frame.takeIf { checkLayout(label, it.sample) }
}

/**
 * 比對本幀本人手牌的擺放位置與排列順序。
 *
 * @param label 檢查名稱中標示時機的文字。
 * @param sample 畫出本幀所用的排列。
 * @return 通過時為 true。失敗時已記錄。
 */
private fun AutotestContext.checkLayout(label: String, sample: HandOrderSample): Boolean {
    val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
    val tiles = tileEntities()
    val ids = sample.tileIds()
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
 * 排列在指定時間是否沒有尚未生效的項目。
 *
 * @param sample 手牌排列。
 * @param time 世界時間，包含部分 tick。沒有時為 null。
 * @return 有時間且所有項目都已生效時為 true。
 */
internal fun isSettledAt(sample: HandOrderSample, time: Double?): Boolean = time != null && sample.latestEffectiveAt.let { it == null || it <= time }

/** 排列中的立牌與摸牌，依顯示順序。 */
private fun HandOrderSample.tileIds(): List<Uuid> = order.standing.filterNotNull() + listOfNotNull(order.drawnId)

/** 用戶端世界中的牌，依 UUID。 */
private fun AutotestContext.tileEntities(): Map<Uuid, MahjongTileEntity> = currentMatchTiles(client, checkNotNull(AutotestTable.tableId))

/**
 * 客戶端載入的牌中，屬於 [tableId] 這張桌子目前那一場的牌。
 *
 * @param client 客戶端。
 * @param tableId 桌子。
 * @return 以邏輯牌識別碼為鍵的牌。
 */
internal fun currentMatchTiles(client: Minecraft, tableId: Uuid): Map<Uuid, MahjongTileEntity> = matchTiles(client, tableId, GlobalContext.get().get<ClientMahjongStateStore>().matchId(tableId))

/**
 * 客戶端載入的牌中，屬於 [tableId] 這張桌子 [matchId] 那一場的牌，例如對局狀態還沒送到用戶端的新一場。
 *
 * @param client 客戶端。
 * @param tableId 桌子。
 * @param matchId 場次；為 null 時沒有牌。
 * @return 以邏輯牌識別碼為鍵的牌。
 */
internal fun matchTiles(client: Minecraft, tableId: Uuid, matchId: Uuid?): Map<Uuid, MahjongTileEntity> = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>().orEmpty()
    .filter { tile -> !tile.isRemoved && tile.managedTableId == tableId }
    .mapNotNull { tile -> tile.snapshotTileId(matchId)?.let { it to tile } }
    .toMap()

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
