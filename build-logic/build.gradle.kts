plugins {
    `kotlin-dsl`
    `java-gradle-plugin`

    // build-logic 由 Gradle 的 Kotlin DSL compiler 編譯，因此 serialization compiler plugin
    // 必須跟隨 Gradle distribution 的 embedded Kotlin，而不是 MahjongCraft 的 Kotlin release train。
    // Gradle 只提供 embedded Kotlin 版本；serialization plugin 本身仍會獨立解析。
    kotlin("plugin.serialization") version embeddedKotlinVersion
}

group = "com.doublemoon1119.mahjongcraft.buildlogic"
version = "0.0.0-dev"

gradlePlugin {
    plugins {
        register("baseConvention") {
            id = "mahjongcraft.base"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.MahjongCraftBasePlugin"
        }
        register("kotlinMultiplatformConvention") {
            id = "mahjongcraft.kotlin-multiplatform"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.MahjongCraftKotlinMultiplatformPlugin"
        }
        register("kotlinJvmConvention") {
            id = "mahjongcraft.kotlin-jvm"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.MahjongCraftKotlinJvmPlugin"
        }
        register("minecraftModConvention") {
            id = "mahjongcraft.minecraft-mod"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.MahjongCraftMinecraftModPlugin"
        }
        register("minecraftLoaderConvention") {
            id = "mahjongcraft.minecraft-loader"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.MahjongCraftMinecraftLoaderPlugin"
        }
        register("platformTargetsSettings") {
            id = "mahjongcraft.platform-targets"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetsSettingsPlugin"
        }
        register("targetManagement") {
            id = "mahjongcraft.target-management"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.TargetManagementPlugin"
        }
        register("repositoryVerification") {
            id = "mahjongcraft.repository-verification"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.verification.RepositoryVerificationPlugin"
        }
        register("minecraftRepositoryVerification") {
            id = "mahjongcraft.minecraft-repository-verification"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.verification.MinecraftRepositoryVerificationPlugin"
        }
        register("ciScripts") {
            id = "mahjongcraft.ci-scripts"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.verification.MahjongCraftCiScriptsPlugin"
        }
        register("formatContracts") {
            id = "mahjongcraft.format-contracts"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.formatcontracts.FormatContractsPlugin"
        }
        register("publishedLibrary") {
            id = "mahjongcraft.published-library"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.PublishedLibraryPlugin"
        }
        register("publishedMinecraftApi") {
            id = "mahjongcraft.published-minecraft-api"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.PublishedMinecraftApiPlugin"
        }
        register("publicApiAbi") {
            id = "mahjongcraft.public-api-abi"
            implementationClass = "com.doublemoon1119.mahjongcraft.buildlogic.publicapi.PublicApiAbiPlugin"
        }
    }
}

// 編譯警告使建置失敗，與 MahjongCraft 的模組相同。
kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.ktlint.gradle.plugin)
    implementation(libs.detekt.gradle.plugin)
    implementation(libs.kover.gradle.plugin)
    implementation(libs.ktoml.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.asm)
    implementation(libs.kotlin.metadata.jvm)
    implementation(libs.commonmark)
    implementation(libs.jsoup)
    // 重複程式碼檢查的 worker 在獨立 classloader 載入 PMD；這裡只供編譯。
    compileOnly(libs.pmd.core)
    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
}

tasks.test {
    useJUnitPlatform()
    // 取得自訂 detekt 規則的 JAR 打包任務。
    val detektRulesJar = project(":mahjongcraft-detekt-rules").tasks.named<Jar>("jar")
    // 先打包規則，再執行需要載入規則的整合測試；規則的內容是測試的輸入，改變時測試不會沿用舊結果。
    inputs.file(detektRulesJar.flatMap { it.archiveFile }).withPropertyName("detektRulesJar")
    // 將 JAR 的完整路徑交給測試，讓測試建立的臨時專案能找到規則。
    systemProperty("mahjongcraft.detektRulesJar", detektRulesJar.flatMap { it.archiveFile }.get().asFile.absolutePath)
}

// 測試建立的暫存檔放在 build 目錄中，不累積在系統的暫存資料夾。
apply(from = file("gradle/test-temporary-directory.gradle.kts"))
