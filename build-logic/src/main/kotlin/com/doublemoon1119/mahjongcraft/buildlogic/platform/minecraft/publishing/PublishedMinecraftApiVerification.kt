package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.CONSUMER_PROJECT_PATH
import com.doublemoon1119.mahjongcraft.buildlogic.PUBLISHED_LIBRARY_PLUGIN_ID
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.LIBRARY_BUNDLE_PROPERTY
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.registerBundleCheck
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.selectedTargetIds
import com.doublemoon1119.mahjongcraft.buildlogic.runConsumer
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.tasks.Delete
import org.gradle.api.tasks.Exec
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.register
import org.gradle.language.base.plugins.LifecycleBasePlugin

/** 以獨立專案驗證 Minecraft API 發布內容的任務名稱。 */
private const val VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME: String = "verifyPublishedMinecraftApi"

/** 清除上一次 Minecraft API 驗證留下的發布內容的任務名稱。 */
private const val CLEAN_PUBLISHED_MINECRAFT_API_TASK_NAME: String = "cleanPublishedMinecraftApi"

/** 引用 Minecraft API 發布內容的獨立專案相對於根目錄的路徑。 */
private const val MINECRAFT_CONSUMER_PROJECT_PATH: String = "$CONSUMER_PROJECT_PATH/platform/minecraft"

/** 告訴獨立專案要驗證哪些 target 的 Gradle property，內容是以逗號分隔的 target ID。 */
private const val CONSUMER_TARGETS_PROPERTY: String = "mahjongcraft.targets"

/** 以獨立專案驗證準備好的 Minecraft API 的任務名稱。 */
private const val VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME: String = "verifyMinecraftApiBundle"

/**
 * 選擇了 Minecraft target 時，在根專案登記 [VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME]：把 Minecraft API 與它用到的函式庫發布到 build
 * 目錄，再讓 [MINECRAFT_CONSUMER_PROJECT_PATH] 這個獨立專案只從那裡取得它們，編譯範例的正式程式。
 *
 * - 只檢查選擇的 target 的 Minecraft 版本與載入器。
 * - 核心函式庫只發布 JVM 使用的部分，不編譯其他平台。
 */
fun Project.registerPublishedMinecraftApiVerification() {
    val minecraftTargets = selectedMinecraftTargetIds()
    if (minecraftTargets.isEmpty()) return
    val repository = layout.buildDirectory.dir(MINECRAFT_API_VERIFICATION_REPOSITORY_PATH)
    val clean = tasks.register<Delete>(CLEAN_PUBLISHED_MINECRAFT_API_TASK_NAME) {
        description = "Deletes the Minecraft API published by the previous verification."
        delete(repository)
    }
    val verify = tasks.register<Exec>(VERIFY_PUBLISHED_MINECRAFT_API_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Publishes the Minecraft API to the build directory and compiles the example against it from a separate project."
        dependsOn(clean)
        runConsumer(rootProject, MINECRAFT_CONSUMER_PROJECT_PATH)
        args("-P$CONSUMER_TARGETS_PROPERTY=${minecraftTargets.joinToString(",")}")
    }
    val repositorySuffix = "PublicationTo${MINECRAFT_API_VERIFICATION_REPOSITORY.replaceFirstChar(Char::uppercase)}Repository"
    subprojects.forEach { module ->
        module.pluginManager.withPlugin(PUBLISHED_LIBRARY_PLUGIN_ID) {
            module.extensions.configure<PublishingExtension> { repositories.maven(repository) { name = MINECRAFT_API_VERIFICATION_REPOSITORY } }
            verify.configure { listOf("KotlinMultiplatform", "Jvm").forEach { dependsOn("${module.path}:publish$it$repositorySuffix") } }
        }
        module.pluginManager.withPlugin(PUBLISHED_MINECRAFT_API_PLUGIN_ID) {
            verify.configure { dependsOn("${module.path}:publishAllPublicationsTo${repositorySuffix.removePrefix("PublicationTo")}") }
        }
        module.tasks.matching { it.name.startsWith("publish") }.configureEach { mustRunAfter(clean) }
    }
}

/**
 * 選擇了 Minecraft target 時，在根專案登記 [VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME]：不重新發布，讓 [MINECRAFT_CONSUMER_PROJECT_PATH]
 * 這個獨立專案從 [LIBRARY_BUNDLE_PROPERTY] 指定的資料夾取得 Minecraft API，編譯範例的正式程式。用於確認即將上傳的檔案。
 */
fun Project.registerMinecraftApiBundleCheck() {
    val minecraftTargets = selectedMinecraftTargetIds()
    if (minecraftTargets.isEmpty()) return
    registerBundleCheck(VERIFY_MINECRAFT_API_BUNDLE_TASK_NAME, MINECRAFT_CONSUMER_PROJECT_PATH) {
        description = "Compiles the example against the Minecraft API in the folder given by -P$LIBRARY_BUNDLE_PROPERTY from a separate project."
        args("-P$CONSUMER_TARGETS_PROPERTY=${minecraftTargets.joinToString(",")}")
    }
}

/** 取得這次建置選擇的 Minecraft target ID。 */
private fun Project.selectedMinecraftTargetIds(): List<String> = selectedTargetIds().filter { it.startsWith("minecraft-") }
