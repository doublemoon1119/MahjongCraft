import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.extension.MahjongExtension",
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
            api(project(":mahjong-logic:mahjong-logic"))
            api(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-format:mahjong-format-protocol"))
            api(project(":mahjong-format:mahjong-format-persistence"))
            api(project(":mahjong-ai"))
            api(project(":mahjong-flow:mahjong-flow-server-api"))
            // 只有平台 API（例如 CoreExtensionRegistries）會露出伺服器流程的型別。撰寫擴充不需要伺服器的內部，因此不用 api 帶出，
            // 承載平台自己宣告這個依賴。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
        }

        commonTest.dependencies {
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan"))
            implementation(project(":mahjong-rules:guobiao:mahjong-rules-guobiao"))
            implementation(project(":mahjong-rules:hongkong:mahjong-rules-hongkong"))
            implementation(kotlin("test"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
        }
    }
}
