package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import kotlin.uuid.Uuid

/**
 * 已由伺服器決定的胡牌慶祝演出呈現資料。
 *
 * - 只涵蓋贏家自己這側需要重排或倒牌的牌，包含自摸的胡牌張。
 * - 不含角落物件 entity 的生成與清除，角落物件依桌況另外擺放。
 * - 自摸的胡牌張雖然列在 [organizedStandingTileIds] 裡，呈現時仍放在手牌右邊的摸牌位，不插進整理後的立牌。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property tableLocation 麻將桌 controller 的位置。
 * @property tableFacing 麻將桌 controller 的世界水平朝向。
 * @property seatLayout 這桌玩家席位對應的固定桌面布局。
 * @property tileLayout 該規則的桌面牌位配置，決定牌的大小與位置。
 * @property seatIndex 贏家在 `TableState.players` 的固定座位 index。
 * @property organizedStandingTileIds 贏家目前立牌依規則模組牌序整理後的目標順序。
 *   - 不論玩家是否啟用自動整理手牌，胡牌慶祝演出一律整理一次。
 *   - 依加入時間軸排列，由實作端反過來對應左右座標。
 *   - 自摸時 [winningTileId] 也在這份清單裡，呈現時另外放在摸牌位。
 *   - 榮和／搶槓時 [winningTileId] 不在清單裡，那張牌仍在放銃者的牌河或副露區。
 * @property handShift 贏家立牌與摸牌位整排往玩家左手邊平移的距離（負值往右手邊），由
 * [MahjongPlayerAreaLayout.handShift] 依副露、移出的牌、桌角物件與牌牆算好。這個方法不重新呈現副露本身。
 * @property winningTileId 胡的那張牌 Uuid。
 *   - 自摸時是原本的摸牌位那張，也列在 [organizedStandingTileIds] 裡。
 *   - 榮和／搶槓時是放銃者打出的捨牌，或被搶槓的加槓／暗槓牌，仍在放銃者或宣告者的區域。
 * @property isTsumo 是否自摸。
 *   - `true`：[winningTileId] 先單獨倒下，再等其餘立牌一起倒下。
 *   - `false`（榮和／搶槓）：[winningTileId] 已經面朝上，省略單獨倒下，直接理牌、等待，再讓立牌一起倒下。
 * @property revealsHand 是否理牌並倒下贏家手牌。為 false 時手牌留在原處不動：
 *   - 自摸且胡牌張在手牌裡時，胡牌張在摸牌位原地單獨倒下（見 [laysDownWinningTileAlone]），例如胡牌後本局繼續、不攤開手牌的規則；
 *   - 其他情況胡牌張也不動，例如湊齊花牌成立、與手牌組成無關的和牌。
 * @property flippedClosedKanTileIds 在手牌倒下的同時翻成牌面朝上的暗槓牌，留在副露區原位。規則不公開暗槓且攤牌時是贏家所有暗槓的牌，
 * 否則為空。
 * @property earliestStartGameTime 整條演出最早可以開始的絕對 game time，實際起點為 `max(現在, 這個值)`。
 *   - 用於把演出接在某條呈現時間軸的結束之後，讓同一條時間軸上的連續胡牌演出依序播放而不重疊。
 *   - 預設 `0` 代表立刻開始。
 */
data class MahjongWinCelebrationPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val seatLayout: MahjongTableSeatLayout,
    val tileLayout: TableTileLayoutProfile,
    val seatIndex: Int,
    val organizedStandingTileIds: List<Uuid>,
    val handShift: Double,
    val winningTileId: Uuid,
    val isTsumo: Boolean,
    val revealsHand: Boolean,
    val flippedClosedKanTileIds: List<Uuid>,
    val earliestStartGameTime: Long = 0L,
) {
    /** 不攤開手牌時，自摸的胡牌張是否在摸牌位原地單獨倒下。胡牌張不在手牌裡時不動。 */
    val laysDownWinningTileAlone: Boolean
        get() = !revealsHand && isTsumo && winningTileId in organizedStandingTileIds
}
