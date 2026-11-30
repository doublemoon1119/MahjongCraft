package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import com.doublemoon1119.mahjongcraft.flow.network.dto.command.GameActionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.TableStateSnapshotDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.serialization.Serializable

/**
 * 對局更新的 S2C 網路信封——把 [GameAction] 事件本身跟該次事件觸發後的最新快照包在同一個封包裡送出。
 * 之所以合併成一個封包而不是各自獨立，是因為由呼叫端組出這個 DTO 時，快照本來就已經是這次事件觸發後的最新結果，
 * 合併送出讓客戶端收到的 `(action, snapshot)` 永遠是自洽的一對，不需要處理兩個獨立封包分別到達的順序/遺漏問題。
 *
 * @property gameId 對局所在場地的 UUID 字串。
 * @property actorId 本次動作執行者的 UUID 字串。
 * @property action 已完成的權威動作。
 * @property snapshot 動作完成後對收件玩家可見的桌況快照。
 * @property revision 產生 [snapshot] 的權威對局版本。客戶端依版本判斷桌況的新舊，與 [GameSnapshotSyncPayloadDto.revision]
 *   使用同一組版本：版本相同代表共同內容的來源相同，例如尚未收齊的規則選擇這類資料仍可能不同。
 * @property aiPlayerIds 由 AI 操控的玩家 UUID 字串。對所有觀察者相同。
 * @property historyMatchId 終局事件對應的歷史場次 UUID 字串。非終局更新為 null。
 */
@Serializable
data class GameUpdatePayloadDto(
    val gameId: String,
    val actorId: String,
    val action: GameActionDto,
    val snapshot: TableStateSnapshotDto,
    val revision: Long,
    val aiPlayerIds: List<String>,
    val historyMatchId: String?,
)
