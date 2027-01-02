pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://maven.fabricmc.net/")
    }
}

val repositoryRoot: File = rootDir.resolve("../../..").canonicalFile

dependencyResolutionManagement {
    // Loom 與 ModDevGradle 會加入自己需要的 repository，因此各專案自己宣告，見根目錄的建置檔。
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    versionCatalogs {
        create("libs") { from(files(repositoryRoot.resolve("gradle/libs.versions.toml"))) }
        create("mc") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/versions.toml"))) }
        create("mc1201") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/v1.20.1/versions.toml"))) }
        create("mc1211") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/v1.21.1/versions.toml"))) }
        create("mc2612") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/v26.1.2/versions.toml"))) }
    }
}

rootProject.name = "published-minecraft-api-test"

// common 與 tutorial 不使用 Minecraft 的類別，所有 Minecraft 版本共用同一個子專案。
include("common", "tutorial")

// 其他子專案使用 Minecraft 的類別，只加入這次選擇的目標。例如 minecraft-v1.21.1-fabric 加入 v1.21.1:mod 與 v1.21.1:fabric。
providers.gradleProperty("mahjongcraft.targets").get().split(",").forEach { target ->
    val (version, loader) = target.removePrefix("minecraft-").split("-", limit = 2)
    include("$version:mod", "$version:$loader")
}
