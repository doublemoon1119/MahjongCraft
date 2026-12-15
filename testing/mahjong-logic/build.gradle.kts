plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = "0.0.0-dev"

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":mahjong-logic"))
            // 內建規則的測試輔助。
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
        }
    }
}
