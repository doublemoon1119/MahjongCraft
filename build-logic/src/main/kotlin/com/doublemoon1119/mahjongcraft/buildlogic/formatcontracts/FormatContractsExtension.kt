package com.doublemoon1119.mahjongcraft.buildlogic.formatcontracts

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property

/**
 * 格式檔的設定。
 *
 * @property directory 結構檔與標準範例所在的資料夾，預設為模組的 `format` 資料夾。
 * @property updatable 這個模組的 `updateFormatContracts` 是否寫入。多個 Minecraft 版本共用同一份格式檔時，只有一個版本負責寫入，
 *   其他版本只比對。
 */
abstract class FormatContractsExtension {
    abstract val directory: DirectoryProperty

    abstract val updatable: Property<Boolean>
}
