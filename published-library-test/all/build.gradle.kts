import groovy.json.JsonSlurper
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

/** 主專案應該發布的每個函式庫，由 `verifyPublishedLibraries` 傳入，因此新增的函式庫不必另外登記。 */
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

kotlin {
    sourceSets {
        commonMain.dependencies {
            libraries.forEach { implementation(it.coordinates) }
        }
    }
}

/**
 * 確認每個函式庫都發布了這個建置測試的全部平台，而且每個平台都能取得全部函式庫與它們的依賴。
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

    /** 每個平台編譯與執行時取得的檔案。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val resolved: ConfigurableFileCollection

    /** 比對平台，並取得每個平台的檔案。 */
    @TaskAction
    fun check() {
        check(publishedTargets.get().isNotEmpty()) { "No library to check; run verifyPublishedLibraries in the main build" }
        val different = publishedTargets.get().filterValues { it != testedTargets.get() }
        check(different.isEmpty()) {
            "The libraries are tested on ${testedTargets.get().sorted()}, but these are published for other targets: $different"
        }
        check(resolved.files.isNotEmpty()) { "No file was resolved for the published libraries" }
    }
}

val testedTargets = kotlin.targets.matching { it.platformType != KotlinPlatformType.common }
val checkPublishedLibraries = tasks.register<CheckPublishedLibraries>("checkPublishedLibraries") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Resolves every published library for every target and compares the targets."
    publishedTargets.set(libraries.associate { it.coordinates to it.targets })
}
testedTargets.all {
    val target = this
    val main = compilations.getByName("main")
    checkPublishedLibraries.configure {
        testedTargets.add(target.name.replace(Regex("[A-Z]")) { "-${it.value.lowercase()}" })
        resolved.from(main.compileDependencyFiles, main.runtimeDependencyFiles)
    }
}
tasks.named("check") { dependsOn(checkPublishedLibraries) }
