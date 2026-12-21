plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":example:example-rule"))
            implementation(project(":mahjong-extension:mahjong-extension-api"))
            implementation(project(":minecraft_api"))
        }

        commonTest.dependencies {
            // 確認範例的呈現不會套用到其他規則的設定。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            // 測試以本體的登記表確認範例登記的內容。
            implementation(project(":minecraft_common"))
            implementation(kotlin("test"))
            implementation(project(":mahjong-extension:mahjong-extension-testing"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
        }

        jvmTest.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
