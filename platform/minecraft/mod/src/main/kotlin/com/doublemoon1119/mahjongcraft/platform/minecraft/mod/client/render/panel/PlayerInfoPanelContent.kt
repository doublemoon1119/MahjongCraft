package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerScoreChange
import kotlin.uuid.Uuid

/**
 * 一張桌子上的公開玩家資訊。
 *
 * @property players 各座位的玩家。
 * @property dealerPlayerId 莊家。未知時為 null。
 * @property tableFacing 桌子的方向，決定各座位在哪一側。
 * @property tableId 所屬的桌子，用來查詢玩家名稱。不屬於任何桌子時為 null。
 * @property scoreChanges 短暫顯示的分數增減。
 * @property gameTime 目前的遊戲時間，決定哪些分數增減還在顯示。
 * @property historyMatchId 牌譜的場次，頭像使用該場保存的 AI 外觀。不是牌譜時為 null。
 * @property readiness 各座位關於聽的牌的各列，排在公開指示器後面。不顯示時為空。
 */
class PlayerInfoPanelContent(
    val players: List<MahjongPlayerInfoEntry>,
    val dealerPlayerId: Uuid?,
    val tableFacing: MahjongTableFacing,
    val tableId: Uuid? = null,
    val scoreChanges: List<MahjongPlayerScoreChange> = emptyList(),
    val gameTime: Long = 0L,
    val historyMatchId: Uuid? = null,
    val readiness: Map<Int, List<HandReadinessRow>> = emptyMap(),
)
