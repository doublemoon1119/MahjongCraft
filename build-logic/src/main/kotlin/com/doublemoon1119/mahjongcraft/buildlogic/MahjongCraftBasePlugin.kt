package com.doublemoon1119.mahjongcraft.buildlogic

import com.doublemoon1119.mahjongcraft.buildlogic.platform.PlatformTargetCatalog
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.withType

/** 套用所有 MahjongCraft 模組共用的 Gradle 基礎設定。 */
class MahjongCraftBasePlugin : Plugin<Project> {
    /** 設定 group、平台模組的版本、Base plugin、Jar 內的授權檔、Koin 編譯外掛與原始寫入的 opt-in 限制。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("base")
        group = "com.doublemoon1119.mahjongcraft"
        // 平台模組使用所屬 target 宣告的發布線版本；其他模組的版本由各自的建置檔指定。
        releaseTrains()[path]?.let { releaseTrain ->
            val alias = PlatformTargetCatalog.releaseTrainVersionAlias(releaseTrain)
            version = extensions.getByType(VersionCatalogsExtension::class.java).named("libs").findVersion(alias)
                .orElseThrow { GradleException("$path ships in release train $releaseTrain, but gradle/libs.versions.toml has no $alias") }
                .requiredVersion
        }
        val archiveName = extensions.getByType(BasePluginExtension::class.java).archivesName
        tasks.withType<Jar>().configureEach {
            from(rootProject.file("LICENSE")) {
                rename { "${it}_${archiveName.get()}" }
            }
        }
        configureKoinCompilerPlugin()
        configureRawAuthoritativeWriteOptIn()
        configurePlatformApiOptIn()
    }
}
