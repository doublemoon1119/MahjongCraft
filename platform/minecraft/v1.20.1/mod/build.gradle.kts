import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSharedVersionSources
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.modrinth

// Minecraft 1.20.1 中與載入器無關的程式與資源，由各載入器模組一起編譯；這個模組自己只對原版 Minecraft 編譯與測試，
// 確認其中的程式不依賴任何載入器，產出的完整 JAR 不發布，只發布公開 API。
//
// 各 Minecraft 版本相同的程式、資源與測試放在跨版本共用的 platform/minecraft/mod，這個模組一起編譯；這裡只放 1.20.1
// 的轉接與版本專屬的檔案。資料包（配方、進度、戰利品表、物品標籤）的格式與資料夾名稱會隨 Minecraft 版本改變，放在這裡，
// 新增版本時在該版本自己的 mod 模組另外維護一份。模型、材質、語言檔沒有隨版本改變，放在 :minecraft_common。

plugins {
    alias(libs.plugins.mahjongcraft.minecraft.mod)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.moddev.legacyforge)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.mahjongcraft.public.api.abi)
    alias(libs.plugins.mahjongcraft.published.minecraft.api)
    alias(libs.plugins.mahjongcraft.format.contracts)
}

description = "Compile-only API for mods that extend MahjongCraft on Minecraft 1.20.1, with Mojang names. Never bundle it: " +
    "the installed MahjongCraft mod provides the classes."

// 一起編譯跨版本共用的 platform/minecraft/mod。
includeSharedVersionSources()

// 各 Minecraft 版本共用 platform/minecraft/mod 的格式檔，由 1.21.1 負責寫入，其他版本只比對。
formatContracts {
    directory.set(rootProject.layout.projectDirectory.dir("platform/minecraft/mod/format"))
    updatable.set(false)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.**",
        "com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongExtension",
        "com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension",
    )
}

legacyForge {
    // 原版模式：只提供套用 Mojang 名稱的原版 Minecraft，不含任何載入器。
    mcpVersion = mc1201.versions.minecraft.get()
    // 預設讀取 src/main/resources/META-INF/accesstransformer.cfg，Forge 執行時讀同一份；Fabric 由本 mod 的 access widener 與
    // Fabric API 附帶的 access widener 開放同樣的對象。
    validateAccessTransformers = true
    // 測試同樣以原版 Minecraft 編譯與執行。
    addModdingDependenciesTo(sourceSets.test.get())
}

repositories {
    // 光影的陰影判斷對其編譯的 Iris 只發布在 Modrinth 的 Maven 倉庫。
    modrinth()
}

tasks.withType<Test>().configureEach {
    // 測試比對資料包說明列出的 ID 與程式登記的 ID。
    val dataPackGuide = rootProject.layout.projectDirectory.file("platform/minecraft/data-packs.md")
    inputs.file(dataPackGuide).withPropertyName("dataPackGuide").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("mahjongcraft.dataPackGuide", dataPackGuide.asFile.absolutePath)
}

// 與載入器模組使用相同的專案模組與函式庫；載入器模組編譯這裡的原始碼時自行宣告同樣的依賴，並負責打包。
dependencies {
    // 發布的 API 用到的型別來自這裡；Minecraft 由使用者的載入器外掛提供。
    minecraftApi(project(":minecraft_api"))
    // 本體附帶的專案模組與函式庫，與載入器模組相同的共用清單。
    minecraftModLibraries.addTo("implementation")
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    // 共用的 mixin 只對註解編譯；各載入器在執行時提供 Mixin 與 MixinExtras。
    compileOnly(mc1201.mixin)
    compileOnly(mc1201.mixinextras.common)
    // 光影的陰影判斷只對 Iris 的 API 編譯；API 不含 Minecraft 的類別，可以對任何載入器版本的 Iris 編譯。
    compileOnly(mc1201.iris.compile)
    // Forge 版的 Jade 由 ModDevGradle 轉成 Mojang 名稱。
    modCompileOnly(mc1201.jade.forge.compile)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":mahjong-logic:mahjong-logic-testing"))
    testImplementation(project(":mahjong-rules:mahjong-rules-testing"))
    testImplementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
    testImplementation(project(":mahjong-flow:mahjong-flow-testing"))
    // 內建規則這個版本格式的進度，讓資源測試看得到完整的進度。
    testImplementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-v1.20.1"))
    testImplementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-v1.20.1"))
    testImplementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-v1.20.1"))
    testImplementation(project(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-v1.20.1"))
    testImplementation(project(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-v1.20.1"))
    testImplementation(project(":mahjong-format:mahjong-format-testing"))
}
