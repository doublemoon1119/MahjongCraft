plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// 範例的規則，以及範例中所有 Minecraft 版本共用、不使用 Minecraft 類別的部分。同一份程式碼在主專案引用原始碼模組，在這裡改用發布的
// 函式庫。
val example: File = rootDir.resolve("../../../example")
sourceSets.main {
    kotlin.srcDirs(example.resolve("rule/src/commonMain/kotlin"), example.resolve("platform/minecraft/common/src/commonMain/kotlin"))
    resources.srcDir(example.resolve("platform/minecraft/common/src/jvmMain/resources"))
}

dependencies {
    // 執行時由安裝的本體提供。
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly(libs.kotlinx.serialization.json)
}
