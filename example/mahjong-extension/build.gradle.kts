plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

version = libs.versions.extension.api.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":mahjong-extension-api"))
            implementation(libs.kotlinx.serialization.json)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":testing:testing-mahjong-flow"))
            implementation(project(":testing:testing-mahjong-logic"))
            // 測試直接組裝 flow server 的實作；改用公開的擴充測試輔助後移除。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
        }
    }
}
