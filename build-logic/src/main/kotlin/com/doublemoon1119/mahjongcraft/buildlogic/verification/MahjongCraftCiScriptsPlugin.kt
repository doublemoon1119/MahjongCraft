package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.DETEKT_ALL_TASK_NAME
import com.doublemoon1119.mahjongcraft.buildlogic.DETEKT_CONFIG_PATH
import com.doublemoon1119.mahjongcraft.buildlogic.DETEKT_RULES_COORDINATES
import com.doublemoon1119.mahjongcraft.buildlogic.PLAIN_DETEKT_TASK_NAME
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.named
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jlleitschuh.gradle.ktlint.KtlintExtension

/**
 * 讓 root project 用 ktlint 與 detekt 檢查 CI 的 Kotlin script（[CI_SCRIPTS_PATH] 底下的 `.kts`）。
 *
 * - ktlint 的 Kotlin script 任務除了 root 本身的 `.kts`，也檢查 CI script，並掛在 `check` 底下，`build` 會執行。
 * - detekt 的 `detekt` 任務只檢查 CI script，不做型別解析（script 不屬於任何 compilation）；
 *   與各模組相同，它不掛在 `check` 底下，由 `detektAll` 執行。
 */
class MahjongCraftCiScriptsPlugin : Plugin<Project> {
    /** 套用並設定 ktlint 與 detekt。 */
    override fun apply(project: Project): Unit = with(project) {
        pluginManager.apply("org.jlleitschuh.gradle.ktlint")
        extensions.configure<KtlintExtension> {
            kotlinScriptAdditionalPaths { include(fileTree(CI_SCRIPTS_PATH)) }
        }
        pluginManager.apply("dev.detekt")
        dependencies.add("detektPlugins", DETEKT_RULES_COORDINATES)
        extensions.configure<DetektExtension> {
            buildUponDefaultConfig.set(false)
            config.setFrom(layout.projectDirectory.file(DETEKT_CONFIG_PATH))
            source.setFrom(fileTree(CI_SCRIPTS_PATH) { include("**/*.kts") })
        }
        val detekt = tasks.named<Detekt>(PLAIN_DETEKT_TASK_NAME)
        tasks.register(DETEKT_ALL_TASK_NAME) {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "Runs detekt on the CI Kotlin scripts."
            dependsOn(detekt)
        }
        tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) {
            setDependsOn(dependsOn.filterNot { (it as? TaskProvider<*>)?.name == PLAIN_DETEKT_TASK_NAME })
        }
        Unit
    }

    private companion object {
        /** CI 的 Kotlin script 所在的資料夾，相對於 root project。 */
        const val CI_SCRIPTS_PATH: String = ".github/scripts"
    }
}
