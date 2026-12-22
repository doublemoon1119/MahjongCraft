// 版本由根專案的外掛帶入。
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** 上一個相容的版本。 */
val baselineVersion = providers.gradleProperty("mahjongcraft.baselineVersion").get()

/** 上一個版本的範例擴充與測試。 */
val baselineExtension = File(providers.gradleProperty("mahjongcraft.baselineExtension").get())

// 目前的函式庫來自這次發布的位置，上一個版本來自 Maven Central。
repositories {
    maven(rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get()))
    mavenCentral()
}

kotlin {
    jvmToolchain(libs.versions.core.java.toolchain.get().toInt())
    sourceSets.named("main") { kotlin.srcDir(baselineExtension.resolve("example/rule/src/commonMain/kotlin")) }
    sourceSets.named("test") {
        kotlin.srcDirs(
            baselineExtension.resolve("example/rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/integration"),
            baselineExtension.resolve("published-library-test/extension/src/commonTest/kotlin"),
        )
    }
}

dependencies {
    // 以上一個版本編譯，執行時只有目前的版本，與玩家更新 MahjongCraft 卻沒有更新擴充時相同。
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:$baselineVersion")
    listOf("mahjong-extension-api", "mahjong-extension-testing").forEach { name ->
        testCompileOnly("com.doublemoon1119.mahjongcraft:$name:$baselineVersion")
        testRuntimeOnly("com.doublemoon1119.mahjongcraft:$name:${libs.versions.extension.api.version.get()}")
    }
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
}
