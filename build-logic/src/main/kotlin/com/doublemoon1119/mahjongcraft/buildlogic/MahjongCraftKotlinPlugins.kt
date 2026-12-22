package com.doublemoon1119.mahjongcraft.buildlogic

import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.registerExtensionSidePublicApiUsageCheck
import com.doublemoon1119.mahjongcraft.buildlogic.verification.registerInternalPackageUsageCheck
import com.doublemoon1119.mahjongcraft.buildlogic.verification.registerPackageCycleCheck
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.TaskCollection
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile
import org.jlleitschuh.gradle.ktlint.KtlintExtension
import java.io.File

/** 套用 MahjongCraft KMP module 的核心 Java baseline 與格式設定。 */
class MahjongCraftKotlinMultiplatformPlugin : Plugin<Project> {
    /** 套用 KMP、base、ktlint、detekt、開啟時的覆蓋率量測與核心 JVM 編譯政策。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("mahjongcraft.base")
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("org.jlleitschuh.gradle.ktlint")
        registerExtensionSidePublicApiUsageCheck {
            extensions.getByType<KotlinMultiplatformExtension>().targets.getByName("jvm").compilations.getByName("main").output.classesDirs
        }
        registerInternalPackageUsageCheck {
            extensions.getByType<KotlinMultiplatformExtension>().targets.getByName("jvm").compilations.getByName("main").output.classesDirs
        }
        registerPackageCycleCheck {
            extensions.getByType<KotlinMultiplatformExtension>().targets.getByName("jvm").compilations.getByName("main").output.classesDirs
        }
        configureKtlint()
        configureDetekt()
        configureCoverage()
        configureMultiplatformJvm(
            catalogVersion("core-java-toolchain").toInt(),
            catalogVersion("core-java-release").toInt(),
            overrideDefaults = false,
        )
        limitTestsToTestedEnvironments()
        writeRelativeSourcePaths()
    }
}

/** 套用 MahjongCraft Kotlin JVM module 的核心 Java baseline 與格式設定。 */
class MahjongCraftKotlinJvmPlugin : Plugin<Project> {
    /** 套用 Kotlin JVM、base、ktlint、detekt、開啟時的覆蓋率量測與核心 JVM 編譯政策。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("mahjongcraft.base")
        pluginManager.apply("org.jetbrains.kotlin.jvm")
        pluginManager.apply("org.jlleitschuh.gradle.ktlint")
        registerExtensionSidePublicApiUsageCheck {
            extensions.getByType<KotlinJvmProjectExtension>().target.compilations.getByName("main").output.classesDirs
        }
        registerInternalPackageUsageCheck {
            extensions.getByType<KotlinJvmProjectExtension>().target.compilations.getByName("main").output.classesDirs
        }
        registerPackageCycleCheck {
            extensions.getByType<KotlinJvmProjectExtension>().target.compilations.getByName("main").output.classesDirs
        }
        configureKtlint()
        configureDetekt()
        configureCoverage()
        configureKotlinJvm(
            catalogVersion("core-java-toolchain").toInt(),
            catalogVersion("core-java-release").toInt(),
            overrideDefaults = false,
        )
    }
}

/**
 * 只執行這次建置要測試的執行環境的測試，見 [testedEnvironments]。
 *
 * 其他環境的程式照常編譯，也照常檢查樣式與公開 API。
 */
private fun Project.limitTestsToTestedEnvironments() {
    val tested = testedEnvironments() ?: return
    extensions.getByType<KotlinMultiplatformExtension>().targets.configureEach {
        val environment = name
        if (environment in tested) return@configureEach
        tasks.withType<AbstractTestTask>().configureEach {
            if (isTestOf(name, environment)) enabled = false
        }
    }
}

/**
 * 判斷測試任務是否屬於某個 Kotlin 目標。Kotlin Multiplatform 以目標名稱開頭命名測試任務，例如 `jvmTest` 與 `wasmJsNodeTest`。
 *
 * @param taskName 測試任務的名稱。
 * @param targetName Kotlin 目標的名稱。
 * @return 屬於這個目標時為 `true`。
 */
internal fun isTestOf(taskName: String, targetName: String): Boolean =
    taskName.startsWith(targetName) && taskName.getOrNull(targetName.length)?.isUpperCase() == true

/**
 * Kotlin/Wasm 的函式庫檔記錄每個原始碼檔的位置。改為相對於專案根目錄，發布的檔案才不會帶著建置機器的資料夾，換一個位置建置的
 * 結果也才相同。
 */
private fun Project.writeRelativeSourcePaths() {
    val base = rootDir.absolutePath
    tasks.withType<Kotlin2JsCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xklib-relative-path-base=$base")
    }
}

/** 排除所有 convention 共用的 generated source。 */
private fun Project.configureKtlint() {
    extensions.configure<KtlintExtension> {
        filter {
            exclude("**/generated/**")
            // 產生器自己登記的 source 資料夾（例如 SQLDelight）本身就在 build/generated 底下，相對路徑看不到 generated。
            exclude { element -> element.file.isGeneratedSource() }
        }
    }
}

/**
 * 是否為建置時產生、放在 `build/generated` 底下的原始碼。
 *
 * @return 產生的原始碼時為 `true`。
 */
private fun File.isGeneratedSource(): Boolean = invariantSeparatorsPath.contains(GENERATED_SOURCE_PATH)

/** 建置時產生的原始碼所在的路徑片段。 */
private const val GENERATED_SOURCE_PATH: String = "/build/generated/"

/**
 * 套用 detekt，只執行共用設定檔明確啟用的規則，並註冊手動執行的 [DETEKT_ALL_TASK_NAME] 任務。
 *
 * detekt 不掛到 `check`，`build` 不會執行它。detekt 為每個 JVM compilation 建立帶型別解析的任務
 * （KMP 為 `detektMainJvm`／`detektTestJvm`，Kotlin JVM 為 `detektMain`／`detektTest`），
 * [DETEKT_ALL_TASK_NAME] 彙整這些任務。外掛預設掛到 `check` 的 `detekt` 任務與各 source set 的
 * `detekt*SourceSet` 任務不做型別解析，需要型別資訊的規則在其中不會執行，因此不納入彙整並從 `check` 移除。
 */
private fun Project.configureDetekt() {
    pluginManager.apply("dev.detekt")
    dependencies.add("detektPlugins", DETEKT_RULES_COORDINATES)
    extensions.configure<DetektExtension> {
        buildUponDefaultConfig.set(false)
        config.setFrom(rootProject.layout.projectDirectory.file(DETEKT_CONFIG_PATH))
    }
    tasks.withType<Detekt>().configureEach { exclude { element -> element.file.isGeneratedSource() } }
    tasks.register(DETEKT_ALL_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Runs detekt with type resolution on every compilation of this project."
        dependsOn(typeResolvedDetektTasks())
    }
    tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) {
        setDependsOn(dependsOn.filterNot { (it as? TaskProvider<*>)?.name == PLAIN_DETEKT_TASK_NAME })
    }
}

/** 這個專案帶型別解析的 detekt 任務，也就是 [DETEKT_ALL_TASK_NAME] 彙整的任務。 */
private fun Project.typeResolvedDetektTasks(): TaskCollection<Detekt> = tasks.withType<Detekt>().matching { task ->
    task.name != PLAIN_DETEKT_TASK_NAME && !task.name.endsWith(SOURCE_SET_DETEKT_TASK_SUFFIX)
}

/**
 * 讓這個專案帶型別解析的 detekt 任務使用 [DetektTypeResolutionService] 整個建置共用的單一名額。
 *
 * 只給各自帶一份 Minecraft 類別的 Minecraft 模組使用；核心模組的 classpath 沒有同名但內容不同的類別，照常並行。
 */
internal fun Project.serializeTypeResolvedDetekt() {
    val typeResolution = gradle.sharedServices.registerIfAbsent(
        DETEKT_TYPE_RESOLUTION_SERVICE,
        DetektTypeResolutionService::class.java,
    ) {
        maxParallelUsages.set(1)
    }
    pluginManager.withPlugin(DETEKT_PLUGIN_ID) {
        typeResolvedDetektTasks().configureEach { usesService(typeResolution) }
    }
}

/** detekt 的 plugin ID。 */
private const val DETEKT_PLUGIN_ID: String = "dev.detekt"

/** 整個建置共用的 detekt 型別解析排隊服務名稱。 */
internal const val DETEKT_TYPE_RESOLUTION_SERVICE: String = "detektTypeResolution"

/** 共用 detekt 設定檔相對於 root project 的路徑。 */
internal const val DETEKT_CONFIG_PATH: String = "config/detekt/detekt.yml"

/** included build 提供的開發工具規則。只加入 detekt 外掛 classpath，不進入正式模組依賴。 */
internal const val DETEKT_RULES_COORDINATES: String =
    "com.doublemoon1119.mahjongcraft.buildlogic:mahjongcraft-detekt-rules:0.0.0-dev"

/** 彙整帶型別解析 detekt 任務、供手動執行的任務名稱。 */
internal const val DETEKT_ALL_TASK_NAME: String = "detektAll"

/** detekt 外掛建立、不做型別解析的整體任務名稱。 */
internal const val PLAIN_DETEKT_TASK_NAME: String = "detekt"

/** detekt 外掛為各 source set 建立、不做型別解析的任務名稱後綴。 */
private const val SOURCE_SET_DETEKT_TASK_SUFFIX: String = "SourceSet"
