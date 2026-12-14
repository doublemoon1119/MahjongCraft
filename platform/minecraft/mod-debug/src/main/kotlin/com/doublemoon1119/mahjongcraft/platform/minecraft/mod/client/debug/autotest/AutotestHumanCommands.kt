package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AdoptedHumanCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.HumanCommandSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayDiscards

/** 檢查一位玩家在一場對局中被採用的命令是否都來自他啟用的自動操作，見 `play` 步驟。 */
internal object AutotestHumanCommands {
    /**
     * 找出不符合「本機的每一張打牌都來自自動操作」的地方。
     *
     * - 玩家自己的操作與逾時或離線代打都必須是零次；伺服器代為摸牌等機械動作不限制。
     * - 自動操作打出的牌數必須等於牌譜中這位玩家的打牌數，而且至少一張。
     *
     * @param commands 這位玩家在這一場被採用的命令。
     * @param localDiscards 牌譜中這位玩家的打牌數。
     * @return 不符合的說明；都符合時為 null。
     */
    fun failure(commands: List<AdoptedHumanCommand>, localDiscards: Int): String? {
        val bySource = commands.groupingBy { it.source }.eachCount()
        val automaticDiscards = commands.count { it.source == HumanCommandSource.AUTOMATIC_CONTROL && it.command is GameCommand.Discard }
        return when {
            (bySource[HumanCommandSource.PLAYER] ?: 0) > 0 -> "The player's own commands were adopted: ${summary(commands)}"
            (bySource[HumanCommandSource.FORCED] ?: 0) > 0 -> "The server played forced commands: ${summary(commands)}"
            localDiscards == 0 -> "The replay has no local discard"
            automaticDiscards != localDiscards -> "Automatic discards $automaticDiscards differ from replay discards $localDiscards: ${summary(commands)}"
            else -> null
        }
    }

    /**
     * 打牌依來源的次數。
     *
     * @param commands 這位玩家在這一場被採用的命令。
     * @return 各來源的打牌數。
     */
    fun discards(commands: List<AdoptedHumanCommand>): AutotestPlayDiscards {
        val bySource = commands.filter { it.command is GameCommand.Discard }.groupingBy { it.source }.eachCount()
        fun count(source: HumanCommandSource) = (bySource[source] ?: 0).toLong()
        return AutotestPlayDiscards(
            automatic = count(HumanCommandSource.AUTOMATIC_CONTROL),
            player = count(HumanCommandSource.PLAYER),
            serverAction = count(HumanCommandSource.SERVER_ACTION),
            forced = count(HumanCommandSource.FORCED),
        )
    }

    /**
     * 各來源與命令種類的次數，供報告寫出。
     *
     * @param commands 被採用的命令。
     * @return 說明文字。
     */
    fun summary(commands: List<AdoptedHumanCommand>): String = commands
        .groupingBy { "${it.source}:${it.command::class.simpleName}" }
        .eachCount()
        .toSortedMap()
        .toString()
}
