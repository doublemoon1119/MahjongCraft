plugins {
    kotlin("jvm")
}

group = rootProject.group
version = rootProject.version

dependencies {
    compileOnly(libs.detekt.api)
    compileOnly(libs.detekt.kotlin.analysis.api)
    testImplementation(libs.detekt.api)
    testImplementation(libs.detekt.test)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

// 測試建立的暫存檔放在 build 目錄中，不累積在系統的暫存資料夾。
apply(from = rootProject.file("gradle/test-temporary-directory.gradle.kts"))
