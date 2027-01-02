plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(mc.plugins.fabric.loom.unobfuscated)
}

// 範例在 Minecraft 26.1.2 的 Fabric 上使用的全部程式。照著範例撰寫 Fabric 擴充的專案也只需要這些依賴。
val example: File = rootDir.resolve("../../../example/platform/minecraft")
val sources: List<File> = listOf("mod", "mod-v1.21.1-v26.1.2", "v26.1.2/mod", "fabric", "v26.1.2/fabric").map { example.resolve("$it/src/main") }
sourceSets.main {
    java.srcDirs(sources.map { it.resolve("java") })
    kotlin.srcDirs(sources.map { it.resolve("kotlin") })
}

// 只用範例自己的設定，不使用本體開放的原版類別與成員。
loom {
    accessWidenerPath = example.resolve("v26.1.2/fabric/src/main/resources/mahjongcraft_example.accesswidener")
}

dependencies {
    minecraft(mc2612.minecraft)
    implementation(mc2612.fabric.loader)
    implementation(mc2612.fabric.api.compile)
    implementation(mc2612.fabric.language.kotlin.compile)
    implementation(project(":common"))
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v26.1.2-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
}
