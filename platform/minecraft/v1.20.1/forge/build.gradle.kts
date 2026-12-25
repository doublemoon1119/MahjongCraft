import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_SERVER_RESUME
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_SERVER_RUN_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_SERVER_START
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_STARTUP_FAULT_RUN_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_UPGRADE_CHECK
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_UPGRADE_CREATE
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.AUTOTEST_UPGRADE_RUN_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.SERVER_RUN_DIRECTORY
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestClientTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestServerTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestStartupFaultTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestUpgradeTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestClientArguments
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestClientEnvironment
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestServerSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestStartupFaultSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestUpgradeSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.clientRunDirectory
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.hideForgeDeprecationsOfVanillaApis
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeResourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSharedLoaderSources
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeTestSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.kotlinForForge
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.minecraftModAccessTransformer
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.modrinth
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModLibraryKind
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModPackagingExtension
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.StripModuleInfo
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.UnpackLibraryJars
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.VerifyEmbeddedLibrariesTask
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.VerifyNoSplitPackagesTask
import net.neoforged.moddevgradle.tasks.JarJar
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.mahjongcraft.minecraft.loader)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.moddev.legacyforge)
    alias(libs.plugins.koin.compiler)
}

/** Forge 專用 mixin 的設定檔名稱。 */
val forgeMixinConfig = "mahjongcraft.forge.mixins.json"

/** 與 Fabric 共用、放在 :minecraft_v1.20.1_mod 的 mixin 的設定檔名稱。 */
val sharedMixinConfig = "mahjongcraft.mixins.json"

configure<MinecraftModPackagingExtension> {
    dependencyRequirements.put("minecraft", mc1201.versions.require.forge.minecraft)
    dependencyRequirements.put("forge", mc1201.versions.require.forge.loader)
    dependencyRequirements.put("kotlinForForge", mc1201.versions.require.forge.kotlinforforge)
}

repositories {
    // Kotlin for Forge 只發布在作者自己的 Maven 倉庫。
    kotlinForForge()
    // Oculus 與 Embeddium 只發布在 Modrinth 的 Maven 倉庫。
    modrinth()
}

// 材質、模型與翻譯放在跨版本、跨載入器共用的 :minecraft_common，與本模組的資源一起打包。
// :minecraft_v1.20.1_mod 與它一起編譯的跨版本共用 platform/minecraft/mod，程式與資源由本模組一起編譯與打包：mod 模組自己
// 的 JAR 使用 Mojang 名稱，因此不直接依賴它的 JAR，而是把原始碼納入本模組，由 ModDevGradle 一起轉成 Forge 執行時的名稱。
includeResourcesOf(":minecraft_common", "src/jvmMain")
// 內建規則的翻譯、材質、語音與這個版本格式的進度。
includeResourcesOf(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-v1.20.1", "src/jvmMain")
includeResourcesOf(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-v1.20.1", "src/jvmMain")
includeResourcesOf(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-v1.20.1", "src/jvmMain")
includeResourcesOf(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-v1.20.1", "src/jvmMain")
includeResourcesOf(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-v1.20.1", "src/jvmMain")
includeSourcesOf(":minecraft_v1.20.1_mod")
// Forge 與 NeoForge 共用、Fabric 用不到的程式與測試，例如與車萬女僕的整合。
includeSharedLoaderSources("forge-neoforge")

// 測試確認發布說明中的最低版本與程式一致。
tasks.processTestResources {
    from(rootProject.file("platform/minecraft/stores.json"))
}

// 各正式載入器共用的組裝測試；本模組提供自己的伺服器端服務組合。
includeTestSourcesOf(":minecraft_v1.20.1_mod", "src/loaderTest/kotlin")

// 與 Fabric 共用的程式只能用原版寫法，不顯示 Forge 對原版寫法的過時警告。
hideForgeDeprecationsOfVanillaApis()

legacyForge {
    version = mc1201.versions.forge.get()
    // 與 :minecraft_v1.20.1_mod 共用同一份 access transformer；它也隨 mod 模組的資源一起打包，Forge 執行時讀同一份。
    accessTransformers.from(minecraftModAccessTransformer())
    validateAccessTransformers = true
    runs {
        create("client") {
            client()
            gameDirectory.set(layout.projectDirectory.dir(clientRunDirectory()))
            // -PmahjongcraftAutotest 時，debug 模組在遊戲啟動後自動執行測試並關閉遊戲。
            autotestSystemProperties().forEach { (name, value) -> systemProperty(name, value) }
            autotestClientEnvironment().forEach { (name, value) -> environment(name, value) }
            autotestClientArguments().forEach(::programArgument)
        }
        create("server") {
            server()
            gameDirectory.set(layout.projectDirectory.dir(SERVER_RUN_DIRECTORY))
            programArgument("--nogui")
        }
        // 伺服器自動測試的兩段都有專用的執行設定與執行目錄，只由 autotestServer 任務依序執行。
        // 第一段：開局、打到一半後關機。
        create("autotestServerStart") {
            server()
            disableIdeRun()
            gameDirectory.set(layout.projectDirectory.dir(AUTOTEST_SERVER_RUN_DIRECTORY))
            autotestServerSystemProperties(AUTOTEST_SERVER_START).forEach { (name, value) -> systemProperty(name, value) }
            programArgument("--nogui")
        }
        // 第二段：讀回第一段留下的世界。
        create("autotestServerResume") {
            server()
            disableIdeRun()
            gameDirectory.set(layout.projectDirectory.dir(AUTOTEST_SERVER_RUN_DIRECTORY))
            autotestServerSystemProperties(AUTOTEST_SERVER_RESUME).forEach { (name, value) -> systemProperty(name, value) }
            programArgument("--nogui")
        }
        // 啟動故障測試：存檔執行環境發布之後讓啟動失敗，只由 autotestServerStartupFault 任務執行。
        create("autotestServerStartupFault") {
            server()
            disableIdeRun()
            gameDirectory.set(layout.projectDirectory.dir(AUTOTEST_STARTUP_FAULT_RUN_DIRECTORY))
            autotestStartupFaultSystemProperties().forEach { (name, value) -> systemProperty(name, value) }
            programArgument("--nogui")
        }
        // 升級測試：較舊版本建立地圖、較新版本開啟同一份地圖，只由 autotestUpgradeCreate 與 autotestUpgradeCheck 任務執行。
        create("autotestServerUpgradeCreate") {
            server()
            disableIdeRun()
            gameDirectory.set(layout.projectDirectory.dir(AUTOTEST_UPGRADE_RUN_DIRECTORY))
            autotestUpgradeSystemProperties(AUTOTEST_UPGRADE_CREATE).forEach { (name, value) -> systemProperty(name, value) }
            programArgument("--nogui")
        }
        create("autotestServerUpgradeCheck") {
            server()
            disableIdeRun()
            gameDirectory.set(layout.projectDirectory.dir(AUTOTEST_UPGRADE_RUN_DIRECTORY))
            autotestUpgradeSystemProperties(AUTOTEST_UPGRADE_CHECK).forEach { (name, value) -> systemProperty(name, value) }
            programArgument("--nogui")
        }
    }
}
// 開發執行時可選載入的相容測試模組，以 -PmahjongcraftDevMods 選擇；不打包，也不成為模組的依賴。
// 光影包要放進用戶端的執行目錄，因此在執行設定建立之後宣告。
devMods {
    // Oculus 與它需要的 Embeddium，測試光影。
    group("shaders", mc1201.bundles.dev.forge.oculus)
    // Forge 內建的模組清單就有設定按鈕，不需要另外的模組；宣告這個組合，讓同時選擇 Fabric 時同一個開關也能使用。
    group("modmenu")
    group("object-info", mc1201.bundles.dev.forge.jade)
    group("maids", mc1201.bundles.dev.forge.touhou.little.maid)
    group("recipes", mc1201.bundles.dev.forge.jei)
    shaderPack(group = "shaders", pack = mc1201.dev.shader.complementary.reimagined, settings = "config/oculus.properties")
}

registerAutotestClientTasks(clientTask = "runClient")
registerAutotestServerTasks(startTask = "runAutotestServerStart", resumeTask = "runAutotestServerResume")
registerAutotestStartupFaultTasks(runTask = "runAutotestServerStartupFault")
registerAutotestUpgradeTasks(createRunTask = "runAutotestServerUpgradeCreate", checkRunTask = "runAutotestServerUpgradeCheck")

dependencies {
    modImplementation(mc1201.kotlinforforge)
    // ModDevGradle 不帶入 mod 依賴自己的依賴；Kotlin for Forge 給 mod 用的 API（例如本 mod 的事件匯流排）在 kfflib 中，
    // 執行時由上面的 Kotlin for Forge 本體提供。
    modCompileOnly(mc1201.kotlinforforge.lib)
    // 共用原始碼直接使用 kotlinx.coroutines；遊戲中由 Kotlin for Forge 提供，所以只用於編譯，也不附帶。單元測試不經過
    // Kotlin for Forge，自己帶入。
    compileOnly(libs.kotlinx.coroutines)
    testImplementation(libs.kotlinx.coroutines)
    testImplementation(kotlin("test"))

    minecraftModLibraries.addTo("implementation")
    // 光影的陰影判斷只對 Oculus 的 API 編譯；API 不含 Minecraft 的類別，不需要轉換名稱。
    compileOnly(mc1201.oculus.compile)
    modCompileOnly(mc1201.jade.forge.compile)
    modCompileOnly(mc1201.touhou.little.maid.forge.compile)
    // 產生 Forge 執行時名稱用的 mixin refmap。
    annotationProcessor(variantOf(mc1201.mixin) { classifier("processor") })
    // 共用的 mixin 使用 MixinExtras；Forge 1.20.1 沒有附帶，開發執行由這個依賴提供，正式 JAR 以 jar-in-jar 附帶。
    compileOnly(mc1201.mixinextras.common)
    annotationProcessor(mc1201.mixinextras.common)
    implementation(mc1201.mixinextras.forge)
}

// 正式 JAR 以 jar-in-jar 附帶函式庫；Kotlin for Forge 已提供的函式庫不附帶。
dependencies {
    minecraftModLibraries.addTo("jarJar", kinds = setOf(MinecraftModLibraryKind.PROJECTS), excludeRuntimeProvided = true)
}

// 附帶的外部函式庫去掉 Java 模組設定：例如 kotlinx-datetime 的設定要求名為 kotlin.stdlib 的模組，Kotlin for Forge 並非以這個
// 名稱提供 Kotlin，Forge 會拒絕啟動。Maven 座標不變，jar-in-jar 仍能與其他 mod 協調版本。
// 本專案的模組沒有模組設定，留在 jarJar 不經轉換：經過轉換的專案模組會失去對其 JAR 建置工作的依賴。
val artifactType = Attribute.of("artifactType", String::class.java)
dependencies {
    attributesSchema { attribute(StripModuleInfo.MODULE_INFO_STRIPPED) }
    artifactTypes.getByName("jar").attributes.attribute(StripModuleInfo.MODULE_INFO_STRIPPED, false)
    registerTransform(StripModuleInfo::class) {
        from.attribute(StripModuleInfo.MODULE_INFO_STRIPPED, false).attribute(artifactType, "jar")
        to.attribute(StripModuleInfo.MODULE_INFO_STRIPPED, true).attribute(artifactType, "jar")
    }
}
val jarJarExternalLibraries = configurations.create("jarJarExternalLibraries") {
    // 與 jarJar 相同：只附帶直接宣告的函式庫。
    isTransitive = false
    isCanBeConsumed = false
    attributes.addAllLater(configurations.getByName("jarJar").attributes)
    attributes.attribute(StripModuleInfo.MODULE_INFO_STRIPPED, true)
}
dependencies {
    minecraftModLibraries.addTo(jarJarExternalLibraries.name, kinds = setOf(MinecraftModLibraryKind.EXTERNAL), excludeRuntimeProvided = true)
    jarJarExternalLibraries(mc1201.mixinextras.forge)
}
tasks.named<JarJar>("jarJar") {
    configuration(jarJarExternalLibraries)
}

mixin {
    add(sourceSets.main.get(), "mahjongcraft.refmap.json")
    config(forgeMixinConfig)
    config(sharedMixinConfig)
    // debug 模組的 mixin（自動測試的用戶端與伺服器主迴圈刻速）；只有開發執行會載入 debug 模組，正式 JAR 的 MixinConfigs 不含它。
    config("mahjongcraft.debug.mixins.json")
    config("mahjongcraft.debug.server.mixins.json")
}

tasks.jar {
    // Koin 編譯外掛產生的 hints 只在編譯期使用；minecraft_common 的 JAR 也有這個套件，Forge 不允許兩個 JAR 有同名套件。
    exclude("org/koin/plugin/hints/**")
    // ModDevGradle 不會寫入這個屬性；正式環境的 Forge 只從這裡找到 mixin 設定。
    manifest.attributes("MixinConfigs" to listOf(forgeMixinConfig, sharedMixinConfig).joinToString(","))
}

val verifyNoSplitPackages = tasks.register<VerifyNoSplitPackagesTask>("verifyNoSplitPackages") {
    group = "verification"
    description = "Verifies that the mod JAR and its embedded JARs share no package."
    modJar.fileProvider(tasks.named("reobfJar").map { it.outputs.files.singleFile })
}
tasks.check {
    dependsOn(verifyNoSplitPackages)
}

// 開發執行時 Forge 只把 mod 的輸出載入到能看見 Kotlin for Forge 的模組層，放在啟動 classpath 的函式庫看不到 Kotlin；
// 因此把函式庫解開放進只供開發執行的 source set，與本體同屬一個 mod。正式 JAR 不含這些檔案。
val devLibraries = configurations.create("devLibraries") {
    isCanBeConsumed = false
    // Koin 的多平台依賴資料列出 stately，但 Koin 的 JVM 類別沒有使用它，執行時不需要。
    exclude(group = "co.touchlab")
}
dependencies {
    minecraftModLibraries.addTo(devLibraries.name, excludeRuntimeProvided = true)
}
val unpackLibraryJars = objects.newInstance<UnpackLibraryJars>()

/** 開發執行時不從函式庫解開的檔案：合併過的語系檔與聲音清單。 */
val mergedResourcePatterns = listOf("assets/*/lang/*.json", "assets/*/sounds.json")
val unpackDevLibraries = tasks.register<Sync>("unpackDevLibraries") {
    from(devLibraries.elements.map(unpackLibraryJars)) {
        exclude("module-info.class", "META-INF/versions/*/module-info.class", "META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.RSA")
        // 語系檔與聲音清單已由 includeResourcesOf 合併進本體的資源；函式庫各自的同名檔案只含一部分，留著會蓋掉合併結果。
        exclude(mergedResourcePatterns)
    }
    // 子設定的排除規則不算這個任務的輸入；明確登記，規則改變時重新解開。
    inputs.property("mergedResourcePatterns", mergedResourcePatterns)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    into(layout.buildDirectory.dir("devLibraries"))
}
val devLibrariesSourceSet = sourceSets.create("devLibraries") {
    output.dir(mapOf("builtBy" to unpackDevLibraries), layout.buildDirectory.dir("devLibraries"))
}
// 開發專用的 debug 工具只在開發執行時以它自己的輸出載入，不進入測試也不打包；本體的程式從不參照 debug 類別。
evaluationDependsOn(":minecraft_v1.20.1_forge-debug")
val debugSourceSets = project(":minecraft_v1.20.1_forge-debug").extensions.getByType<SourceSetContainer>()
legacyForge {
    mods {
        create("mahjongcraft") {
            sourceSet(sourceSets.main.get())
            sourceSet(devLibrariesSourceSet)
        }
        // debug 模組整理過的輸出，不含與本體同名的套件。
        create("mahjongcraft_debug") {
            sourceSet(debugSourceSets.getByName("devMod"))
        }
    }
    // 單元測試只測不需要啟動遊戲的程式；測試也要對 Minecraft 與 Forge 的類別編譯。
    addModdingDependenciesTo(sourceSets.test.get())
}

// 開發執行解析出的函式庫就是執行時需要的全部函式庫；正式 JAR 必須以相同版本附帶每一個。
val verifyEmbeddedLibraries = tasks.register<VerifyEmbeddedLibrariesTask>("verifyEmbeddedLibraries") {
    group = "verification"
    description = "Verifies that the mod JAR embeds every external library it needs at run time."
    modJar.fileProvider(tasks.named("reobfJar").map { it.outputs.files.singleFile })
    requiredLibraries.set(
        devLibraries.incoming.artifacts.resolvedArtifacts.map { artifacts ->
            artifacts.mapNotNull { (it.id.componentIdentifier as? ModuleComponentIdentifier)?.let { id -> "${id.group}:${id.module}:${id.version}" } }.toSet()
        },
    )
}
tasks.check {
    dependsOn(verifyEmbeddedLibraries)
}
