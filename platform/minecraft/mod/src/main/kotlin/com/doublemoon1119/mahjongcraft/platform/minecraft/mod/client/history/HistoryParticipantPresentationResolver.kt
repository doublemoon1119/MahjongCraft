package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryParticipantSummaryDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerKeys
import net.minecraft.network.chat.Component
import kotlin.uuid.Uuid

/**
 * 歷史對局參與者的名稱與頭像呈現。
 *
 * @property names 目前與歷史共用的名稱解析器。
 * @property portraits 既有 portrait source 的 GUI 繪製器。
 * @property characters 各場保存的 AI 角色外觀。
 */
class HistoryParticipantPresentationResolver(
    private val names: ClientPlayerDisplayNameResolver,
    private val portraits: PlayerPortraitRenderer,
    private val characters: AiCharacterClientStateStore,
) {
    /**
     * 取得 AI 參與者在該場保存的角色外觀，不以目前世界中的角色代替。
     *
     * @param playerId AI 識別碼。
     * @param matchId 歷史場次。
     * @return 保存的外觀。沒有時為 null。
     */
    fun character(playerId: Uuid, matchId: String?): AiCharacterSnapshot? = matchId?.let(::parseUuid)?.let { characters.history(it, playerId) }

    /**
     * 取得參與者顯示名稱。profile 不在快取時使用穩定的未知玩家翻譯文字。
     *
     * @param participant 欲顯示的參與者。
     * @param participants 該場參與者，用於依座位計算 AI 名稱。
     * @param matchId 歷史場次，沒有時不查目前角色。
     * @return 原生玩家名稱、AI 名稱或未知玩家文字。
     */
    fun name(participant: HistoryParticipantSummaryDto, participants: List<HistoryParticipantSummaryDto>, matchId: String? = null): Component {
        val id = parseUuid(participant.playerId) ?: return Component.translatable(MinecraftPlayerKeys.UNKNOWN)
        val aiIds = participants.filter { it.aiStrategyId != null }.sortedBy { it.seatIndex }.mapNotNull { parseUuid(it.playerId) }
        return Component.literal(names.historical(id, matchId?.let(::parseUuid), participant.aiStrategyId != null, aiIds))
    }

    /**
     * 將參與者頭像繪製於 GUI。未知真人使用 Minecraft 原生 default skin，AI 維持既有牌面 fallback。
     *
     * @param participant 欲顯示的參與者。
     * @param context 畫面繪製上下文。
     * @param x 左上角水平座標。
     * @param y 左上角垂直座標。
     * @param size 頭像邊長。
     * @param matchId 歷史場次。
     */
    fun render(participant: HistoryParticipantSummaryDto, context: GuiCanvas, x: Int, y: Int, size: Int, matchId: String? = null) {
        val parsedId = parseUuid(participant.playerId)
        val id = parsedId ?: FALLBACK_UUID
        val isAi = participant.aiStrategyId != null
        portraits.renderGui(
            playerId = id,
            isAi = parsedId != null && isAi,
            context = context,
            x = x,
            y = y,
            size = size,
            historyMatchId = matchId?.let(::parseUuid) ?: FALLBACK_UUID,
        )
    }

    /**
     * 安全解析伺服器回傳的參與者識別碼。
     *
     * @param value UUID 字串。
     * @return 有效 UUID。格式錯誤時為 null。
     */
    private fun parseUuid(value: String): Uuid? = parseCanonicalUuidOrNull(value)

    /** 共用的未知參與者呈現值。 */
    private companion object {
        /** 避免無效 UUID 使 GUI portrait 缺席。 */
        val FALLBACK_UUID: Uuid = parseCanonicalUuid("00000000-0000-0000-0000-000000000000")
    }
}
