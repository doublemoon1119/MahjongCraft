plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(mc.plugins.moddev)
}

// 範例在 Minecraft 1.21.1 的 NeoForge 上使用的全部程式。照著範例撰寫 NeoForge 擴充的專案也只需要這些依賴。
val example: File = rootDir.resolve("../../../example/platform/minecraft")
val sources: List<File> = listOf("mod", "mod-v1.20.1-v1.21.1", "mod-v1.21.1-v26.1.2", "v1.21.1/mod", "v1.21.1/neoforge").map { example.resolve("$it/src/main") }
sourceSets.main {
    java.srcDirs(sources.map { it.resolve("java") })
    kotlin.srcDirs(sources.map { it.resolve("kotlin") })
}

neoForge {
    version = mc1211.versions.neoforge.get()
}

// NeoForge 把部分原版寫法標成過時，範例與 Fabric 共用的程式只能用原版寫法。
kotlin {
    compilerOptions.freeCompilerArgs.addAll("-Xwarning-level=DEPRECATION:disabled", "-Xwarning-level=OVERRIDE_DEPRECATION:disabled")
}

dependencies {
    implementation(mc1211.kotlinforforge)
    implementation(project(":common"))
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.21.1-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
}
