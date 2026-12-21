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
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-logic:mahjong-logic-testing"))
        }
    }
}
