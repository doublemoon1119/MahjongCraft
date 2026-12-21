import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.public.api.abi)
    alias(libs.plugins.kotlin.serialization)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.extension.testing.v0.**",
    )
}

version = libs.versions.extension.api.version.get()

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            // 測試輔助只給測試原始碼使用，正式程式不得依賴這個模組。
            api(project(":mahjong-extension:mahjong-extension-api"))
            // 只有平台 API 會露出伺服器流程的型別，與 mahjong-extension-api 相同。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
            implementation(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.serialization.json)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
