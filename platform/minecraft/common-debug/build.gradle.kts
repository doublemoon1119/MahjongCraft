// 開發專用 debug 工具中不需要 Minecraft 的部分：debug 規則、情境資料、壓力測試的統計與歷史生成的設定。
// 由各 Minecraft 版本的 debug 模組依賴；它的資源（debug 翻譯與材質）由載入器的 debug 模組一起打包。不發布。
plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    // debug 情境與規則的資料類型以 kotlinx.serialization 編碼。
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm()

    sourceSets {
        jvmMain {
            dependencies {
                implementation(project(":minecraft_common"))
                implementation(project(":mahjong-logic:mahjong-logic"))
                implementation(project(":mahjong-ai"))
                implementation(project(":mahjong-flow:mahjong-flow-common"))
                implementation(project(":mahjong-flow:mahjong-flow-server"))
                implementation(project(":mahjong-format:mahjong-format-protocol"))
                implementation(project(":mahjong-format:mahjong-format-persistence"))
                implementation(project(":mahjong-extension:mahjong-extension-api"))
                implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
                implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
                implementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan"))
                implementation(project(":mahjong-rules:guobiao:mahjong-rules-guobiao"))
                implementation(project(":mahjong-rules:hongkong:mahjong-rules-hongkong"))
                implementation(libs.kotlinx.serialization.json)
            }
        }

        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(project(":mahjong-logic:mahjong-logic-testing"))
                implementation(project(":mahjong-rules:mahjong-rules-testing"))
                implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
                implementation(project(":mahjong-flow:mahjong-flow-testing"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
    }
}
