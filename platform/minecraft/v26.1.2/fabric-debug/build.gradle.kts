import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSharedVersionSources
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeTestSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.modrinth

plugins {
    alias(mc.plugins.mahjongcraft.minecraft.loader)
    alias(mc.plugins.fabric.loom.unobfuscated)
    // debug 情境與規則的資料類型以 kotlinx.serialization 編碼。
    alias(libs.plugins.kotlin.serialization)
    // 讓 debugKoinApplication 在編譯期檢查 debug 服務的依賴。
    alias(libs.plugins.koin.compiler)
}

configure<com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModPackagingExtension> {
    modId.set("mahjongcraft_debug")
    // 版本與本體相同；fabric.mod.json 要求同一版本的本體。
    loader.set("fabric")
    // 只在開發時使用，CI 不收集它的 JAR。
    distributable.set(false)
    displayName.set("MahjongCraft Debug Tools")
    description.set("Development-only debug commands and tools for MahjongCraft.")
    dependencyRequirements.put("minecraft", mc2612.versions.require.fabric.minecraft)
    dependencyRequirements.put("fabricLoader", mc2612.versions.require.fabric.loader)
    dependencyRequirements.put("fabricApi", mc2612.versions.require.fabric.api)
    dependencyRequirements.put("fabricLanguageKotlin", mc2612.versions.require.fabric.language.kotlin)
}

// 一起編譯跨版本共用的 platform/minecraft/fabric-debug；這裡只放 26.1.2 的設定檔。
includeSharedVersionSources()

// debug 中呼叫 Minecraft 但不用載入器的程式在 :minecraft_v26.1.2_mod-debug 與它一起編譯的跨版本共用
// platform/minecraft/mod-debug，不需要 Minecraft 的程式、翻譯與材質在 :minecraft_common-debug。本體開發執行只載入這個
// 模組、不帶它的依賴，因此兩者的原始碼與資源都納入本模組，由 Loom 一起打包。
includeSourcesOf(":minecraft_common-debug", "src/jvmMain")
includeSourcesOf(":minecraft_v26.1.2_mod-debug")
// 各載入器共用的 debug 組裝測試；本模組提供 Fabric 的服務組合。
includeTestSourcesOf(":minecraft_v26.1.2_mod-debug", "src/loaderTest/kotlin")

repositories {
    // 提供 Jade。
    modrinth()
}

dependencies {
    minecraft(mc2612.minecraft)
    implementation(mc2612.fabric.loader)
    // Fabric API 與 Fabric Language Kotlin 以支援的最舊版本編譯，開發執行與測試載入最新版本。
    compileOnly(mc2612.fabric.api.compile)
    localRuntime(mc2612.fabric.api.dev)
    compileOnly(mc2612.fabric.language.kotlin.compile)
    localRuntime(mc2612.fabric.language.kotlin.dev)

    // 這個版本的 Minecraft 沒有混淆，直接使用本體的編譯結果；執行與測試時沿用本體完整的依賴清單。
    implementation(project(":minecraft_v26.1.2_fabric"))
    // 本體附帶的專案模組與函式庫，與載入器模組相同的共用清單。
    minecraftModLibraries.addTo("implementation")
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    // 自動測試讀取 Jade 提示框的外掛只對 Jade 的 API 編譯；開發執行載入 Jade 時才會載入它。
    compileOnly(mc2612.jade.fabric.compile)
    // 自動測試從 ModMenu 的模組清單打開設定畫面，只對 ModMenu 編譯；開發執行載入 ModMenu 時才會用到。
    compileOnly(mc2612.mod.menu.compile)

    // 這個版本的 Loom 不把上面只供開發執行的依賴帶進測試。
    testImplementation(mc2612.fabric.api.dev)
    testImplementation(mc2612.fabric.language.kotlin.dev)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(project(":mahjong-logic:mahjong-logic-testing"))
    testImplementation(project(":mahjong-flow:mahjong-flow-testing"))
    testImplementation(project(":mahjong-rules:mahjong-rules-testing"))
    testImplementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
}
