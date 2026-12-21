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
        "com.doublemoon1119.mahjongcraft.format.persistence.api.**",
        "com.doublemoon1119.mahjongcraft.format.persistence.component.**",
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
            api(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines)
        }

        commonTest.dependencies {
            implementation(project(":mahjong-format:mahjong-format-testing"))
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
        }
    }
}
