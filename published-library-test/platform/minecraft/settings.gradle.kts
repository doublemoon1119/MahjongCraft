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
        create("mc1201") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/v1.20.1/versions.toml"))) }
        create("mc1211") { from(files(repositoryRoot.resolve("gradle/platform/minecraft/v1.21.1/versions.toml"))) }
    }
}

rootProject.name = "published-minecraft-api-test"

// 與 Minecraft 無關的部分只有一份；每個 target 只載入自己的 Minecraft 版本與載入器。
include("common")
providers.gradleProperty("mahjongcraft.targets").get().split(",").forEach { target ->
    val (version, loader) = target.removePrefix("minecraft-").split("-", limit = 2)
    include("$version:mod", "$version:$loader")
}
