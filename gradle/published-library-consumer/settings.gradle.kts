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
            from(files("../libs.versions.toml"))
        }
    }
    repositories {
        // 專案自己的函式庫只從這次發布的位置取得，不使用網路上或本機快取的其他版本。
        exclusiveContent {
            forRepository { maven(rootDir.resolve("../../build/published-libraries")) }
            filter { includeGroup("com.doublemoon1119") }
        }
        mavenCentral()
    }
}

rootProject.name = "published-library-consumer"
