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

// 檢查即將上傳的檔案時，要發布的函式庫只能是那些檔案的版本。依賴要求同一個或更新的版本號碼、卻不是它時失敗，否則 Gradle 會改從
// Maven Central 取得較新的版本，實際測到的就不是要發布的檔案。
val releasedVersions: Map<String, String> = providers.gradleProperty("mahjongcraft.bundlePublications").orNull.orEmpty().split(",").filter { it.isNotEmpty() }.associate { coordinates -> coordinates.split(":").let { "${it[0]}:${it[1]}" to it[2] } }
allprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val released = releasedVersions["${requested.group}:${requested.name}"] ?: return@eachDependency
            fun numbers(version: String) = version.substringBefore('-').split('.').map(String::toInt)
            val newer = numbers(requested.version.orEmpty().ifEmpty { "0" }).zip(numbers(released)).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: true
            check(requested.version == released || !newer) { "$requested was requested, but this release holds $released" }
        }
    }
}
