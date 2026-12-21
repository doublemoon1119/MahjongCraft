import com.doublemoon1119.mahjongcraft.buildlogic.verification.VerifyPackageCyclesTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.format.contracts)
    alias(libs.plugins.sqldelight)
}

sqldelight {
    databases {
        create("HistoryDatabase") {
            packageName.set("com.doublemoon1119.mahjongcraft.storage.history.sqlite.db")
            // 寫入時用 ON CONFLICT DO NOTHING 只忽略主鍵重複；sqlite-jdbc 內建的 SQLite 遠新於 3.38。
            dialect(libs.sqldelight.dialect.sqlite)
        }
    }
}

version = libs.versions.storage.version.get()

// SQLDelight 產生的資料庫介面與它在子套件中的實作互相引用；產生的實作套件不計入套件循環檢查。
tasks.named<VerifyPackageCyclesTask>("verifyPackageCycles") {
    generatedPackages.add("com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.mahjongstoragehistorysqlite")
}

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.sqldelight.runtime)
            implementation(libs.kotlinx.coroutines)
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":mahjong-logic:mahjong-logic"))
            implementation(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-flow:mahjong-flow-server"))
            implementation(project(":mahjong-format:mahjong-format-persistence"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        jvmMain.dependencies {
            implementation(libs.sqldelight.jdbc.driver)
            implementation(libs.kotlinx.io)
            implementation(libs.sqlite.jdbc)
            compileOnly(libs.slf4j.api)
        }

        jvmTest.dependencies {
            implementation(libs.slf4j.api)
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-format:mahjong-format-testing"))
        }
    }
}
