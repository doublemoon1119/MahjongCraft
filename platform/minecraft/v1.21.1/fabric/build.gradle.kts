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
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeResourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSharedVersionSources
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeTestSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.modrinth
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModPackagingExtension
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.showcase.registerShowcaseClientTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.showcaseClientArguments
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.showcaseSystemProperties

plugins {
    alias(mc.plugins.mahjongcraft.minecraft.loader)
    alias(mc.plugins.fabric.loom)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
}

configure<MinecraftModPackagingExtension> {
    dependencyRequirements.put("minecraft", mc1211.versions.require.fabric.minecraft)
    dependencyRequirements.put("fabricLoader", mc1211.versions.require.fabric.loader)
    dependencyRequirements.put("fabricApi", mc1211.versions.require.fabric.api)
    dependencyRequirements.put("fabricLanguageKotlin", mc1211.versions.require.fabric.language.kotlin)
}

// 提供未重新映射的本體與完整執行依賴，供同版本的其他開發用 mod 啟動。
configurations.create("namedRuntimeElements") {
    isCanBeResolved = false
    isCanBeConsumed = true
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    outgoing.artifact(tasks.named("jar"))
}

repositories {
    // ModMenu 與相容測試模組只發布在 Modrinth 的 Maven 倉庫。
    modrinth()
}

// 開發執行時可選載入的相容測試模組，以 -PmahjongcraftDevMods 選擇；不打包，也不成為模組的依賴。
devMods {
    group("shaders", mc1211.bundles.dev.fabric.iris)
    group("modmenu", mc1211.bundles.dev.fabric.modmenu)
    group("object-info", mc1211.bundles.dev.fabric.jade)
    group("recipes", mc1211.bundles.dev.fabric.jei)
    shaderPack(group = "shaders", pack = mc1211.dev.shader.complementary.reimagined)
}

loom {
    accessWidenerPath = file("src/main/resources/mahjongcraft.accesswidener")

    runs {
        named("client") {
            // 分離 client 與 server 的 log、設定及世界資料，避免同時測試時互相覆寫。
            runDirectory.set(layout.projectDirectory.dir(clientRunDirectory()))
            // -PmahjongcraftAutotest 時，debug 模組在遊戲啟動後自動執行測試並關閉遊戲。
            environmentVars.putAll(autotestClientEnvironment())
            programArguments.addAll(autotestClientArguments())
            systemProperties.putAll(autotestSystemProperties())
            // -PmahjongcraftShowcase 時，debug 模組在遊戲啟動後自動拍攝宣傳截圖並關閉遊戲。
            programArguments.addAll(showcaseClientArguments())
            systemProperties.putAll(showcaseSystemProperties())
        }
        named("server") {
            runDirectory.set(layout.projectDirectory.dir(SERVER_RUN_DIRECTORY))
        }
        // 伺服器自動測試的兩段都有專用的執行設定與執行目錄，只由 autotestServer 任務依序執行。
        // 第一段：開局、打到一半後關機。
        register("autotestServerStart") {
            server()
            generateRunConfig.set(false)
            runDirectory.set(layout.projectDirectory.dir(AUTOTEST_SERVER_RUN_DIRECTORY))
            systemProperties.putAll(autotestServerSystemProperties(AUTOTEST_SERVER_START))
        }
        // 第二段：讀回第一段留下的世界。
        register("autotestServerResume") {
            server()
            generateRunConfig.set(false)
            runDirectory.set(layout.projectDirectory.dir(AUTOTEST_SERVER_RUN_DIRECTORY))
            systemProperties.putAll(autotestServerSystemProperties(AUTOTEST_SERVER_RESUME))
        }
        // 啟動故障測試：存檔執行環境發布之後讓啟動失敗，只由 autotestServerStartupFault 任務執行。
        register("autotestServerStartupFault") {
            server()
            generateRunConfig.set(false)
            runDirectory.set(layout.projectDirectory.dir(AUTOTEST_STARTUP_FAULT_RUN_DIRECTORY))
            systemProperties.putAll(autotestStartupFaultSystemProperties())
        }
        // 升級測試：較舊版本建立地圖、較新版本開啟同一份地圖，只由 autotestUpgradeCreate 與 autotestUpgradeCheck 任務執行。
        register("autotestServerUpgradeCreate") {
            server()
            generateRunConfig.set(false)
            runDirectory.set(layout.projectDirectory.dir(AUTOTEST_UPGRADE_RUN_DIRECTORY))
            systemProperties.putAll(autotestUpgradeSystemProperties(AUTOTEST_UPGRADE_CREATE))
        }
        register("autotestServerUpgradeCheck") {
            server()
            generateRunConfig.set(false)
            runDirectory.set(layout.projectDirectory.dir(AUTOTEST_UPGRADE_RUN_DIRECTORY))
            systemProperties.putAll(autotestUpgradeSystemProperties(AUTOTEST_UPGRADE_CHECK))
        }
    }
}
registerAutotestClientTasks(clientTask = "runClient")
registerShowcaseClientTasks(clientTask = "runClient")
registerAutotestServerTasks(startTask = "runAutotestServerStart", resumeTask = "runAutotestServerResume")
registerAutotestStartupFaultTasks(runTask = "runAutotestServerStartupFault")
registerAutotestUpgradeTasks(createRunTask = "runAutotestServerUpgradeCreate", checkRunTask = "runAutotestServerUpgradeCheck")

// 一起編譯跨版本共用的 platform/minecraft/fabric；這裡只放 1.21.1 的 Fabric 專屬部分，例如網路傳輸與 mod 的設定檔。
includeSharedVersionSources()

// 材質、模型與翻譯放在跨版本、跨載入器共用的 :minecraft_common，與本模組的資源一起打包。
// :minecraft_v1.21.1_mod 與它一起編譯的跨版本共用 platform/minecraft/mod，程式與資源（例如配方）由本模組一起編譯與打包：
// mod 模組自己的 JAR 使用 Mojang 名稱，Fabric 執行時需要 intermediary 名稱，因此不直接依賴它的 JAR，而是把原始碼納入
// 本模組，由 Loom 一起重新映射。
includeResourcesOf(":minecraft_common", "src/jvmMain")
// 內建規則的翻譯、材質、語音與這個版本格式的進度。
includeResourcesOf(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-common", "src/jvmMain")
includeResourcesOf(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-v1.21.1-v26.1.2", "src/jvmMain")
includeResourcesOf(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-v1.21.1-v26.1.2", "src/jvmMain")
includeResourcesOf(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-v1.21.1-v26.1.2", "src/jvmMain")
includeResourcesOf(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-v1.21.1-v26.1.2", "src/jvmMain")
includeResourcesOf(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-v1.21.1-v26.1.2", "src/jvmMain")
includeSourcesOf(":minecraft_v1.21.1_mod")
// 各正式載入器共用的組裝測試；本模組提供自己的伺服器端服務組合。
includeTestSourcesOf(":minecraft_v1.21.1_mod", "src/loaderTest/kotlin")

// mod 模組的 access transformer 給 Forge 與 mod 模組自己編譯用；Fabric 讀自己的 access widener。
tasks.processResources {
    exclude("META-INF/accesstransformer.cfg")
}

dependencies {
    minecraft(mc1211.minecraft)
    mappings(loom.officialMojangMappings())
    modImplementation(mc1211.fabric.loader)
    // Fabric API 與 Fabric Language Kotlin 以支援的最舊版本編譯，開發執行與測試載入最新版本。
    modCompileOnly(mc1211.fabric.api.compile)
    modLocalRuntime(mc1211.fabric.api.dev)
    modCompileOnly(mc1211.fabric.language.kotlin.compile)
    modLocalRuntime(mc1211.fabric.language.kotlin.dev)
    // ModMenu 整合只對 ModMenu 的 API 編譯；玩家有安裝 ModMenu 時才會載入整合的進入點。
    modCompileOnly(mc1211.mod.menu.compile)
    modCompileOnly(mc1211.jade.fabric.compile)
    // 光影的陰影判斷只對 Iris 的 API 編譯；API 不含 Minecraft 的類別，不需要轉換名稱。
    compileOnly(mc1211.iris.compile)
    // 開發專用的 debug 模組只在開發執行時載入；不進入測試、不打包。它自己依賴本體，所以不帶入它的依賴。
    localRuntime(project(path = ":minecraft_v1.21.1_fabric-debug", configuration = "namedElements")) {
        isTransitive = false
    }

    minecraftModLibraries.addTo("implementation")
    // 這些不是 Fabric mod，玩家的遊戲中不會有它們，因此以 Loom 的 include 附帶在 mod JAR 中；Fabric Language Kotlin
    // 已提供的函式庫不附帶，同一個類別才不會在遊戲中出現兩份。
    minecraftModLibraries.addTo("include", excludeRuntimeProvided = true)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":mahjong-ai"))
    testImplementation(project(":mahjong-logic:mahjong-logic-testing"))
    testImplementation(project(":mahjong-flow:mahjong-flow-testing"))
    testImplementation(project(":mahjong-rules:mahjong-rules-testing"))
}
