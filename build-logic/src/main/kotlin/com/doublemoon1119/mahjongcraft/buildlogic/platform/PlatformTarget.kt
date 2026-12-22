package com.doublemoon1119.mahjongcraft.buildlogic.platform

/**
 * 單一正式平台建置目標的通用設定。
 *
 * @property id 供 CLI、環境變數與 CI 使用的穩定完整 ID。
 * @property platform 平台種類。核心載入器不假設任何特定平台。
 * @property releaseTrain 這個 target 的產物所屬的發布線，例如 `minecraft-mod`。版本取自 `libs` version catalog 的
 *   `<發布線>-version`，同一條發布線的 target 一起發布。
 * @property javaToolchain 編譯此 target 使用的 JDK toolchain。
 * @property javaRelease 此 target 產出的最低 JVM bytecode 版本。
 * @property runtimeEnvironments 這個 target 的產物在哪些執行環境中執行，以 Kotlin Multiplatform 的目標名稱表示，例如 `jvm`。核心
 *   模組在這個 target 的建置中只執行這些環境的測試。
 * @property additionalJavaToolchains 建置此 target 的工具另外需要的 JDK 版本，不用來編譯 target 本身。
 * @property modules Settings 階段必須載入的模組目錄。
 * @property exampleModules 啟用範例建置時額外載入的模組目錄。
 * @property attributes 由各平台自行定義並解讀的額外屬性。
 * @property providedVersions 執行環境提供、建置產物不附帶的函式庫版本，key 為 `libs` version catalog 的版本名稱。
 * `kotlin` 指 Kotlin 標準函式庫。
 * @property upgradeSources 存檔要能由這個 target 開啟的較舊 target ID，各自有一組升級測試；沒有時為空。
 */
data class PlatformTarget(
    val id: String,
    val platform: String,
    val releaseTrain: String,
    val javaToolchain: Int,
    val javaRelease: Int,
    val runtimeEnvironments: Set<String>,
    val additionalJavaToolchains: List<Int> = emptyList(),
    val modules: List<String>,
    val exampleModules: List<String> = emptyList(),
    val attributes: Map<String, String>,
    val providedVersions: Map<String, String> = emptyMap(),
    val upgradeSources: List<String> = emptyList(),
)
