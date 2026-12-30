package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.StatisticsShareMessage
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import com.mojang.brigadier.builder.RequiredArgumentBuilder.argument
import com.mojang.brigadier.context.CommandContext
import kotlin.uuid.Uuid

/**
 * 對局數據的客戶端指令。
 *
 * - `/mahjongcraft_client statistics screen` 開啟自己的對局數據。
 * - `/mahjongcraft_client statistics view …` 由聊天室的分享點擊執行，開啟分享的玩家與條件，見 [StatisticsShareMessage]。
 *
 * @property screens 開啟畫面的入口。
 */
internal class PlayerStatisticsScreenCommand(private val screens: PlayerStatisticsScreenController) : ClientCommand {
    /**
     * 註冊這些指令。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = build(open = screens::openFromCommand, openShared = screens::openShared)

    /** 指令的建立與節點名稱。 */
    internal companion object {
        /** 玩家 UUID 參數。 */
        private const val PLAYER = "player"

        /** 對手篩選參數。 */
        private const val HUMANS = "opponents"

        /** 範圍參數。 */
        private const val PERIOD = "period"

        /** 規則模組 ID 參數，含有冒號，因此放在最後讀到指令結尾。 */
        private const val RULE = "rule"

        /**
         * 建立指令。
         *
         * @param S 指令來源。
         * @param open 開啟自己的對局數據。
         * @param openShared 開啟分享的玩家與條件。
         * @return 指令的根節點。
         */
        fun <S : Any> build(open: () -> Unit, openShared: (Uuid, PlayerStatisticsConditions) -> Unit): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
            literal<S>("statistics").then(
                literal<S>("screen").executes {
                    open()
                    1
                },
            ).then(
                literal<S>("view").then(
                    argument<S, String>(PLAYER, StringArgumentType.word()).then(
                        argument<S, String>(HUMANS, StringArgumentType.word()).then(
                            argument<S, String>(PERIOD, StringArgumentType.word()).then(
                                argument<S, String>(RULE, StringArgumentType.greedyString()).executes { context -> view(context, openShared) },
                            ),
                        ),
                    ),
                ),
            ),
        )

        /**
         * 讀取分享的玩家與條件並開啟。
         *
         * @param S 指令來源。
         * @param context 指令內容。
         * @param openShared 開啟分享的玩家與條件。
         * @return 參數無效時為 0。
         */
        private fun <S : Any> view(context: CommandContext<S>, openShared: (Uuid, PlayerStatisticsConditions) -> Unit): Int {
            val playerId = Uuid.parseOrNull(StringArgumentType.getString(context, PLAYER)) ?: return 0
            val humansName = StringArgumentType.getString(context, HUMANS)
            val humans = StatisticsHumanFilterDto.entries.firstOrNull { it.name.equals(humansName, ignoreCase = true) } ?: return 0
            openShared(
                playerId,
                PlayerStatisticsConditions(
                    ruleModuleId = StringArgumentType.getString(context, RULE),
                    humans = humans,
                    recentOnly = StringArgumentType.getString(context, PERIOD) == StatisticsShareMessage.PERIOD_RECENT,
                ),
            )
            return 1
        }
    }
}
