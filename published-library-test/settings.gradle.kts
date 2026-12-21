pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
    repositories {
        // 專案自己的函式庫只從這次發布的位置取得，不使用網路上或本機快取的其他版本。
        exclusiveContent {
            forRepository { maven(rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get())) }
            filter { includeGroup("com.doublemoon1119.mahjongcraft") }
        }
        mavenCentral()
    }
}

rootProject.name = "published-library-test"

// 每個子專案只引用一種用途的函式庫，缺少的依賴才不會剛好由別的函式庫帶進來。
include("all", "client", "example", "extension", "maven", "platform", "storage")
