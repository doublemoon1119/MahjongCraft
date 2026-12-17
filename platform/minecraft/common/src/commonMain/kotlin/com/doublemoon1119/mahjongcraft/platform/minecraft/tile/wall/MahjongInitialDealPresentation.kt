package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall

import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import kotlin.uuid.Uuid

/**
 * 已由伺服器決定的開局發牌動畫呈現資料。只涵蓋立牌本身，不含摸牌位、副露與角落物件，因為開局當下沒有人摸牌、也沒有副露。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property tableLocation 麻將桌 controller 的位置。
 * @property tableFacing 麻將桌 controller 的世界水平朝向。
 * @property seatLayout 這桌玩家席位對應的固定桌面布局。
 * @property tileLayout 該規則的桌面牌位配置，決定牌的大小與位置。
 * @property handTileIdsBySeatIndex 每個座位最終手牌的完整牌 Uuid 列表，鍵為座位 index。
 *   - 依牌加入手牌的時間順序排列，不是畫面左右順序，實作端反過來對應左右格位。
 *   - 這份順序只決定發牌動畫本身：哪張牌在哪一批抵達、抵達當下落在哪一格。
 *   - 翻牌時與之後停在哪一格改看 [postFlipHandTileIdsBySeatIndex]。
 * @property postFlipHandTileIdsBySeatIndex 每個座位翻牌時與之後牌實際停留的最終牌 Uuid 順序，鍵為座位 index。
 *   - 翻牌前牌背仍朝上時先瞬間換到這份順序對應的格位，再原地翻起。背面朝上的牌外觀相同，換位看不出來。
 *   - 發牌動畫本身（起飛／落下／翻牌的節奏與順序）不受影響。
 * @property dealerSeatIndex 本局莊家座位 index，決定發牌從哪個座位開始輪。
 * @property handShiftBySeatIndex 每個座位立牌整排往玩家左手邊平移的距離（負值往右手邊），由
 * [MahjongPlayerAreaLayout.handShift] 算好。沒有列出的座位不平移。
 * @property dealBatchSizes 依序播放的批次大小列表，見 `MahjongRuleConfig.dealBatchSizes()`。呼叫端
 * 不驗證總和是否等於各座位手牌張數，由該函式自己保證。
 * @property extraLeadDelayTicks 每張牌的動畫佇列最前面多等待的 tick 數，等牌牆掉落與擲骰動畫播完才發牌。
 *   - 折算進每一張牌自己的佇列（一個 `AnimationStep.WaitUntil` step），不在外層延遲呼叫。
 *   - 外層延遲撐不過伺服器重啟，掛在 entity 自己身上的佇列才可以，見 `AnimatedMahjongEntity` KDoc。
 * @property tilePoseStates 規則要求的逐張手牌姿態，發牌落位時套用。
 * @property hasPhysicalWall 本局是否先建立實體牌牆。
 */
data class MahjongInitialDealPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val seatLayout: MahjongTableSeatLayout,
    val tileLayout: TableTileLayoutProfile,
    val handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
    val postFlipHandTileIdsBySeatIndex: Map<Int, List<Uuid>>,
    val dealerSeatIndex: Int,
    val handShiftBySeatIndex: Map<Int, Double>,
    val dealBatchSizes: List<Int>,
    val extraLeadDelayTicks: Int = 0,
    val tilePoseStates: List<TilePoseState> = emptyList(),
    val hasPhysicalWall: Boolean = true,
)
