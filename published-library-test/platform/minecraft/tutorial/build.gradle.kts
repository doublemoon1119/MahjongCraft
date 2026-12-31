plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// 教學的 Minecraft 章節接續前面與平台無關的頁面，因此兩部分一起編譯。
extra["tutorialPages"] = listOf("1-project.md", "2-rule.md", "platform/minecraft/1-mod.md", "platform/minecraft/2-tiles-and-table.md")
    .map { rootDir.resolve("../../../docs/tutorial/$it") }
apply(from = "../../../tutorial-files.gradle.kts")

/** 教學中的一個資料夾，編譯前先從頁面取出檔案。 */
fun tutorialFolder(path: String): FileCollection = files(layout.buildDirectory.dir("tutorial/$path")).builtBy("extractTutorialFiles")

kotlin.sourceSets.main { kotlin.srcDir(tutorialFolder("2-tiles-and-table/src/main/kotlin")) }

// 章節的第二頁會換掉第一頁的檔案，因此另外編譯只做完第一頁的模組。
val firstPage: SourceSet = sourceSets.create("firstPage")
kotlin.sourceSets.named("firstPage") { kotlin.srcDir(tutorialFolder("1-mod/src/main/kotlin")) }
configurations.named(firstPage.compileOnlyConfigurationName) { extendsFrom(configurations.compileOnly.get()) }
tasks.classes { dependsOn(firstPage.classesTaskName) }

dependencies {
    // 執行時由安裝的本體提供。
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:${libs.versions.minecraft.mod.version.get()}")
    compileOnly(libs.kotlinx.serialization.json)
}
