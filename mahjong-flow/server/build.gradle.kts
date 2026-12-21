import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.format.contracts)
}

version = libs.versions.flow.version.get()

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines)
            implementation(project(":mahjong-logic:mahjong-logic"))
            implementation(project(":mahjong-ai"))
            implementation(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-flow:mahjong-flow-server-api"))
        }

        commonTest.dependencies {
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan"))
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":mahjong-format:mahjong-format-persistence"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-format:mahjong-format-testing"))
        }
    }
}
