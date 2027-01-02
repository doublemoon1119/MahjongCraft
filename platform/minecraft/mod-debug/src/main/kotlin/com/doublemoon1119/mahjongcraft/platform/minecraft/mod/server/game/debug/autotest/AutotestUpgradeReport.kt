package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestCheck
import kotlinx.serialization.Serializable

/**
 * 升級測試一段寫出的報告。驗收任務以相同的欄位名稱讀取 [runId]、[phase]、[passed] 與 [checks]。
 *
 * @property runId 本輪識別碼。
 * @property phase `create` 或 `check`。
 * @property target 執行這一段的模組名稱。
 * @property passed 每一項檢查都通過、而且這一段跑完時為 true。
 * @property checks 這一段的檢查，依發生順序。
 * @property world 建立地圖那一段留下的內容；檢查那一段為建立時讀到的同一份內容。沒有建好時為 null。
 */
@Serializable
internal data class AutotestUpgradeReport(
    val runId: String,
    val phase: String,
    val target: String,
    val passed: Boolean,
    val checks: List<AutotestCheck>,
    val world: AutotestUpgradeWorld?,
)

/**
 * 建立地圖時留下、開啟升級後的地圖要讀回的內容。
 *
 * @property sourceTarget 建立地圖的模組名稱。
 * @property table 進行中的那一場。
 * @property chest 箱子的位置與內容。
 * @property botName 背包放了物品的機器人名稱。
 * @property inventory 機器人背包的內容。
 * @property archive 打完的一場牌譜。
 * @property statistics 機器人的對局數據，以文字記下全部欄位。
 */
@Serializable
internal data class AutotestUpgradeWorld(
    val sourceTarget: String,
    val table: AutotestServerTableRecord,
    val chest: AutotestUpgradeChest,
    val botName: String,
    val inventory: List<AutotestUpgradeItem>,
    val archive: AutotestUpgradeArchive,
    val statistics: String,
)

/**
 * 已封存的一場牌譜。
 *
 * @property matchId 對局識別碼。
 * @property replayBytes 保存的牌譜大小。
 */
@Serializable
internal data class AutotestUpgradeArchive(val matchId: String, val replayBytes: Long)

/**
 * 放了麻將物品的箱子。
 *
 * @property x 箱子的 X 座標。
 * @property y 箱子的 Y 座標。
 * @property z 箱子的 Z 座標。
 * @property items 箱子的內容。
 */
@Serializable
internal data class AutotestUpgradeChest(val x: Int, val y: Int, val z: Int, val items: List<AutotestUpgradeItem>)

/**
 * 一格麻將物品。
 *
 * @property slot 格子編號。
 * @property kind [TILE] 或 [STICK]。
 * @property value 麻將牌的牌面名稱，或點棒的面額名稱。
 */
@Serializable
internal data class AutotestUpgradeItem(val slot: Int, val kind: String, val value: String) {
    companion object {
        /** 麻將牌。 */
        const val TILE: String = "tile"

        /** 點棒。 */
        const val STICK: String = "stick"
    }
}
