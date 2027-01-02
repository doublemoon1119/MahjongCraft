plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(mc.plugins.fabric.loom)
}

// 範例在 Minecraft 1.21.1 的 Fabric 上使用的全部程式。照著範例撰寫 Fabric 擴充的專案也只需要這些依賴。
val example: File = rootDir.resolve("../../../example/platform/minecraft")
val sources: List<File> = listOf("mod", "mod-v1.20.1-v1.21.1", "mod-v1.21.1-v26.1.2", "v1.21.1/mod", "fabric", "fabric-v1.20.1-v1.21.1", "v1.21.1/fabric").map { example.resolve("$it/src/main") }
sourceSets.main {
    java.srcDirs(sources.map { it.resolve("java") })
    kotlin.srcDirs(sources.map { it.resolve("kotlin") })
}

dependencies {
    minecraft(mc1211.minecraft)
    // 發布的 API 使用 Mojang 名稱。
    mappings(loom.officialMojangMappings())
    modImplementation(mc1211.fabric.loader)
    modImplementation(mc1211.fabric.api.compile)
    modImplementation(mc1211.fabric.language.kotlin.compile)
    implementation(project(":common"))
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.21.1-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
}
