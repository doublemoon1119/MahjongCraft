plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.wasm.check)
}

version = libs.versions.rules.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            // 測試輔助只給測試原始碼使用，正式程式不得依賴這個模組。
            api(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":mahjong-logic:mahjong-logic-testing"))
        }
    }
}
