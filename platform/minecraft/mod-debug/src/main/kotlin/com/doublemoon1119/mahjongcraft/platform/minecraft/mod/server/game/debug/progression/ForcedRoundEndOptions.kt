package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameterValues
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.validatedParameters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionSyntax
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionValues
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.ParsedDebugOptions

/**
 * 規則為強制結束本局宣告的參數，轉成開發指令的 `[key=value,...]` 選項。
 *
 * - 每個參數是一個同名的選項，依規則列出的順序排列。
 * - 從固定名稱中選一個的參數，補全列出可選的名稱；範圍內整數的參數，補全說明範圍。
 *
 * @property syntax 選項語法。
 * @property readers 每個選項讀出寫出的值的方式，沒寫時為 null。
 */
internal class ForcedRoundEndOptions private constructor(
    val syntax: DebugOptionSyntax,
    private val readers: List<Pair<String, (ParsedDebugOptions) -> ForcedRoundEndValue?>>,
) {
    /**
     * 取出寫出的參數。
     *
     * @param parsed 以 [syntax] 解析成功的選項。
     * @return 寫出的參數，沒寫的參數不在其中。
     */
    fun values(parsed: ParsedDebugOptions): Map<String, ForcedRoundEndValue> = readers
        .mapNotNull { (key, read) -> read(parsed)?.let { key to it } }
        .toMap()

    /** 由規則宣告建立選項的入口。 */
    companion object {
        /**
         * 由規則的宣告建立選項。
         *
         * @param declaration 規則為強制結束本局宣告的參數。
         * @return 選項。
         * @throws IllegalArgumentException 參數名稱重複時。
         */
        fun of(declaration: ForcedRoundEndDeclaration): ForcedRoundEndOptions {
            val options = declaration.validatedParameters().map { parameter ->
                when (val values = parameter.values) {
                    is ForcedRoundEndParameterValues.Choices -> {
                        val option = DebugOption(parameter.key, DebugOptionValues.Choices(values.tokens.associateWith { it }))
                        option to { parsed: ParsedDebugOptions -> parsed[option]?.let(ForcedRoundEndValue::Choice) }
                    }
                    is ForcedRoundEndParameterValues.WholeNumber -> {
                        val option = DebugOption(parameter.key, DebugOptionValues.WholeNumber(values.range))
                        option to { parsed: ParsedDebugOptions -> parsed[option]?.let(ForcedRoundEndValue::WholeNumber) }
                    }
                }
            }
            return ForcedRoundEndOptions(
                syntax = DebugOptionSyntax(options.map { it.first }),
                readers = options.map { (option, read) -> option.key to read },
            )
        }
    }
}
