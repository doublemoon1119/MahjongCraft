import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSharedVersionSources

// 範例擴充中呼叫 Minecraft 1.20.1、但不使用任何載入器的部分：家具的座位、方塊與實體邏輯、角色的座位規則等。
// 由各載入器的範例模組一起編譯與打包；這個模組自己只對原版 Minecraft 編譯與測試，確認其中的程式不依賴載入器，
// 產出的 JAR 不發布。

plugins {
    alias(libs.plugins.mahjongcraft.minecraft.mod)
    alias(libs.plugins.moddev.legacyforge)
}

// 一起編譯跨版本共用的 example/platform/minecraft/mod；這裡只放 1.20.1 的轉接與各版本一份的檔案。
includeSharedVersionSources()

legacyForge {
    // 原版模式：只提供套用 Mojang 名稱的原版 Minecraft，不含任何載入器。
    mcpVersion = mc1201.versions.minecraft.get()
    // 只開放範例自己用到、原版沒有公開的類別；各載入器本來就公開它們，所以這個檔案不打包。
    accessTransformers.from("accesstransformer.cfg")
    // 測試同樣以原版 Minecraft 編譯與執行。
    addModdingDependenciesTo(sourceSets.test.get())
}

// 與載入器的範例模組使用相同的專案模組；載入器的範例模組編譯這裡的原始碼時自行宣告同樣的依賴。
dependencies {
    implementation(project(":minecraft_v1.20.1_mod"))
    implementation(project(":minecraft_api"))
    implementation(project(":mahjong-extension:mahjong-extension-api"))
    implementation(project(":example:example-rule"))
    implementation(project(":example-minecraft_common"))

    testImplementation(kotlin("test"))
    // 測試以本體的牌面資源登記表確認範例登記的內容。
    testImplementation(project(":minecraft_common"))
}
