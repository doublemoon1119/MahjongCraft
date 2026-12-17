package com.doublemoon1119.mahjongcraft.flow.common.game.event.platform

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 同一次事件投影的批次與規則附加資料的狀態，不保存原始事實或失敗物件。
 *
 * @property batch 公開活動批次。沒有公開活動時為 null。
 * @property extensionDataFailed 這筆交易的規則附加資料是否不完整：投影時標記或局況解析發生可隔離的失敗，
 * 或交易內的和牌詳情解析失敗而以空詳情代替。
 */
@MahjongCraftPlatformApi
class GameEventProjectionResult(
    val batch: CommittedMatchEventBatch?,
    val extensionDataFailed: Boolean,
)
