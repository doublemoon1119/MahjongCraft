package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import javax.inject.Inject

/**
 * 指定此模組要承諾二進位相容的公開型別名稱。
 *
 * - 名稱使用 Kotlin ABI filter 的完整名稱或 glob pattern：`*` 不跨越 `.`，所以 `套件.*` 不含巢狀類別；
 *   納入整個套件用 `套件.**`，再以 [excludedNames] 排除不承諾的子套件。
 * - 型別的完整名稱涵蓋它的成員與巢狀類別，不必另外列出。
 * - [includedNames] 為空清單時 ABI 任務執行時報錯，避免模組套用了外掛卻沒有實際檢查任何公開介面。
 *
 * @param objects Gradle 建立清單屬性的工廠。
 */
abstract class PublicApiAbiExtension @Inject constructor(
    objects: ObjectFactory,
) {
    /** ABI filter 要納入的完整名稱或 glob pattern。 */
    val includedNames: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

    /** 從 [includedNames] 中排除的完整名稱或 glob pattern，例如納入整個套件時不承諾的子套件。 */
    val excludedNames: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())
}
