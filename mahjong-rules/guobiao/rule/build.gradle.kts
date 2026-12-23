import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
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
            implementation(kotlin("test"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
        }
    }
}
