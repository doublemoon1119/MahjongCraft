import com.doublemoon1119.mahjongcraft.buildlogic.verification.VerifyPackageCyclesTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.published.library)
    alias(libs.plugins.mahjongcraft.format.contracts)
    alias(libs.plugins.sqldelight)
}

sqldelight {
    databases {
        create("HistoryDatabase") {
            packageName.set("com.doublemoon1119.mahjongcraft.storage.history.sqlite.db")
            generateAsync.set(true)
            // 寫入時用 ON CONFLICT DO NOTHING 只忽略主鍵重複；各平台使用的 SQLite 都新於 3.38。
            dialect(libs.sqldelight.dialect.sqlite)
        }
    }
}

version = libs.versions.storage.version.get()
description = "MahjongCraft platform API: game records in an SQLite database. For hosting platforms; may change in any release."

// SQLDelight 產生的資料庫介面與它在子套件中的實作互相引用；產生的實作套件不計入套件循環檢查。
tasks.named<VerifyPackageCyclesTask>("verifyPackageCycles") {
    generatedPackages.add("com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.mahjongstoragehistorysqlite")
}

// 資料庫的定義是 SQL 檔，不是 Kotlin 原始碼，另外加進原始碼 JAR。
tasks.withType<org.gradle.jvm.tasks.Jar>().matching { it.name.endsWith("ourcesJar") }.configureEach {
    from("src/commonMain/sqldelight") { into("commonMain") }
}

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.sqldelight.runtime)
            implementation(libs.sqldelight.async.extensions)
            implementation(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.io)
            api(libs.kotlinx.serialization.json)
            api(project(":mahjong-logic:mahjong-logic"))
            api(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-flow:mahjong-flow-server"))
            api(project(":mahjong-format:mahjong-format-persistence"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-format:mahjong-format-testing"))
        }

        jvmMain.dependencies {
            implementation(libs.sqldelight.jdbc.driver)
            implementation(libs.sqlite.jdbc)
            compileOnly(libs.slf4j.api)
        }

        jvmTest.dependencies {
            implementation(libs.slf4j.api)
        }
    }
}
