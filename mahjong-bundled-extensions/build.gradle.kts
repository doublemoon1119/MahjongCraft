plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = libs.versions.bundled.extensions.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":mahjong-extension-api"))
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
        }

        commonTest.dependencies {
            // 測試以 flow server 的登記表確認擴充登記的內容。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
            implementation(kotlin("test"))
        }
    }
}
