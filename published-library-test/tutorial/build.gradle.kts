// 版本由根專案的多平台外掛帶入，兩者是同一個函式庫。
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 教學中與平台無關的頁面。程式碼直接取自文件，這裡只決定依賴的版本。
extra["tutorialPages"] = listOf("1-project.md", "2-rule.md").map { rootDir.resolve("../docs/tutorial/$it") }
apply(from = "../tutorial-files.gradle.kts")

/** 教學中的一個資料夾，編譯前先從頁面取出檔案。 */
fun tutorialFolder(path: String): FileCollection = files(layout.buildDirectory.dir("tutorial/$path")).builtBy("extractTutorialFiles")

kotlin {
    jvmToolchain(libs.versions.core.java.toolchain.get().toInt())
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
    sourceSets.main { kotlin.srcDir(tutorialFolder("2-rule/src/main/kotlin")) }
    sourceSets.test { kotlin.srcDir(tutorialFolder("2-rule/src/test/kotlin")) }
}

// 第二頁會換掉第一頁的檔案，因此另外編譯只做完第一頁的專案。
val firstPage: SourceSet = sourceSets.create("firstPage")
kotlin.sourceSets.named("firstPage") {
    kotlin.srcDirs(tutorialFolder("1-project/src/main/kotlin"), tutorialFolder("1-project/src/test/kotlin"))
}
configurations.named(firstPage.implementationConfigurationName) { extendsFrom(configurations.testImplementation.get()) }
tasks.check { dependsOn(firstPage.classesTaskName) }

// 與第一頁的建置設定相同。
dependencies {
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
    compileOnly(libs.kotlinx.serialization.json)

    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:${libs.versions.extension.api.version.get()}")
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
