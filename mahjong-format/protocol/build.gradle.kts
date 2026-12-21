import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.mahjongcraft.public.api.abi)
    alias(libs.plugins.mahjongcraft.format.contracts)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.format.protocol.api.**",
        "com.doublemoon1119.mahjongcraft.format.protocol.rule.**",
        "com.doublemoon1119.mahjongcraft.format.protocol.conversion.**",
        "com.doublemoon1119.mahjongcraft.format.protocol.component.**",
    )
}

version = libs.versions.format.version.get()

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":mahjong-logic:mahjong-logic"))
            api(project(":mahjong-flow:mahjong-flow-common"))
            // 公開的 DTO 都帶有序列化型別；JSON 只在模組內部使用。
            api(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
        }

        commonTest.dependencies {
            implementation(project(":mahjong-format:mahjong-format-testing"))
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(kotlin("test"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
        }
    }
}
