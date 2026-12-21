import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.mahjongcraft.format.contracts)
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
            // 內建規則與第三方擴充一樣，只用擴充 API。
            api(project(":mahjong-extension:mahjong-extension-api"))
        }

        commonTest.dependencies {
            implementation(project(":mahjong-format:mahjong-format-testing"))
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-extension:mahjong-extension-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-server"))
        }
    }
}
