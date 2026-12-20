package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft

import com.doublemoon1119.mahjongcraft.buildlogic.configureKotlinJvm
import com.doublemoon1119.mahjongcraft.buildlogic.isolateTestRunDirectory
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModLibrariesExtension
import com.doublemoon1119.mahjongcraft.buildlogic.serializeTypeResolvedDetekt
import com.doublemoon1119.mahjongcraft.buildlogic.targetJavaRelease
import com.doublemoon1119.mahjongcraft.buildlogic.targetJavaToolchain
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Minecraft 版本 mod 模組的共用建置設定。
 *
 * mod 模組放某個 Minecraft 版本中與載入器無關的程式與資源，由各載入器模組一起編譯。這個外掛：
 *
 * - 套用 target 的 Java 政策，測試的工作目錄放在 build 目錄中。
 * - 讓模組自己以原版 Minecraft 編譯與測試，確認程式不依賴任何載入器。提供原版 Minecraft 的建置外掛由模組自己的建置檔套用。
 * - 套用原版外掛後，準備 Minecraft 的工具改用目前 target 的 Java。
 * - 與載入器模組一樣，以 [MinecraftModLibrariesExtension] 的共用清單宣告依賴。
 */
class MahjongCraftMinecraftModPlugin : Plugin<Project> {
    /** 套用 Kotlin JVM convention 並覆寫為目前 target 的 Java 設定。 */
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("mahjongcraft.kotlin-jvm")
        serializeTypeResolvedDetekt()
        configureKotlinJvm(targetJavaToolchain(), targetJavaRelease(), overrideDefaults = true)
        extensions.create("minecraftModLibraries", MinecraftModLibrariesExtension::class.java, this)
        isolateTestRunDirectory()
        useTargetJavaForNeoForm()
    }
}
