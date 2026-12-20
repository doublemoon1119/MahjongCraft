package com.doublemoon1119.mahjongcraft.buildlogic.verification

import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.referencedTypes
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * 檢查模組正式程式的套件之間沒有循環相依：A 套件用到 B 套件時，B 套件與它用到的套件都不能再用回 A。
 *
 * - 讀的是編譯後的 class 檔，Kotlin 推斷出的型別也算在內。只看模組自己的套件，其他模組的型別不算。
 * - 同一個功能的開放層級子套件 `internal`、`platform` 與上層套件算同一個套件（見 [featurePackage]），三者之間
 *   互用不算循環；跨功能時照常計算。
 * - [generatedPackages] 列出的產生程式碼套件不計入，例如 SQLDelight 產生的實作套件與它的上層套件互相引用。
 * - 任何循環中的相依都會失敗。
 */
abstract class VerifyPackageCyclesTask : DefaultTask() {
    /** 這個模組正式程式編譯出的 class 目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ConfigurableFileCollection

    /** 不計入檢查的產生程式碼套件，以點分隔；預設沒有。 */
    @get:Input
    abstract val generatedPackages: SetProperty<String>

    /** 失敗訊息使用的專案路徑。 */
    @get:Input
    abstract val projectPath: Property<String>

    /** 執行檢查，有循環相依時失敗。 */
    @TaskAction
    fun verifyPackageCycles() {
        val classFiles = classesDirectories.files.filter(File::isDirectory).flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(dir).invariantSeparatorsPath to it }.toList()
        }
        val skipped = generatedPackages.get().mapTo(mutableSetOf()) { it.replace('.', '/') }
        val classes = classFiles.associate { (path, file) -> path to referencedTypes(file.readBytes()) }
        val dependencies = ownPackageDependencies(classes, skipped)
        val cyclic = cyclicPackageEdges(dependencies).mapTo(sortedSetOf()) { (from, to) -> packageEdge(from, to) }
        if (cyclic.isEmpty()) return
        val path = projectPath.get()
        throw GradleException(
            buildString {
                appendLine("Package dependencies that form a cycle in $path:")
                cyclic.forEach { appendLine("  $it") }
                appendLine("Move the shared types to a lower package or invert the dependency so the packages stop using each other.")
            },
        )
    }
}

/**
 * 整理模組自己的套件之間的直接相依。
 *
 * @param classes 每個 class 檔的相對路徑（JVM 內部名稱加 `.class`）與它引用的型別。
 * @param generatedPackages 不計入的產生程式碼套件，JVM 內部名稱；只排除完全相同的套件，子套件照常計算。
 * @return 每個功能套件直接用到的其他功能套件；只算 [classes] 裡出現、且不在 [generatedPackages] 的套件。
 */
internal fun ownPackageDependencies(
    classes: Map<String, Collection<String>>,
    generatedPackages: Set<String> = emptySet(),
): Map<String, Set<String>> {
    val counted = classes.filterKeys { it.substringBeforeLast('/', "") !in generatedPackages }
    val ownPackages = counted.keys.mapTo(mutableSetOf()) { it.substringBeforeLast('/', "") }
    val dependencies = mutableMapOf<String, MutableSet<String>>()
    counted.forEach { (path, types) ->
        val from = featurePackage(path.substringBeforeLast('/', ""))
        types.forEach { type ->
            val target = type.substringBeforeLast('/', "")
            val to = featurePackage(target)
            if (to != from && target in ownPackages) dependencies.getOrPut(from) { mutableSetOf() } += to
        }
    }
    return dependencies
}

/**
 * 把開放層級子套件併回它所屬的功能套件：結尾是 `internal` 或 `platform` 的套件視為上層套件。
 *
 * @param packageName JVM 內部名稱的套件，以 `/` 分隔。
 * @return 功能套件；不是開放層級子套件時原樣傳回。
 */
internal fun featurePackage(packageName: String): String {
    val last = packageName.substringAfterLast('/')
    return if (last in ACCESS_TIER_PACKAGES && '/' in packageName) packageName.substringBeforeLast('/') else packageName
}

/** 表示開放層級的子套件名稱。 */
private val ACCESS_TIER_PACKAGES = setOf("internal", "platform")

/**
 * 找出落在循環中的套件相依：兩端在同一個強連通群（彼此可以互相走到）裡的相依。
 *
 * @param dependencies 每個套件直接用到的套件。
 * @return 屬於某個循環的相依，以（來源，目標）表示。
 */
internal fun cyclicPackageEdges(dependencies: Map<String, Set<String>>): Set<Pair<String, String>> {
    val components = stronglyConnectedComponents(dependencies)
    return dependencies.flatMapTo(mutableSetOf()) { (from, targets) ->
        targets.filter { to -> components[from] != null && components[from] == components[to] }.map { to -> from to to }
    }
}

/**
 * 以 Tarjan 演算法替有循環的套件標上所屬的強連通群編號。單獨一個套件、沒有自我循環的群不標。
 *
 * @param dependencies 每個套件直接用到的套件。
 * @return 套件到群編號的對應，只含大小至少 2 的群。
 */
private fun stronglyConnectedComponents(dependencies: Map<String, Set<String>>): Map<String, Int> {
    val index = mutableMapOf<String, Int>()
    val low = mutableMapOf<String, Int>()
    val stack = ArrayDeque<String>()
    val onStack = mutableSetOf<String>()
    val result = mutableMapOf<String, Int>()
    var next = 0
    var componentId = 0
    fun visit(node: String) {
        index[node] = next
        low[node] = next
        next++
        stack.addLast(node)
        onStack += node
        dependencies[node].orEmpty().forEach { target ->
            if (target !in index) {
                visit(target)
                low[node] = minOf(low.getValue(node), low.getValue(target))
            } else if (target in onStack) {
                low[node] = minOf(low.getValue(node), index.getValue(target))
            }
        }
        if (low[node] == index[node]) {
            val members = mutableListOf<String>()
            do {
                val member = stack.removeLast()
                onStack -= member
                members += member
            } while (member != node)
            if (members.size > 1) {
                members.forEach { result[it] = componentId }
                componentId++
            }
        }
    }
    (dependencies.keys + dependencies.values.flatten()).sorted().forEach { if (it !in index) visit(it) }
    return result
}

/**
 * 失敗訊息使用的相依寫法。
 *
 * @param from 來源套件的 JVM 內部名稱。
 * @param to 目標套件的 JVM 內部名稱。
 * @return `來源套件 -> 目標套件`，套件以點分隔。
 */
internal fun packageEdge(from: String, to: String): String = "${from.replace('/', '.')} -> ${to.replace('/', '.')}"

/**
 * 為模組註冊 `verifyPackageCycles`，並串接到 `check`。
 *
 * @param mainClasses 正式程式編譯出的 class 目錄。
 */
internal fun Project.registerPackageCycleCheck(mainClasses: () -> FileCollection) {
    val projectPathValue = path
    val verify = tasks.register("verifyPackageCycles", VerifyPackageCyclesTask::class.java) {
        group = "verification"
        description = "Verifies that the module's packages do not depend on each other in a cycle."
        classesDirectories.from(provider { mainClasses() })
        projectPath.set(projectPathValue)
        generatedPackages.convention(emptySet())
    }
    tasks.named("check").configure { dependsOn(verify) }
}
