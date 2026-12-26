package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.rule.resolveDisplayText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.RoundInfoLineTextBuilder
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import kotlin.uuid.Uuid

/**
 * 組成管理指令用來說明一張牌桌的文字。
 *
 * @property moduleRegistry 判斷對局使用的規則。
 * @property ruleNames 規則的顯示名稱。
 * @property roundInfo 規則提供的局況。
 * @property aiDisplayNames AI 玩家的名稱。
 * @property playerIdentities 真人最後已知的使用者名稱。
 * @property persistence 使用翻譯名稱的 AI 角色描述來源。
 * @param tileDisplayNames 局況中牌種的顯示名稱。
 * @param tileAssetRegistry 局況中牌面的素材 key。
 * @param tileEmojiRegistry 局況中的牌面圖示。
 */
class TableDescriptions(
    private val moduleRegistry: MahjongModuleRegistry,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val roundInfo: RoundInfoLineDisplayRegistry,
    private val aiDisplayNames: ServerAiPlayerDisplayNameResolver,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val persistence: AuthoritativeStatePersistence,
    tileDisplayNames: TileDisplayNameRegistry,
    tileAssetRegistry: MinecraftTileAssetRegistry,
    tileEmojiRegistry: TileEmojiRegistry,
) {
    /** 記錄規則沒有登記翻譯的局況。 */
    private val logger = mahjongCraftLogger(TableDescriptions::class)

    /** 將規則提供的局況轉成文字。 */
    private val roundText = RoundInfoLineTextBuilder(
        roundInfoLineDisplayRegistry = roundInfo,
        tileDisplayNameRegistry = tileDisplayNames,
        tileAssetRegistry = tileAssetRegistry,
        tileEmojiRegistry = tileEmojiRegistry,
        warn = logger::warn,
    )

    /**
     * 牌桌的座標與維度。
     *
     * @param table 牌桌。
     * @return 位置文字。查不到位置時註明牌桌識別碼。
     */
    fun location(table: RunningTable): Component {
        val location = table.location ?: return Component.translatable(MinecraftMessageKeys.TABLE_LIST_LOCATION_UNKNOWN, table.token)
        return Component.translatable(MinecraftMessageKeys.TABLE_LIST_LOCATION, "${location.x}, ${location.y}, ${location.z}", location.dimensionId)
    }

    /**
     * 規則名稱與目前局數。規則沒有提供局況時只有規則名稱。
     *
     * @param game 對局。
     * @return 規則與局數文字。
     */
    fun ruleAndRound(game: Game): Component {
        val ruleModuleId = moduleRegistry.getModule(game.tableState.config).id
        val text = Component.empty().append(ruleNames.resolveDisplayText(ruleModuleId))
        // 局況的第一行是目前局數，後面是供託與剩餘牌數等細節。
        val round = roundInfo.buildLines(ruleModuleId, game.tableState).firstOrNull() ?: return text
        return text.append(SEPARATOR).append(roundText.buildLineText(round))
    }

    /**
     * 依座位順序列出玩家名稱。必須在伺服器主執行緒呼叫。
     *
     * @param game 對局。
     * @return 玩家清單文字。
     */
    fun players(game: Game): Component = Component.translatable(
        MinecraftMessageKeys.TABLE_LIST_PLAYERS,
        ComponentUtils.formatList(game.tableState.players.map { playerName(game, it.id) }, Component.literal(", ")),
    )

    /**
     * 取得一位玩家的名稱。
     *
     * @param game 對局。
     * @param playerId 玩家。
     * @return 名稱。查不到時為識別碼。
     */
    private fun playerName(game: Game, playerId: Uuid): Component {
        if (!game.isAi(playerId)) return Component.literal(playerIdentities.resolveKnownName(playerId) ?: playerId.toString())
        aiDisplayNames.resolve(game, playerId)?.let { return Component.literal(it) }
        val nameKey = persistence.characterSnapshot()?.characters?.matchPlayers(game.matchId)?.get(playerId)?.definition?.nameKey
        return nameKey?.let { Component.translatable(it) } ?: Component.literal(playerId.toString())
    }

    /** 固定的顯示文字。 */
    private companion object {
        /** 規則名稱與局數之間的分隔。 */
        const val SEPARATOR: String = " · "
    }
}
