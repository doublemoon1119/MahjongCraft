import com.doublemoon1119.mahjongcraft.buildlogic.verification.VerifyPackageCyclesTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.mahjongcraft.format.contracts)
    alias(libs.plugins.sqldelight)
}

sqldelight {
    databases {
        create("StatisticsDatabase") {
            packageName.set("com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.db")
            generateAsync.set(true)
        }
    }
}

version = libs.versions.storage.version.get()

// SQLDelight 產生的資料庫介面與它在子套件中的實作互相引用；產生的實作套件不計入套件循環檢查。
tasks.named<VerifyPackageCyclesTask>("verifyPackageCycles") {
    generatedPackages.add("com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.db.mahjongstoragestatisticssqlite")
}

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":mahjong-storage:common:mahjong-storage-common-sqlite"))
            api(project(":mahjong-flow:mahjong-flow-common"))
            api(project(":mahjong-flow:mahjong-flow-server"))
            api(project(":mahjong-format:mahjong-format-persistence"))
            implementation(libs.sqldelight.async.extensions)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.io)
            implementation(project(":mahjong-storage:common:mahjong-storage-common-testing"))
            implementation(project(":mahjong-format:mahjong-format-testing"))
        }

        jvmTest.dependencies {
            implementation(libs.sqlite.jdbc)
        }
    }
}
