import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvmToolchain(libs.versions.core.java.toolchain.get().toInt())
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
    }

    sourceSets {
        // 只宣告直接使用的函式庫，其餘都必須由發布資訊帶出。
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.io)
            implementation("com.doublemoon1119:mahjong-extension-testing:${libs.versions.extension.api.version.get()}")
            implementation("com.doublemoon1119:mahjong-flow-client:${libs.versions.flow.version.get()}")
            implementation("com.doublemoon1119:mahjong-storage-history-sqlite:${libs.versions.storage.version.get()}")
        }
    }
}
