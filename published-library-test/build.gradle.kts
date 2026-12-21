import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

val javaToolchain = libs.versions.core.java.toolchain.get().toInt()

subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(javaToolchain)
            // 函式庫發布的每個平台都要列在這裡，all 子專案會比對。
            jvm()
            @OptIn(ExperimentalWasmDsl::class)
            wasmJs {
                nodejs()
            }

            compilerOptions {
                allWarningsAsErrors.set(true)
            }
        }
    }
}
