package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.isRuleTestFixturesModule
import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.referencedTypes
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 檢查核心以外的模組，正式程式沒有用到其他模組的 `internal` 套件。
 *
 * - `internal` 套件是指套件路徑中有一段名為 `internal` 的套件。核心模組的 `internal` 套件只在核心模組之間共用，
 *   平台、內建規則與範例都不能使用。
 * - 讀的是編譯後的 class 檔，不是 import：Kotlin 推斷出的型別不會出現在 import，但會寫進 class 檔。
 * - 模組自己的 class 檔所在的 `internal` 套件可以使用；其他 MahjongCraft 的 `internal` 套件都算違規。
 */
abstract class VerifyInternalPackageUsageTask : DefaultTask() {
    /** 這個模組正式程式編譯出的 class 目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ConfigurableFileCollection

    /** 執行檢查，有違規時列出使用處與被用到的型別並失敗。 */
    @TaskAction
    fun verifyInternalPackageUsage() {
        val classFiles = classesDirectories.files.filter(File::isDirectory).flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(dir).invariantSeparatorsPath to it }.toList()
        }
        val ownPackages = classFiles.mapTo(mutableSetOf()) { (path, _) -> path.substringBeforeLast('/', "") }
        val violations = classFiles.flatMap { (path, file) ->
            referencedTypes(file.readBytes())
                .filter { type -> isForeignInternalType(type, ownPackages) }
                .sorted()
                .map { path.removeSuffix(".class").replace('/', '.') to it.replace('/', '.') }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Production code uses another module's internal package:\n" +
                    violations.joinToString("\n") { (owner, type) -> "  - $owner: $type" } +
                    "\nUse the module's public or platform API instead.",
            )
        }
    }
}

/**
 * 判斷型別是否在其他模組的 `internal` 套件中。
 *
 * @param type JVM 內部名稱，例如 `com/doublemoon1119/mahjongcraft/logic/table/internal/Foo`。
 * @param ownPackages 這個模組自己的 class 檔所在的套件。
 * @return 是 MahjongCraft 的型別、套件路徑有 `internal` 這一段，而且不是模組自己的套件時為 true。
 */
internal fun isForeignInternalType(type: String, ownPackages: Set<String>): Boolean {
    if (!type.startsWith(MAHJONGCRAFT_PACKAGE_PREFIX)) return false
    val packageName = type.substringBeforeLast('/', "")
    return "internal" in packageName.split('/') && packageName !in ownPackages
}

/**
 * 為核心以外的模組註冊 `verifyInternalPackageUsage`，並串接到 `check`。
 *
 * 核心模組彼此共用 `internal` 套件；測試輔助模組和測試一樣可以使用，因此都不註冊。
 *
 * @param mainClasses 正式程式編譯出的 class 目錄。
 */
internal fun Project.registerInternalPackageUsageCheck(mainClasses: () -> FileCollection) {
    if (isCoreProject(path) || path.startsWith(":testing:") || isRuleTestFixturesModule()) return
    val verify = tasks.register("verifyInternalPackageUsage", VerifyInternalPackageUsageTask::class.java) {
        group = "verification"
        description = "Verifies that production code does not use another module's internal packages."
        classesDirectories.from(provider { mainClasses() })
    }
    tasks.named("check").configure { dependsOn(verify) }
}

private const val MAHJONGCRAFT_PACKAGE_PREFIX = "com/doublemoon1119/mahjongcraft/"
