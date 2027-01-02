plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(mc.plugins.moddev)
}

// 範例中使用 Minecraft 1.21.1、但不使用任何載入器的部分，以原版 Minecraft 編譯。
val example: File = rootDir.resolve("../../../example/platform/minecraft")
val sources: List<File> = (listOf("mod", "mod-v1.20.1-v1.21.1", "mod-v1.21.1-v26.1.2", "v1.21.1/mod").map(example::resolve) + rootDir.resolve("mod")).map { it.resolve("src/main") }
sourceSets.main {
    java.srcDirs(sources.map { it.resolve("java") })
    kotlin.srcDirs(sources.map { it.resolve("kotlin") })
}

neoForge {
    neoFormVersion = mc1211.versions.neoform.get()
    // 只用範例自己的設定，不使用本體開放的原版類別與成員。
    accessTransformers.from(example.resolve("v1.21.1/mod/accesstransformer.cfg"))
}

dependencies {
    implementation(project(":common"))
    // 這個專案只讀 POM，見根目錄的建置檔，所以使用名稱以 -jvm 結尾的函式庫。
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.21.1-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api-jvm:${libs.versions.extension.api.version.get()}")
}
