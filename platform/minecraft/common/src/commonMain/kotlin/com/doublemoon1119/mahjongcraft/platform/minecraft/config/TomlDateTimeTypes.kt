package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementDescriptors

/**
 * 列出這個結構與其所有欄位中，ktoml 當成 TOML 日期時間處理的型別名稱。
 *
 * 以 ktoml 編解碼的設定檔不能使用日期時間型別：ktoml 0.7.1 引用 kotlinx-datetime 0.7.0 起移除的舊
 * `kotlinx.datetime.Instant`，而執行環境的 kotlinx-datetime 版本由載入器決定：
 * - Fabric Language Kotlin 附帶 0.8.0，Fabric 只載入較高的版本，我們附帶的相容版不會被使用，舊型別不存在。
 * - Kotlin for Forge 不附帶 kotlinx-datetime，Forge 與 NeoForge 使用我們附帶的相容版。
 *
 * 設定檔的測試以這個函式確認沒有用到日期時間型別，其他欄位的編解碼不受上述版本差異影響。
 *
 * 移除條件：ktoml 發布包含 https://github.com/orchestr7/ktoml/pull/404 的版本後（改用 `kotlin.time.Instant` 並把 kotlinx-datetime
 * 改為選用），升級 ktoml 並移除這個函式、使用它的測試，以及 `gradle/libs.versions.toml` 的 kotlinx-datetime 項目。
 *
 * @receiver 設定檔根節點的結構。
 * @return 用到的日期時間型別名稱，例如 `kotlinx.datetime.LocalDate`。沒有用到時為空。
 */
fun SerialDescriptor.tomlDateTimeTypes(): Set<String> {
    val found = sortedSetOf<String>()
    val visited = mutableSetOf<String>()
    val pending = ArrayDeque(listOf(this))
    while (pending.isNotEmpty()) {
        val descriptor = pending.removeFirst()
        val name = descriptor.serialName.removeSuffix("?")
        if (!visited.add(name)) continue
        if (name.startsWith(KOTLINX_DATETIME_PREFIX) || name == KOTLIN_TIME_INSTANT) found += name
        pending.addAll(descriptor.elementDescriptors)
    }
    return found
}

/** kotlinx-datetime 型別的序列化名稱前綴。 */
private const val KOTLINX_DATETIME_PREFIX = "kotlinx.datetime."

/** Kotlin 標準函式庫 `Instant` 的序列化名稱。 */
private const val KOTLIN_TIME_INSTANT = "kotlin.time.Instant"
