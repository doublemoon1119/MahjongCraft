plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = "0.0.0-dev"

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic"))
            implementation(project(":mahjong-flow:mahjong-flow-common"))
            implementation(project(":mahjong-flow:mahjong-flow-server"))
            implementation(project(":mahjong-format:mahjong-format-protocol"))
            implementation(project(":mahjong-format:mahjong-format-persistence"))
            implementation(project(":mahjong-ai"))
            api(project(":mahjong-extension-api"))
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
