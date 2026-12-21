package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonConfiguration

/**
 * 把 JSON 設定中會改變寫出或讀入資料的選項寫成文字。
 *
 * 只除錯用、不影響資料的選項（例外訊息是否附帶除錯資訊）不列入。
 */
internal object JsonConfigurationRenderer {
    /**
     * 列出設定。
     *
     * @param configuration 要列出的 JSON 設定。
     * @return 每個選項一行，順序固定。
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun lines(configuration: JsonConfiguration): List<String> = with(configuration) {
        listOf(
            "encodeDefaults" to encodeDefaults,
            "ignoreUnknownKeys" to ignoreUnknownKeys,
            "isLenient" to isLenient,
            "allowStructuredMapKeys" to allowStructuredMapKeys,
            "prettyPrint" to prettyPrint,
            "prettyPrintIndent" to "\"$prettyPrintIndent\"",
            "explicitNulls" to explicitNulls,
            "coerceInputValues" to coerceInputValues,
            "useArrayPolymorphism" to useArrayPolymorphism,
            "classDiscriminator" to "\"$classDiscriminator\"",
            "classDiscriminatorMode" to classDiscriminatorMode,
            "allowSpecialFloatingPointValues" to allowSpecialFloatingPointValues,
            "useAlternativeNames" to useAlternativeNames,
            "namingStrategy" to namingStrategy,
            "decodeEnumsCaseInsensitive" to decodeEnumsCaseInsensitive,
            "allowTrailingComma" to allowTrailingComma,
            "allowComments" to allowComments,
        ).map { (name, value) -> "$name = $value" }
    }
}
