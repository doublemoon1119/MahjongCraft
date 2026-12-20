package com.doublemoon1119.mahjongcraft.buildlogic

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * 為不碰 Minecraft 的核心 KMP 模組加上 `wasmJs` 目標，在 JVM 之外再編譯並測試一次共用程式碼。
 *
 * - 只有 JVM 一個目標時，`commonMain` 與 `commonTest` 裡呼叫 JVM 專屬 API 仍能編譯；多一個非 JVM 目標，這類呼叫就會編譯失敗。
 * - 選 `wasmJs`：編譯快、測試在 Windows 與 Linux 上都用 Node 執行，也不需要原生工具鏈。
 * - 只在建置 `core` target 時加上。這些模組也在每個 Minecraft target 的建置中，跑一次就夠，不必每個 target 重跑。
 * - 暫時尚未發布，見 [excludeWasmJsPublications]。Kotlin 的 ABI 檢查也會為它產生 `*.klib.api` 檔，和 JVM 的一樣追蹤公開
 *   API 的變化。
 *
 * 套用在 `mahjongcraft.kotlin-multiplatform` 之後。
 */
class MahjongCraftWasmCheckPlugin : Plugin<Project> {
    /** 建置 `core` target 時加上 `wasmJs` 目標並排除它的發布。 */
    override fun apply(project: Project) = with(project) {
        if (!buildsCoreTarget()) return
        pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            extensions.configure<KotlinMultiplatformExtension> {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    nodejs()
                }
            }
        }
        excludeWasmJsPublications()
    }
}

/**
 * 這次建置是否選了 `core` target。
 *
 * @return 選了 `core` 時為 `true`；選了任何平台 target 時為 `false`。
 */
private fun Project.buildsCoreTarget(): Boolean {
    val selected = (gradle as ExtensionAware).extensions.extraProperties[PlatformTargetsSettingsPlugin.SELECTED_TARGET_IDS_EXTRA]
    return selected == listOf(PlatformTargetCatalog.CORE_TARGET_ID)
}

/**
 * 略過 `wasmJs` 產物的發布：`wasmJs` 的產物暫時尚未發布，開放發布時移除這裡的排除。
 */
private fun Project.excludeWasmJsPublications() {
    pluginManager.withPlugin("maven-publish") {
        tasks.withType<AbstractPublishToMaven>().configureEach {
            onlyIf("wasmJs artifacts are not published yet") { task ->
                (task as AbstractPublishToMaven).publication?.name != WASM_JS_PUBLICATION_NAME
            }
        }
    }
}

/** Kotlin Multiplatform 為 `wasmJs` 目標建立的發布名稱。 */
private const val WASM_JS_PUBLICATION_NAME: String = "wasmJs"
