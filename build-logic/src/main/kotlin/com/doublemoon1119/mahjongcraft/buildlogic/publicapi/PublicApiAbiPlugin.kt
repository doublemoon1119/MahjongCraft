package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import com.doublemoon1119.mahjongcraft.buildlogic.PLATFORM_API_MARKER
import com.doublemoon1119.mahjongcraft.buildlogic.isTestFixturesModule
import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import java.io.File
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.file.FileTree
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

/**
 * 為明確指定範圍的模組啟用 Kotlin 公開 API 的 ABI 檢查。
 *
 * - 每個套用此 convention 的模組都必須在 `publicApiAbi` 列出要保證的型別。外掛不會把所有 `api` 套件自動視為穩定介面。
 * - 名稱在 `internal` 子套件中的型別一律不受保護，即使所在套件被整個納入。
 * - `check` 另外執行 `verifyPublicApiReferences`：受保護的簽章只能引用受保護的型別。
 */
class PublicApiAbiPlugin : Plugin<Project> {
    /**
     * 建立範圍設定，並在 Kotlin 外掛套用後接入內建 ABI 驗證。
     *
     * @param project 要驗證公開介面的模組。
     */
    override fun apply(project: Project) = with(project) {
        val publicApiAbi = extensions.create<PublicApiAbiExtension>("publicApiAbi")

        pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            configurePublicApiAbi(publicApiAbi)
            registerPublicApiReferenceCheck {
                extensions.getByType<KotlinMultiplatformExtension>().targets.getByName("jvm").compilations.getByName("main").output.classesDirs
            }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
            configurePublicApiAbi(publicApiAbi)
            registerPublicApiReferenceCheck {
                extensions.getByType<KotlinJvmProjectExtension>().target.compilations.getByName("main").output.classesDirs
            }
        }
    }
}

/**
 * 一個模組的 JVM ABI 傾印檔。公開 API 的引用檢查與使用檢查讀取 class 檔，都只對照 JVM 的傾印，經由這裡取得。
 *
 * @param moduleDirectory 模組目錄。
 * @return 模組 [ABI_DUMP_DIRECTORY] 中的 JVM 傾印，不含 klib 傾印。
 */
internal fun Project.jvmAbiDumps(moduleDirectory: File): FileTree =
    fileTree(moduleDirectory.resolve(ABI_DUMP_DIRECTORY)) { include(JVM_ABI_DUMP_PATTERN).exclude(KLIB_ABI_DUMP_PATTERN) }

/** JVM 的 ABI 傾印檔名。 */
private const val JVM_ABI_DUMP_PATTERN: String = "*.api"

/** 多平台 klib 的 ABI 傾印檔名；同樣以 `.api` 結尾，但格式不同，不列入。 */
private const val KLIB_ABI_DUMP_PATTERN: String = "*.klib.api"

/**
 * 註冊公開 API 引用檢查並接到 `check`。
 *
 * @param mainClasses 取得主要程式 class 檔目錄；在任務設定時才呼叫，build script 宣告的 Kotlin target 已經建立。
 */
private fun Project.registerPublicApiReferenceCheck(mainClasses: () -> FileCollection) {
    val verify = tasks.register("verifyPublicApiReferences", VerifyPublicApiReferencesTask::class.java) {
        group = "verification"
        description = "Verifies that protected public API signatures reference only protected types."
        ownAbiDumps.from(jvmAbiDumps(projectDir))
        allAbiDumps.from(provider { abiDumpModuleDirectories().map(::jvmAbiDumps) })
        classesDirectories.from(provider { mainClasses() })
        referencePackagePrefix.set(PUBLIC_API_REFERENCE_PREFIX)
    }
    tasks.named("check").configure { dependsOn(verify) }
}

/**
 * 扮演第三方擴充的模組註冊公開 API 使用檢查並接到 `check`；其他模組不做任何事。
 *
 * - 範例模組只能另外使用範例自己的套件。
 * - 內建規則模組只能另外使用該規則自己的套件。
 * - 規則的測試輔助模組只給測試使用，不檢查。
 *
 * @param mainClasses 取得主要程式 class 檔目錄；在任務設定時才呼叫，build script 宣告的 Kotlin target 已經建立。
 */
internal fun Project.registerExtensionSidePublicApiUsageCheck(mainClasses: () -> FileCollection) {
    val allowedPackagePrefixes = extensionSideAllowedPackagePrefixes() ?: return
    val verify = tasks.register("verifyPublicApiUsage", VerifyPublicApiUsageTask::class.java) {
        group = "verification"
        description = "Verifies that extension-side code uses only MahjongCraft types protected as public API."
        allAbiDumps.from(provider { abiDumpModuleDirectories().map(::jvmAbiDumps) })
        classesDirectories.from(provider { mainClasses() })
        referencePackagePrefix.set(PUBLIC_API_REFERENCE_PREFIX)
        this.allowedPackagePrefixes.set(allowedPackagePrefixes)
    }
    tasks.named("check").configure { dependsOn(verify) }
}

/**
 * 依模組目錄決定扮演第三方擴充的模組另外可以使用的套件。
 *
 * @return 不必受保護也可以使用的型別名稱前綴；不是擴充側模組時為 null。
 */
private fun Project.extensionSideAllowedPackagePrefixes(): List<String>? {
    val root = rootProject.rootDir.toPath()
    val directory = projectDir.toPath()
    if (directory.startsWith(root.resolve(EXAMPLE_DIRECTORY))) return listOf(EXAMPLE_PACKAGE_PREFIX)
    val rulesDirectory = root.resolve(RULES_DIRECTORY)
    if (!directory.startsWith(rulesDirectory) || directory == rulesDirectory || isTestFixturesModule()) return null
    val rule = rulesDirectory.relativize(directory).getName(0).toString()
    return listOf("$RULES_PACKAGE_PREFIX$rule/")
}

/**
 * 可能有 ABI 基準的模組目錄：目前載入的所有 project，以及所有平台 target 與範例的模組，不受目前選擇的 target 影響。
 *
 * @return 模組目錄。
 */
internal fun Project.abiDumpModuleDirectories(): Set<File> {
    val root = rootProject.rootDir
    val targets = PlatformTargetCatalog.loadAll(root)
    return buildSet {
        rootProject.allprojects.mapTo(this) { it.projectDir }
        targets.flatMap { it.modules + it.exampleModules }.mapTo(this) { root.resolve(it) }
    }
}

/**
 * 讓型別的完整名稱同時涵蓋它的成員與巢狀類別。
 *
 * JVM 的比對只看類別名稱，klib 的比對則逐一比對成員的完整名稱；只列出類別時，klib 的基準會少了全部成員。
 *
 * @param name ABI filter 的完整名稱或 glob pattern。
 * @return 要交給 Kotlin ABI 驗證的名稱。已含萬用字元時只有原本的名稱。
 */
private fun withMembers(name: String): List<String> = if ('*' in name) listOf(name) else listOf(name, "$name.**")

/** 一律不承諾的 `internal` 子套件：MahjongCraft 模組之間共用、但不給擴充使用的公開型別放在這裡。 */
private const val INTERNAL_PACKAGES = "**.internal.**"

/** ABI 基準所在的資料夾，相對於模組目錄。 */
private const val ABI_DUMP_DIRECTORY = "api"

/** 範例模組所在的資料夾，相對於 root project。 */
private const val EXAMPLE_DIRECTORY = "example"

/** 範例自己的套件，以 `/` 分隔。 */
private const val EXAMPLE_PACKAGE_PREFIX = "com/doublemoon1119/mahjongcraft/example/"

/** 內建規則所在的資料夾，相對於 root project；其下第一層資料夾是規則名稱。 */
private const val RULES_DIRECTORY = "mahjong-rules"

/** 內建規則的套件，以 `/` 分隔；後面接規則名稱。 */
private const val RULES_PACKAGE_PREFIX = "com/doublemoon1119/mahjongcraft/rules/"

/** 公開 API 引用檢查比對的型別名稱前綴。 */
private const val PUBLIC_API_REFERENCE_PREFIX = "com/doublemoon1119/mahjongcraft/"

/**
 * 將明確列出的公開型別範圍接到 Kotlin ABI 驗證。
 *
 * @param extension 此模組的 ABI 範圍設定。
 */
@OptIn(ExperimentalAbiValidation::class)
private fun Project.configurePublicApiAbi(extension: PublicApiAbiExtension) {
    extensions.configure<KotlinBaseExtension> {
        abiValidation {
            filters {
                include {
                    byNames.set(
                        extension.includedNames.map { names ->
                            require(names.isNotEmpty()) {
                                "publicApiAbi.includedNames must contain at least one ABI filter"
                            }
                            require(names.none { it.isBlank() }) {
                                "publicApiAbi.includedNames must not contain blank ABI filters"
                            }
                            names.flatMapTo(mutableSetOf(), ::withMembers)
                        },
                    )
                }
                exclude {
                    byNames.set(
                        extension.excludedNames.map { names ->
                            require(names.none { it.isBlank() }) {
                                "publicApiAbi.excludedNames must not contain blank ABI filters"
                            }
                            names.flatMapTo(mutableSetOf(INTERNAL_PACKAGES), ::withMembers)
                        },
                    )
                    // 平台 API 不承諾相容；以標記排除，不以套件名稱排除（Minecraft 端的套件本來就以 `platform` 開頭）。
                    annotatedWith.add(PLATFORM_API_MARKER)
                }
            }
        }
    }
}
