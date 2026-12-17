plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = libs.versions.rules.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            // 與第三方擴充一樣，只用規則本身與 Minecraft API。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            api(project(":minecraft_api"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            // 測試用 Minecraft common 的 registry 實作確認登記結果。
            implementation(project(":minecraft_common"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
        }
    }
}
