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

/** 主專案設定成要發布的每個函式庫，由 `verifyPublishedLibraries` 傳入。 */
val libraries: List<PublishedLibrary> = providers.gradleProperty("mahjongcraft.expectedLibraries").orNull.orEmpty()
    .split(",")
    .filter { it.isNotEmpty() }
    .map { coordinates ->
        val (group, name, version) = coordinates.split(":")
        val file = rootDir.resolve("../build/published-libraries/${group.replace('.', '/')}/$name/$version")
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

/**
 * 確認每個函式庫都發布了這個建置測試的全部平台，而且在每個平台上，單獨依賴任何一個函式庫都能取得它與它的依賴。
 *
 * 每個函式庫與它在各平台的發布都要有 POM，各平台的 POM 列出的依賴要與 Gradle 的發布資訊相同。只讀 POM 的工具少拿到依賴時不會有
 * 錯誤，要到使用者編譯或執行時才發現。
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
        val problems = publishedTargets.get().flatMap { (coordinates, targets) -> pomProblems(coordinates, targets) }
        check(problems.isEmpty()) { "The POM files do not match the published libraries:\n${problems.joinToString("\n")}" }
        check(resolved.files.isNotEmpty()) { "No file was resolved for the published libraries" }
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
        val root = if (published(name, "pom") == null) listOf("$name has no POM") else emptyList()
        return root + targets.flatMap { target ->
            val module = "$name-$target"
            val pom = published(module, "pom") ?: return@flatMap listOf("$module has no POM")
            val metadata = published(module, "module") ?: return@flatMap listOf("$module has no Gradle module file")
            val pomScopes = pomDependencies(pom)
            val api = moduleDependencies(metadata, "api")
            val runtime = moduleDependencies(metadata, "runtime")
            listOfNotNull(
                "$module compile dependencies: POM ${pomScopes["compile"].orEmpty()}, Gradle $api".takeIf { pomScopes["compile"].orEmpty() != api },
                "$module runtime dependencies: POM ${pomScopes.values.flatten().toSortedSet()}, Gradle $runtime"
                    .takeIf { pomScopes.values.flatten().toSortedSet() != runtime },
            )
        }
    }

    /**
     * 讀出 POM 的依賴。
     *
     * @param pom POM 檔。
     * @return 依 scope 分組、排序的依賴。
     */
    private fun pomDependencies(pom: File): Map<String, Set<String>> {
        val dependencies = (XmlSlurper().parse(pom).getProperty("dependencies") as GPathResult).children()
        return dependencies.map { it as GPathResult }
            .groupBy({ "${it.getProperty("scope")}" }, { dependency(it.getProperty("groupId"), it.getProperty("artifactId"), it.getProperty("version")) })
            .mapValues { it.value.toSortedSet() }
    }

    /**
     * 讀出 Gradle 發布資訊中一種用途的依賴。
     *
     * @param metadata 副檔名為 module 的檔案。
     * @param usage 用途的結尾，`api` 用於編譯，`runtime` 用於執行。
     * @return 排序的依賴。
     */
    private fun moduleDependencies(metadata: File, usage: String): Set<String> {
        val variants = ((JsonSlurper().parse(metadata) as Map<*, *>)["variants"] as List<*>).map { it as Map<*, *> }
        val variant = variants.single { candidate ->
            val attributes = candidate["attributes"] as Map<*, *>
            attributes["org.gradle.category"] == "library" && "${attributes["org.gradle.usage"]}".endsWith("-$usage")
        }
        return (variant["dependencies"] as List<*>?).orEmpty().map { it as Map<*, *> }
            .map { dependency(it["group"], it["module"], (it["version"] as Map<*, *>)["requires"]) }
            .toSortedSet()
    }

    /**
     * 統一兩種檔案的寫法：POM 直接寫出平台的函式庫名稱，Gradle 的發布資訊只寫不含平台的名稱。
     *
     * @param group 群組。
     * @param name 函式庫名稱。
     * @param version 版本。
     * @return 不含平台的完整名稱。
     */
    private fun dependency(group: Any?, name: Any?, version: Any?): String = "$group:${"$name".removeSuffix("-jvm").removeSuffix("-wasm-js")}:$version"
}

val testedTargets = kotlin.targets.matching { it.platformType != KotlinPlatformType.common }
val checkPublishedLibraries = tasks.register<CheckPublishedLibraries>("checkPublishedLibraries") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Resolves every published library for every target and compares the targets."
    publishedTargets.set(libraries.associate { it.coordinates to it.targets })
    repository.set(rootDir.resolve("../build/published-libraries"))
}
testedTargets.all {
    val target = this
    val main = compilations.getByName("main")
    checkPublishedLibraries.configure {
        testedTargets.add(target.name.replace(Regex("[A-Z]")) { "-${it.value.lowercase()}" })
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
