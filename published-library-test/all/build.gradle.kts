import groovy.json.JsonSlurper
import groovy.xml.XmlSlurper
import groovy.xml.slurpersupport.GPathResult
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

/**
 * 一個發布的函式庫。
 *
 * @property coordinates 不含平台的完整名稱，例如 `com.doublemoon1119.mahjongcraft:mahjong-logic:0.1.0`。
 * @property targets 發布的平台，以模組名稱的結尾表示，例如 `jvm`、`wasm-js`。
 */
class PublishedLibrary(val coordinates: String, val targets: Set<String>)

/**
 * 決定要發布的全部函式庫。
 *
 * 發布到 Maven Central 之後不能收回，所以多出或少了函式庫都要在這裡改過才會通過。
 */
val expectedNames = setOf(
    "mahjong-ai",
    "mahjong-extension-api",
    "mahjong-extension-testing",
    "mahjong-flow-client",
    "mahjong-flow-common",
    "mahjong-flow-server",
    "mahjong-flow-server-api",
    "mahjong-format-persistence",
    "mahjong-format-protocol",
    "mahjong-logic",
    "mahjong-storage-history-sqlite",
)

/** 存放發布結果的 Maven repository。 */
val libraryRepository: File = rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get())

/** 主專案設定成要發布的每個函式庫，由 `verifyPublishedLibraries` 傳入。 */
val libraries: List<PublishedLibrary> = providers.gradleProperty("mahjongcraft.expectedLibraries").orNull.orEmpty()
    .split(",")
    .filter { it.isNotEmpty() }
    .map { coordinates ->
        val (group, name, version) = coordinates.split(":")
        val file = libraryRepository.resolve("${group.replace('.', '/')}/$name/$version")
            .listFiles { file -> file.extension == "module" }
            ?.singleOrNull()
            ?: error("$coordinates was not published")
        val module = JsonSlurper().parse(file) as Map<*, *>
        val targets = (module["variants"] as List<*>)
            .mapNotNull { variant -> ((variant as Map<*, *>)["available-at"] as Map<*, *>?)?.get("module") as String? }
            .map { it.removePrefix("$name-") }
            .toSet()
        PublishedLibrary(coordinates, targets)
    }

/** 主專案設定成要發布的函式庫名稱。 */
val publishedNames = libraries.map { it.coordinates.split(":")[1] }.toSet()
check(libraries.isEmpty() || publishedNames == expectedNames) {
    "The main build publishes a different set of libraries than expectedNames: " +
        "not expected ${(publishedNames - expectedNames).sorted()}, not published ${(expectedNames - publishedNames).sorted()}"
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            libraries.forEach { implementation(it.coordinates) }
        }
    }
}

/** 從依賴的解析結果找出每個多平台函式庫在一個平台上實際使用的發布。 */
object SelectedPublications {
    /**
     * 走過全部依賴，列出由另一份發布提供檔案的函式庫。
     *
     * @param root 解析結果的起點。
     * @return 以 `group:name` 索引，內容是該平台的發布，例如 `kotlinx-coroutines-core` 對應 `kotlinx-coroutines-core-jvm`。
     */
    fun of(root: ResolvedComponentResult): Map<String, String> {
        val visited = mutableSetOf<ResolvedComponentResult>()
        val waiting = ArrayDeque(listOf(root))
        val selected = sortedMapOf<String, String>()
        while (waiting.isNotEmpty()) {
            val component = waiting.removeFirst()
            if (!visited.add(component)) continue
            component.variants.forEach { variant ->
                val provider = variant.externalVariant.orElse(null)?.owner as? ModuleComponentIdentifier ?: return@forEach
                val requested = component.moduleVersion ?: return@forEach
                selected["${requested.group}:${requested.name}"] = "${provider.group}:${provider.module}"
            }
            component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { waiting += it.selected }
        }
        return selected
    }
}

/**
 * 確認每個函式庫都發布了這個建置測試的全部平台，而且在每個平台上，單獨依賴任何一個函式庫都能取得它與它的依賴。
 *
 * 發布的位置只能有這些函式庫與它們在各平台的發布，每一份都要有 POM。各平台的 POM 列出的依賴與用途要和 Gradle 的發布資訊相同，而且
 * 指向同一個平台的發布。只讀 POM 的工具少拿到依賴時不會有錯誤，要到使用者編譯或執行時才發現。
 *
 * 主專案新增平台後，這個建置的平台清單沒有跟著增加時失敗。
 */
abstract class CheckPublishedLibraries : DefaultTask() {
    /** 這個建置測試的平台。 */
    @get:Input
    abstract val testedTargets: SetProperty<String>

    /** 各函式庫發布的平台，以完整名稱索引。 */
    @get:Input
    abstract val publishedTargets: MapProperty<String, Set<String>>

    /** 每個平台上，一起依賴全部函式庫，以及分別只依賴一個函式庫時，編譯與執行取得的檔案。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val resolved: ConfigurableFileCollection

    /** 各平台上，多平台函式庫實際使用的發布，見 [SelectedPublications]。 */
    @get:Input
    abstract val selectedPublications: MapProperty<String, Map<String, String>>

    /** 存放發布結果的資料夾。 */
    @get:Internal
    abstract val repository: DirectoryProperty

    /** 比對平台與 POM，並取得每個平台的檔案。 */
    @TaskAction
    fun check() {
        check(publishedTargets.get().isNotEmpty()) { "No library to check; run verifyPublishedLibraries in the main build" }
        val different = publishedTargets.get().filterValues { it != testedTargets.get() }
        check(different.isEmpty()) {
            "The libraries are tested on ${testedTargets.get().sorted()}, but these are published for other targets: $different"
        }
        val expected = publishedTargets.get().flatMap { (coordinates, targets) ->
            val (group, name, version) = coordinates.split(":")
            (listOf(name) + targets.map { "$name-$it" }).map { "$group:$it:$version" }
        }.toSortedSet()
        val published = publishedCoordinates()
        check(published == expected) {
            "The repository holds other publications than expected: not expected ${published - expected}, missing ${expected - published}"
        }
        val problems = publishedTargets.get().flatMap { (coordinates, targets) -> pomProblems(coordinates, targets) }
        check(problems.isEmpty()) { "The POM files do not match the published libraries:\n${problems.joinToString("\n")}" }
        check(resolved.files.isNotEmpty()) { "No file was resolved for the published libraries" }
    }

    /** 列出發布位置中全部的發布，依 POM 所在的資料夾判斷。 */
    private fun publishedCoordinates(): Set<String> {
        val root = repository.get().asFile
        return root.walk().filter { it.extension == "pom" }.map { pom ->
            val version = pom.parentFile
            val module = version.parentFile
            "${module.parentFile.relativeTo(root).invariantSeparatorsPath.replace('/', '.')}:${module.name}:${version.name}"
        }.toSortedSet()
    }

    /**
     * 找出一個函式庫的 POM 缺少或與 Gradle 發布資訊不同的地方。
     *
     * @param coordinates 不含平台的完整名稱。
     * @param targets 發布的平台。
     * @return 每個問題的說明；沒有問題時為空。
     */
    private fun pomProblems(coordinates: String, targets: Set<String>): List<String> {
        val (group, name, version) = coordinates.split(":")
        fun published(module: String, extension: String): File? = repository.get().asFile
            .resolve("${group.replace('.', '/')}/$module/$version")
            .listFiles { file -> file.extension == extension }
            ?.singleOrNull()
        return targets.flatMap { target ->
            val module = "$name-$target"
            val pom = published(module, "pom") ?: return@flatMap listOf("$module has no POM")
            val metadata = published(module, "module") ?: return@flatMap listOf("$module has no Gradle module file")
            val pomScopes = pomDependencies(pom)
            val selected = selectedPublications.get().getValue(target)
            val api = moduleDependencies(metadata, "api", selected)
            // POM 的 runtime 只列編譯時用不到的依賴，Gradle 的則是執行時的全部依賴。
            val runtimeOnly = moduleDependencies(metadata, "runtime", selected) - api
            val expectedScopes = mapOf("compile" to api, "runtime" to runtimeOnly).filterValues { it.isNotEmpty() }
            listOfNotNull("$module: POM $pomScopes, Gradle $expectedScopes".takeIf { pomScopes != expectedScopes })
        }
    }

    /**
     * 讀出 POM 的依賴。
     *
     * @param pom POM 檔。
     * @return 依 scope 分組、排序的依賴。沒有寫 scope 的是 compile。
     */
    private fun pomDependencies(pom: File): Map<String, Set<String>> {
        val dependencies = (XmlSlurper().parse(pom).getProperty("dependencies") as GPathResult).children()
        return dependencies.map { it as GPathResult }
            .groupBy(
                keySelector = { "${it.getProperty("scope")}".ifEmpty { "compile" } },
                valueTransform = { "${it.getProperty("groupId")}:${it.getProperty("artifactId")}:${it.getProperty("version")}" },
            )
            .mapValues { it.value.toSortedSet() }
    }

    /**
     * 讀出 Gradle 發布資訊中一種用途的依賴。
     *
     * @param metadata 副檔名為 module 的檔案。
     * @param usage 用途的結尾，`api` 用於編譯，`runtime` 用於執行。
     * @param selected 多平台函式庫在這個平台實際使用的發布。發布資訊只寫不含平台的名稱，POM 則直接寫出平台的發布。
     * @return 排序的依賴。
     */
    private fun moduleDependencies(metadata: File, usage: String, selected: Map<String, String>): Set<String> {
        val variants = ((JsonSlurper().parse(metadata) as Map<*, *>)["variants"] as List<*>).map { it as Map<*, *> }
        val variant = variants.single { candidate ->
            val attributes = candidate["attributes"] as Map<*, *>
            attributes["org.gradle.category"] == "library" && "${attributes["org.gradle.usage"]}".endsWith("-$usage")
        }
        return (variant["dependencies"] as List<*>?).orEmpty().map { it as Map<*, *> }
            .map { dependency ->
                val requested = "${dependency["group"]}:${dependency["module"]}"
                "${selected[requested] ?: requested}:${(dependency["version"] as Map<*, *>)["requires"]}"
            }
            .toSortedSet()
    }
}

val testedTargets = kotlin.targets.matching { it.platformType != KotlinPlatformType.common }
val checkPublishedLibraries = tasks.register<CheckPublishedLibraries>("checkPublishedLibraries") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Resolves every published library for every target and compares the targets."
    publishedTargets.set(libraries.associate { it.coordinates to it.targets })
    repository.set(libraryRepository)
}
testedTargets.all {
    val target = this
    val main = compilations.getByName("main")
    val targetName = target.name.replace(Regex("[A-Z]")) { "-${it.value.lowercase()}" }
    checkPublishedLibraries.configure {
        testedTargets.add(targetName)
        selectedPublications.put(
            targetName,
            configurations.getByName(checkNotNull(main.runtimeDependencyConfigurationName)).incoming.resolutionResult.rootComponent.map(SelectedPublications::of),
        )
        resolved.from(main.compileDependencyFiles, main.runtimeDependencyFiles)
    }
    // 每個函式庫各用一個只有它的設定取得，別的函式庫才不會剛好補上它漏掉的依賴。
    listOfNotNull(main.compileDependencyConfigurationName, main.runtimeDependencyConfigurationName).forEach { classpath ->
        val classpathAttributes = configurations.getByName(classpath).attributes
        libraries.forEach { library ->
            val alone = configurations.create("$classpath-${library.coordinates.split(":")[1]}") {
                isCanBeConsumed = false
                attributes.addAllLater(classpathAttributes)
            }
            dependencies.add(alone.name, library.coordinates)
            checkPublishedLibraries.configure { resolved.from(alone) }
        }
    }
}
tasks.named("check") { dependsOn(checkPublishedLibraries) }
