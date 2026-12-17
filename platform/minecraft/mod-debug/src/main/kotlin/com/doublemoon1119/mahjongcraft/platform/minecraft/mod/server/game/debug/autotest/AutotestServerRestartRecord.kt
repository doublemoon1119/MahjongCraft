package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlinx.serialization.Serializable

/**
 * 伺服器自動測試第一段關機前記下的狀態，第二段讀回世界後拿來比對。
 *
 * @property schema 這個格式的版本，目前為 [SCHEMA]。
 * @property runId 寫下這份紀錄的那一輪的識別碼。
 * @property target 寫下這份紀錄的模組名稱。
 * @property handoffId 這次關服重開交接的識別碼，兩段報告的執行身分都帶同一個值。
 * @property tables 各張牌桌進行中的牌局。
 * @property decision 關機時正在倒數的機器人決策時間。
 * @property spawnChunkX 主世界出生點所在區塊的 X 座標。
 * @property spawnChunkZ 主世界出生點所在區塊的 Z 座標。
 * @property waitingSeat 關機時仍在線、坐在等待室的機器人。
 * @property collisionTile 關機前記下、仍開啟碰撞的一張牌的 UUID。
 */
@Serializable
internal data class AutotestServerRestartRecord(
    val schema: Int,
    val runId: String,
    val target: String,
    val handoffId: String,
    val tables: List<AutotestServerTableRecord>,
    val decision: AutotestServerDecisionRecord,
    val spawnChunkX: Int,
    val spawnChunkZ: Int,
    val waitingSeat: AutotestServerSeatRecord,
    val collisionTile: String,
) {
    /**
     * 確認這份紀錄屬於指定的這一輪與交接。
     *
     * @param runId 這一段的 runId。
     * @param target 這一段的模組名稱。
     * @param startHandoffId 第一段報告的執行身分中的交接識別碼。
     * @throws IllegalStateException 格式版本不是 [SCHEMA]，或 runId、模組名稱、交接識別碼任何一個不同時拋出，訊息寫明哪一項不同。
     */
    fun requireHandoff(runId: String, target: String, startHandoffId: String?) {
        check(schema == SCHEMA) { "The restart record has schema $schema, not $SCHEMA" }
        check(this.runId == runId) { "The restart record belongs to run ${this.runId}, not $runId" }
        check(this.target == target) { "The restart record is for ${this.target}, not $target" }
        check(handoffId == startHandoffId) { "The restart record has handoff $handoffId, but the start phase report has $startHandoffId" }
    }

    companion object {
        /** 目前的格式版本。 */
        const val SCHEMA: Int = 1
    }
}

/**
 * 關機時仍在線、坐在等待室的機器人。離線政策是立即離開，但關服造成的離線不套用政策，重開後席位仍在。
 *
 * @property tableId 等待室所在的牌桌識別碼。
 * @property playerId 機器人玩家識別碼。
 */
@Serializable
internal data class AutotestServerSeatRecord(
    val tableId: String,
    val playerId: String,
)

/**
 * 一張牌桌關機前進行中的牌局。
 *
 * @property rule 牌桌的規則模組識別碼。
 * @property tableId 牌桌識別碼。
 * @property botName 坐在這張牌桌的機器人玩家名稱。
 * @property matchId 這一場的識別碼。
 * @property roomPlayerIds 房間成員，依房間順序。
 * @property fingerprint 牌局進度的摘要：局位、莊家、輪到誰、牌山張數、捨牌順序與各家的分數和手牌，重新讀回後應該完全相同。
 * @property dimension 牌桌控制方塊所在的維度。
 * @property x 牌桌控制方塊的 X 座標。
 * @property y 牌桌控制方塊的 Y 座標。
 * @property z 牌桌控制方塊的 Z 座標。
 */
@Serializable
internal data class AutotestServerTableRecord(
    val rule: String,
    val tableId: String,
    val botName: String,
    val matchId: String,
    val roomPlayerIds: List<String>,
    val fingerprint: String,
    val dimension: String,
    val x: Int,
    val y: Int,
    val z: Int,
) {
    /** @return 牌桌控制方塊的位置。 */
    fun location(): TableLocation = TableLocation(dimensionId = dimension, x = x, y = y, z = z)
}

/**
 * 關機時機器人正在倒數的決策時間。
 *
 * @property tableId 牌桌識別碼。
 * @property playerId 機器人玩家識別碼。
 * @property baseRemainingMillis 這次決策剩下的基本時間（毫秒）。
 * @property reserveRemainingMillis 剩下的保留思考時間（毫秒）。
 */
@Serializable
internal data class AutotestServerDecisionRecord(
    val tableId: String,
    val playerId: String,
    val baseRemainingMillis: Long,
    val reserveRemainingMillis: Long,
)
