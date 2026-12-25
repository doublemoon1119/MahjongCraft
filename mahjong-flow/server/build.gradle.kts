import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.format.contracts)
}

version = libs.versions.flow.version.get()
description = "MahjongCraft platform API: authoritative room and game flow. For hosting platforms; may change in any release."

kotlin {
    jvm {
        // 這個模組的 JVM 測試有許多整場對局，分成兩個程序執行可明顯縮短時間；同一個程序內仍依序執行。
        testRuns.named("test") {
            executionTask.configure {
                maxParallelForks = 2
            }
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines)
            api(project(":mahjong-logic:mahjong-logic"))
            api(project(":mahjong-ai"))
            api(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-flow:mahjong-flow-server-api"))
        }

        commonTest.dependencies {
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan"))
            implementation(project(":mahjong-rules:guobiao:mahjong-rules-guobiao"))
            implementation(project(":mahjong-rules:hongkong:mahjong-rules-hongkong"))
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
