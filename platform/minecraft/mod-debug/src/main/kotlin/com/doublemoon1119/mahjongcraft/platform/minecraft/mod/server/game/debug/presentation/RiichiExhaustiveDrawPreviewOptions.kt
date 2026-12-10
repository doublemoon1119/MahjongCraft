package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionSyntax
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionValues
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.ParsedDebugOptions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.debugOptionException
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.debugOptionNotMoreThan
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.parseDebugOptions
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.minecraft.commands.CommandSourceStack

/**
 * 日麻一般流局結算預覽的選項，寫成 `[tenpai=…,players=…,melds=…,score=…]`，可以任意組合，沒寫的用 [DEFAULT] 的值。
 *
 * @property tenpai 聽牌人數，從測試者的座位起算；不能大於 [players]。
 * @property players 玩家人數。
 * @property melds 測試者的副露組數。
 * @property score 最後一名這一局加的點數；0 表示所有人點數相同、沒有變動。
 */
internal data class RiichiExhaustiveDrawPreviewOptions(val tenpai: Int, val players: Int, val melds: Int, val score: Int) {
    internal companion object {
        /** 沒有寫任何選項時：四人、全員不聽、沒有副露、沒有點數變動。 */
        val DEFAULT: RiichiExhaustiveDrawPreviewOptions = RiichiExhaustiveDrawPreviewOptions(tenpai = 0, players = 4, melds = 0, score = 0)

        /** 聽牌人數。 */
        val TENPAI: DebugOption<Int> = DebugOption(key = "tenpai", values = DebugOptionValues.WholeNumber(range = 0..4, suggestions = (0..4).map(Int::toString)))

        /** 玩家人數。 */
        val PLAYERS: DebugOption<Int> = DebugOption(key = "players", values = DebugOptionValues.WholeNumber(range = 2..4, suggestions = (2..4).map(Int::toString)))

        /** 副露組數。 */
        val MELDS: DebugOption<Int> = DebugOption(
            key = "melds",
            values = DebugOptionValues.WholeNumber(
                range = 0..MAX_MELDS,
                suggestions = (0..MAX_MELDS).map(Int::toString),
            ),
        )

        /** 點數變動。 */
        val SCORE: DebugOption<Int> = DebugOption(key = "score", values = DebugOptionValues.WholeNumber(range = 0..MAX_SCORE, suggestions = listOf("9000")))

        /** 選項語法。 */
        val SYNTAX: DebugOptionSyntax = DebugOptionSyntax(listOf(TENPAI, PLAYERS, MELDS, SCORE))

        /**
         * 解析指令中的選項。
         *
         * @param context 指令情境。
         * @param name 選項引數名稱。
         * @return 預覽選項。
         * @throws CommandSyntaxException 選項有誤，或聽牌人數大於玩家人數。
         */
        fun from(context: CommandContext<CommandSourceStack>, name: String): RiichiExhaustiveDrawPreviewOptions {
            val parsed = context.parseDebugOptions(name, SYNTAX)
            val options = of(parsed)
            if (options.tenpai > options.players) {
                // 沒寫聽牌人數時用預設 0，不會超過，所以這裡一定寫了。
                throw context.debugOptionException(
                    name = name,
                    cursor = checkNotNull(parsed.valueStarts[TENPAI.key]),
                    message = debugOptionNotMoreThan(TENPAI.key, PLAYERS.key, options.players),
                )
            }
            return options
        }

        /** 內建規則目前需要驗證的最大副露組數。 */
        const val MAX_MELDS: Int = 5

        /** 有點數變動時，預覽的第一名在這一局之前的點數；其餘名次依序遞減。 */
        const val HIGHEST_PREVIOUS_SCORE: Int = 28_000

        /**
         * 把寫出的選項套到 [DEFAULT] 上，不檢查選項之間的組合。
         *
         * @param parsed 寫出的選項。
         * @return 預覽選項。
         */
        fun of(parsed: ParsedDebugOptions): RiichiExhaustiveDrawPreviewOptions = RiichiExhaustiveDrawPreviewOptions(
            tenpai = parsed[TENPAI] ?: DEFAULT.tenpai,
            players = parsed[PLAYERS] ?: DEFAULT.players,
            melds = parsed[MELDS] ?: DEFAULT.melds,
            score = parsed[SCORE] ?: DEFAULT.score,
        )

        /** 點數變動的上限：最後一名加上變動後仍在 [Int] 範圍內。 */
        private const val MAX_SCORE = Int.MAX_VALUE - HIGHEST_PREVIOUS_SCORE
    }
}
