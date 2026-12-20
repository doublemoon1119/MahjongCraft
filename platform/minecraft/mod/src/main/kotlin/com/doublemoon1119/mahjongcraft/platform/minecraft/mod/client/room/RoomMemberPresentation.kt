package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.aiPlayerDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component
import java.util.Locale
import kotlin.uuid.Uuid

/**
 * 成員卡片內容的組成。
 *
 * 只產生每一列的內容，不接觸繪製、entity 或視窗尺寸。
 *
 * @property indicatorTextResolver 將規則公開 indicator 解析成本地化文字與顏色。
 * @property indicatorIconResolver 找出公開 indicator 文字前的圖示與文字後的牌面範圍。
 */
internal class RoomMemberPresentation(
    private val indicatorTextResolver: PublicPlayerIndicatorTextResolver,
    private val indicatorIconResolver: PublicPlayerIndicatorIconResolver,
) {
    /**
     * 卡片名稱下方的資訊列。
     *
     * 第一列是自風，莊家額外加上標記。第二列是分數。其後是規則提供的公開 indicator，與玩家資訊面板一樣帶圖示與牌面範圍。
     *
     * @param player 要呈現的玩家公開資訊。
     * @param dealerPlayerId 莊家識別碼。未知時為 null。
     * @return 依顯示順序排列的資訊列。
     */
    fun infoRows(player: MahjongPlayerInfoEntry, dealerPlayerId: Uuid?): List<RoomMemberInfoRow> = buildList {
        val wind = windText(player.seatWind)
        add(RoomMemberInfoRow(if (player.playerId == dealerPlayerId) Component.empty().append(wind).append(DEALER_MARKER) else wind, WIND_COLOR))
        add(RoomMemberInfoRow(Component.literal(formatRoomInteger(player.score)), SCORE_COLOR))
        player.indicators.forEach { indicator ->
            val (text, color) = indicatorTextResolver.resolve(indicator)
            add(RoomMemberInfoRow(text, color, indicatorIconResolver.resolve(indicator), indicatorIconResolver.resolveTileRange(indicator)))
        }
    }

    internal companion object {
        /**
         * 取得自風的本地化文字。
         *
         * @param wind 玩家的自風。
         * @return 對應風牌名稱的可翻譯文字。
         */
        fun windText(wind: Wind): Component = Component.translatable(
            when (wind) {
                Wind.EAST -> MinecraftMessageKeys.TILE_HONOR_EAST
                Wind.SOUTH -> MinecraftMessageKeys.TILE_HONOR_SOUTH
                Wind.WEST -> MinecraftMessageKeys.TILE_HONOR_WEST
                Wind.NORTH -> MinecraftMessageKeys.TILE_HONOR_NORTH
            },
        )

        /** 莊家自風後方的標記。 */
        const val DEALER_MARKER: String = "  ●"

        /** 自風列的顏色。 */
        const val WIND_COLOR: Int = 0xFFFFD45A.toInt()

        /** 分數列的顏色。 */
        const val SCORE_COLOR: Int = 0xFFF3F3F3.toInt()
    }
}

/**
 * Player Info entity 尚未同步時，由遊戲快照組出可顯示的玩家清單。
 *
 * 成員名稱交由 [resolvePlayerName] 共用名稱解析器取得。缺少名稱時 AI 依快照順序備援編號，真人保留 `null`。
 * 這份降級資料不含規則公開 indicator。
 *
 * @param players 依座位順序排列的玩家快照。
 * @param aiPlayerIds 由 AI 操控的玩家識別碼。
 * @param resolvePlayerName 依成員識別碼與 AI 身分取得名稱。未知時回傳 null。
 * @return 保留輸入座位順序的玩家公開資訊。
 */
internal fun roomMemberEntriesFrom(
    players: List<MahjongPlayerSnapshot>,
    aiPlayerIds: Set<Uuid>,
    resolvePlayerName: (Uuid, Boolean) -> String?,
): List<MahjongPlayerInfoEntry> {
    val orderedAiPlayerIds = players.filter { it.id in aiPlayerIds }.map { it.id }
    return players.mapIndexed { index, player ->
        MahjongPlayerInfoEntry(
            playerId = player.id,
            playerName = resolvePlayerName(player.id, player.id in aiPlayerIds)
                ?: if (player.id in aiPlayerIds) aiPlayerDisplayName(player.id, orderedAiPlayerIds) else null,
            isAi = player.id in aiPlayerIds,
            seatIndex = index,
            seatWind = player.seatWind,
            score = player.score,
            indicators = emptyList(),
        )
    }
}

/**
 * 房間畫面共用的千分位整數格式。
 *
 * 固定使用 [Locale.ROOT]，不隨系統語系改變分隔符號。成員分數與設定 tooltip 的數值範圍都用這一份。
 *
 * @param number 要格式化的整數。
 * @return 以逗號分隔千分位的整數文字。
 */
internal fun formatRoomInteger(number: Int): String = String.format(Locale.ROOT, "%,d", number)
