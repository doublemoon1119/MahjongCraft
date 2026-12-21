import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.public.api.abi)
}

publicApiAbi {
    includedNames.addAll(
        "com.doublemoon1119.mahjongcraft.logic.api.**",
        "com.doublemoon1119.mahjongcraft.logic.base.**",
        "com.doublemoon1119.mahjongcraft.logic.component.**",
        "com.doublemoon1119.mahjongcraft.logic.config.**",
        "com.doublemoon1119.mahjongcraft.logic.id.**",
        "com.doublemoon1119.mahjongcraft.logic.judgment.**",
        "com.doublemoon1119.mahjongcraft.logic.module.**",
        "com.doublemoon1119.mahjongcraft.logic.registry.**",
        "com.doublemoon1119.mahjongcraft.logic.table.**",
        "com.doublemoon1119.mahjongcraft.logic.tile.**",
        "com.doublemoon1119.mahjongcraft.logic.util.**",
        "com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata",
    )
}

version = libs.versions.logic.version.get()

val generatedProjectMetadataDir = layout.buildDirectory.dir("generated/sources/projectMetadata/commonMain/kotlin")
val generateProjectMetadata = tasks.register("generateProjectMetadata") {
    group = "build setup"
    description = "Generates shared compile-time project metadata from the root Gradle configuration."
    val projectId = rootProject.extra["projectId"] as String
    val projectDisplayName = rootProject.extra["projectDisplayName"] as String
    val outputFile = generatedProjectMetadataDir.map {
        it.file("com/doublemoon1119/mahjongcraft/metadata/GeneratedMahjongCraftMetadata.kt")
    }
    inputs.property("projectId", projectId)
    inputs.property("projectDisplayName", projectDisplayName)
    outputs.dir(generatedProjectMetadataDir)
    doLast {
        val file = outputFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.doublemoon1119.mahjongcraft.metadata

            /** 由 Gradle project metadata 產生的內部編譯期常數。 */
            internal object GeneratedMahjongCraftMetadata {
                /** MahjongCraft 的穩定專案 ID。 */
                const val PROJECT_ID: String = "$projectId"

                /** MahjongCraft 的玩家可見名稱。 */
                const val PROJECT_DISPLAY_NAME: String = "$projectDisplayName"
            }
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain {
            // 以任務作為原始碼來源：編譯、ktlint 等讀取原始碼的任務都會先產生檔案，不必各自宣告依賴。
            kotlin.srcDir(generateProjectMetadata)
        }

        commonTest.dependencies {
            // 用內建規則跑完整對局的測試。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan"))
            implementation(kotlin("test"))
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
        }
    }
}
