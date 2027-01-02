package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.bracketedInteractiveLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.runCommandOnClick
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import kotlin.uuid.Uuid

/** 玩家分享對局數據時送給所有玩家的聊天訊息。點擊後以客戶端指令開啟分享當時的條件。 */
internal object StatisticsShareMessage {
    /** 開啟一位玩家的對局數據的客戶端指令，後面接玩家 UUID、對手篩選、範圍與規則模組 ID。 */
    const val VIEW_COMMAND: String = "/mahjongcraft_client statistics view"

    /** 指令中代表全部對局的範圍。 */
    const val PERIOD_ALL: String = "all"

    /** 指令中代表最近對局的範圍。 */
    const val PERIOD_RECENT: String = "recent"

    /**
     * 組成聊天訊息。
     *
     * @param playerName 分享的玩家名稱。
     * @param ruleName 規則名稱。
     * @param command 開啟對局數據的指令，見 [command]。
     * @return 訊息，句尾是可以點擊的「查看」。
     */
    fun text(playerName: Component, ruleName: Component, command: String): Component = Component.translatable(MinecraftMessageKeys.STATISTICS_SHARED, playerName, ruleName).append(" ").append(
        bracketedInteractiveLabel(
            label = Component.translatable(MinecraftMessageKeys.STATISTICS_SHARED_VIEW),
            hoverText = Component.translatable(MinecraftMessageKeys.STATISTICS_SHARED_HINT),
            clickEvent = runCommandOnClick(command),
            color = ChatFormatting.GREEN,
        ),
    )

    /**
     * 以分享的條件開啟對局數據的指令。
     *
     * @param playerId 分享的玩家。
     * @param ruleModuleId 規則模組 ID。
     * @param conditions 分享的條件。
     * @return 指令。
     */
    fun command(playerId: Uuid, ruleModuleId: String, conditions: StatisticsConditionsDto): String {
        val period = if (conditions.recentMatchLimit == null) PERIOD_ALL else PERIOD_RECENT
        return "$VIEW_COMMAND $playerId ${conditions.humans.name.lowercase()} $period $ruleModuleId"
    }
}
