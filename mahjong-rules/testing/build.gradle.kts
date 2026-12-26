import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = libs.versions.rules.version.get()

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            // 測試輔助只給測試原始碼使用，正式程式不得依賴這個模組。
            implementation(libs.kotlinx.coroutines)
            implementation(project(":mahjong-logic:mahjong-logic"))
            implementation(project(":mahjong-flow:mahjong-flow-common"))
            implementation(project(":mahjong-flow:mahjong-flow-server"))
            implementation(project(":mahjong-format:mahjong-format-protocol"))
            implementation(project(":mahjong-format:mahjong-format-persistence"))
            implementation(project(":mahjong-ai"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-extension:mahjong-extension-testing"))
            api(project(":mahjong-extension:mahjong-extension-api"))
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            api(project(":mahjong-rules:sichuan:mahjong-rules-sichuan"))
            api(project(":mahjong-rules:guobiao:mahjong-rules-guobiao"))
            api(project(":mahjong-rules:hongkong:mahjong-rules-hongkong"))
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
