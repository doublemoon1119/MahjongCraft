pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        // Fabric Loom 外掛只發布在 Fabric 官方 Maven，不在 Gradle Plugin Portal 上
        maven("https://maven.fabricmc.net/")
    }
}

plugins {
    id("mahjongcraft.platform-targets")
}

rootProject.name = "MahjongCraft"

// 讓 detekt 從本機 build-logic 取得自訂規則，不必到遠端下載。
// 上方 pluginManagement 裡的宣告只負責提供 Gradle 外掛，因此這裡仍需另外宣告。
includeBuild("build-logic")

/**
 * 集中化依賴管理與倉庫配置
 */
dependencyResolutionManagement {
    // Fabric Loom 會在套用它的模組上自動注入好幾個它自己需要的 repo（Mojang 官方函式庫、
    // 依專案動態產生路徑的本地重映射 mod jar 快取等），後者的路徑是動態算出來的，本來就無法在這裡
    // 集中宣告。FAIL_ON_PROJECT_REPOS 會直接讓建置失敗，PREFER_SETTINGS 則會把這些 repo 整組忽略
    // （包含無法預先宣告的本地快取 repo），兩者都會讓 Loom 模組壞掉，因此對這個專案只能用預設的
    // PREFER_PROJECT——其他模組仍然只用這裡宣告的 repo，只有 Loom 這種会自行注入必要 repo 的外掛
    // 才會用到專案層級的 repo。
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    // 所有 Minecraft 版本共用的建置外掛放在 gradle/platform/minecraft/versions.toml，登記成名為 mc 的 version catalog。
    // 每個 Minecraft 版本的依賴放在 gradle/platform/minecraft/<版本>/versions.toml，以資料夾名稱登記成
    // mc<去掉點的版本號> 的 version catalog，例如 v1.20.1 是 mc1201。
    versionCatalogs {
        create("mc") { from(files("gradle/platform/minecraft/versions.toml")) }
        rootDir.resolve("gradle/platform/minecraft").listFiles()
            .orEmpty()
            .filter { it.resolve("versions.toml").isFile }
            .sortedBy { it.name }
            .forEach { versionDirectory ->
                create("mc" + versionDirectory.name.removePrefix("v").replace(".", "")) {
                    from(files(versionDirectory.resolve("versions.toml")))
                }
            }
    }
    repositories {
        mavenCentral()
        gradlePluginPortal()
        // Minecraft/Fabric API/Fabric Language Kotlin 等產物只發布在 Fabric 官方 Maven，不在 Maven Central 上
        maven("https://maven.fabricmc.net/")
    }
}

// 透過重新命名 Gradle 專案物件（Project Name），解決不同層級下同名模組（如 :common）
// 導致的 Artifact ID 衝突與循環依賴，同時維持實體目錄結構的整潔。

// 預設始終加載的核心模組
include(":mahjong-logic")
include(":mahjong-logic:logic")
project(":mahjong-logic:logic").name = "mahjong-logic"
include(":mahjong-logic:testing")
project(":mahjong-logic:testing").name = "mahjong-logic-testing"
include(":mahjong-ai")

// application
include(":mahjong-flow")
include(":mahjong-flow:common")
project(":mahjong-flow:common").name = "mahjong-flow-common"
include(":mahjong-format")
include(":mahjong-format:protocol")
project(":mahjong-format:protocol").name = "mahjong-format-protocol"
include(":mahjong-format:persistence")
project(":mahjong-format:persistence").name = "mahjong-format-persistence"
include(":mahjong-format:testing")
project(":mahjong-format:testing").name = "mahjong-format-testing"
include(":mahjong-extension")
include(":mahjong-extension:api")
project(":mahjong-extension:api").name = "mahjong-extension-api"
include(":mahjong-extension:testing")
project(":mahjong-extension:testing").name = "mahjong-extension-testing"
include(":mahjong-flow:server-api")
project(":mahjong-flow:server-api").name = "mahjong-flow-server-api"
include(":mahjong-flow:server")
project(":mahjong-flow:server").name = "mahjong-flow-server"
include(":mahjong-flow:client")
project(":mahjong-flow:client").name = "mahjong-flow-client"
include(":mahjong-flow:testing")
project(":mahjong-flow:testing").name = "mahjong-flow-testing"
include(":mahjong-storage")
include(":mahjong-storage:common")
include(":mahjong-storage:common:sqlite")
project(":mahjong-storage:common:sqlite").name = "mahjong-storage-common-sqlite"
include(":mahjong-storage:common:testing")
project(":mahjong-storage:common:testing").name = "mahjong-storage-common-testing"
include(":mahjong-storage:history")
include(":mahjong-storage:history:sqlite")
project(":mahjong-storage:history:sqlite").name = "mahjong-storage-history-sqlite"
include(":mahjong-storage:statistics")
include(":mahjong-storage:statistics:sqlite")
project(":mahjong-storage:statistics:sqlite").name = "mahjong-storage-statistics-sqlite"
include(":mahjong-rules")
include(":mahjong-rules:testing")
project(":mahjong-rules:testing").name = "mahjong-rules-testing"
include(":mahjong-rules:riichi")
include(":mahjong-rules:riichi:rule")
project(":mahjong-rules:riichi:rule").name = "mahjong-rules-riichi"
include(":mahjong-rules:riichi:testing")
project(":mahjong-rules:riichi:testing").name = "mahjong-rules-riichi-testing"
include(":mahjong-rules:taiwan")
include(":mahjong-rules:taiwan:rule")
project(":mahjong-rules:taiwan:rule").name = "mahjong-rules-taiwan"
include(":mahjong-rules:sichuan")
include(":mahjong-rules:sichuan:rule")
project(":mahjong-rules:sichuan:rule").name = "mahjong-rules-sichuan"
include(":mahjong-rules:guobiao")
include(":mahjong-rules:guobiao:rule")
project(":mahjong-rules:guobiao:rule").name = "mahjong-rules-guobiao"
include(":mahjong-rules:hongkong")
include(":mahjong-rules:hongkong:rule")
project(":mahjong-rules:hongkong:rule").name = "mahjong-rules-hongkong"
