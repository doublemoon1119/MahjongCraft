package com.doublemoon1119.mahjongcraft.platform.minecraft.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid
/**
 * 已由伺服器決定要生成的多選選牌（`maxCount > 1`）確認面板。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property tableLocation 麻將桌 controller 的位置。
 * @property tableFacing 麻將桌 controller 的世界水平朝向。
 * @property seatLayout 這桌玩家席位對應的固定桌面布局。
 * @property tileLayout 該規則的桌面牌位配置，決定牌的大小與位置。
 * @property seatIndex 決策玩家在 `TableState.players` 的固定座位 index，決定面板要擺在哪個座位的手牌
 * 上方。
 * @property holderId 這個面板屬於哪位玩家。只有這位玩家的 client 會實際畫出來，見
 * `MahjongTileSelectionConfirmEntity` KDoc 的取捨說明。
 * @property decisionKey 面板所屬決策的提示決策鍵。面板記下它：同一決策重複的開始不重裝，結束只清這個決策的面板，客戶端也只讓
 * 它確認同一個決策的選擇。
 * @property decision 面板所屬的決策。這位玩家目前的決策不再是它時（例如逾時代為選擇、強制自動操作或這局結束），面板自行移除。
 */
data class MahjongTileSelectionConfirmPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val seatLayout: MahjongTableSeatLayout,
    val tileLayout: TableTileLayoutProfile,
    val seatIndex: Int,
    val holderId: Uuid,
    val decisionKey: String,
    val decision: PlayerDecisionIdentity,
)
