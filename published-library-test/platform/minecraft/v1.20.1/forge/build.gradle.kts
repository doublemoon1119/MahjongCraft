plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(mc.plugins.moddev.legacyforge)
}

// 範例在 Minecraft 1.20.1 的 Forge 上使用的全部程式。照著範例撰寫 Forge 擴充的專案也只需要這些依賴。
val example: File = rootDir.resolve("../../../example/platform/minecraft")
val sources: List<File> = listOf("mod", "mod-v1.20.1-v1.21.1", "v1.20.1/mod", "v1.20.1/forge").map { example.resolve("$it/src/main") }
sourceSets.main {
    java.srcDirs(sources.map { it.resolve("java") })
    kotlin.srcDirs(sources.map { it.resolve("kotlin") })
}

legacyForge {
    version = mc1201.versions.forge.get()
}

// Forge 把部分原版寫法標成過時，範例與 Fabric 共用的程式只能用原版寫法。
kotlin {
    compilerOptions.freeCompilerArgs.addAll("-Xwarning-level=DEPRECATION:disabled", "-Xwarning-level=OVERRIDE_DEPRECATION:disabled")
}

dependencies {
    modImplementation(mc1201.kotlinforforge)
    modCompileOnly(mc1201.kotlinforforge.lib)
    implementation(project(":common"))
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.20.1-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
}
