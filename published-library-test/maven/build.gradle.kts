// 版本由根專案的多平台外掛帶入，兩者是同一個函式庫。
plugins {
    id("org.jetbrains.kotlin.jvm")
}

// 只讀 POM，與 Maven 等不認得 Gradle 發布資訊的工具相同，所以依賴的是 `-jvm` 結尾的 JVM 函式庫。
val bundlePublications = providers.gradleProperty("mahjongcraft.bundlePublications").orNull.orEmpty().split(",").filter { it.isNotEmpty() }
repositories {
    exclusiveContent {
        forRepository {
            maven(rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get())) {
                metadataSources {
                    mavenPom()
                    ignoreGradleMetadataRedirection()
                }
            }
        }
        // 與 settings.gradle.kts 相同：檢查即將上傳的檔案時，其餘的函式庫從 Maven Central 取得。
        filter {
            if (bundlePublications.isEmpty()) includeGroup("com.doublemoon1119.mahjongcraft")
            bundlePublications.map { it.split(":") }.forEach { (group, name, version) -> includeVersion(group, name, version) }
        }
    }
    mavenCentral {
        metadataSources {
            mavenPom()
            ignoreGradleMetadataRedirection()
        }
    }
}

kotlin {
    jvmToolchain(libs.versions.core.java.toolchain.get().toInt())
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
    // 與其他子專案編譯同樣的測試，差別只在取得函式庫的方式。
    sourceSets.named("test") {
        kotlin.srcDirs(
            "../client/src/commonTest/kotlin",
            "../extension/src/commonTest/kotlin",
            "../storage/src/commonTest/kotlin",
        )
        // 多平台專案才有的宣告，這裡由 MavenFileConnections.kt 代替。
        kotlin.exclude("**/FileConnections.kt")
    }
}

dependencies {
    // 只宣告直接使用的函式庫，其餘都必須由 POM 帶出。
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm:${libs.versions.kotlinx.coroutines.get()}")
    testImplementation("org.jetbrains.kotlinx:kotlinx-io-core-jvm:${libs.versions.kotlinx.io.get()}")
    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing-jvm:${libs.versions.extension.api.version.get()}")
    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-flow-client-jvm:${libs.versions.flow.version.get()}")
    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-storage-history-sqlite-jvm:${libs.versions.storage.version.get()}")
}

// 每個函式庫各自只靠 POM 取得一次，別的函式庫才不會剛好補上它漏掉的依賴。
val aloneClasspaths = providers.gradleProperty("mahjongcraft.expectedLibraries").orNull.orEmpty()
    .split(",")
    .filter { it.isNotEmpty() }
    .flatMap { coordinates ->
        val (group, name, version) = coordinates.split(":")
        listOf(configurations.testCompileClasspath, configurations.testRuntimeClasspath).map { classpath ->
            val alone = configurations.create("${classpath.name}-$name") {
                isCanBeConsumed = false
                attributes.addAllLater(classpath.get().attributes)
            }
            dependencies.add(alone.name, "$group:$name-jvm:$version")
            alone
        }
    }

tasks.test {
    useJUnitPlatform()
    // 只為了在執行測試前取得這些檔案；取不到時失敗。
    inputs.files(aloneClasspaths).withPropertyName("aloneClasspaths").withNormalizer(ClasspathNormalizer::class.java)
}
