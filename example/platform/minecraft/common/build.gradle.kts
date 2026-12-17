plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":example:example-rule"))
            implementation(project(":mahjong-extension:mahjong-extension-api"))
            implementation(project(":minecraft_common"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        jvmTest.dependencies {
            // 測試直接組裝 flow server 的實作；改用公開的擴充測試輔助後移除。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
