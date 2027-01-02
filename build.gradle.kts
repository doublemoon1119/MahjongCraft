import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestAggregate
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.registerMinecraftApiBundleCheck
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing.registerPublishedMinecraftApiVerification
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.registerReleasePolicyCheck
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.registerReleasedSavesCheck
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.registerLibraryBundle
import com.doublemoon1119.mahjongcraft.buildlogic.publishing.registerReleasePlan
import com.doublemoon1119.mahjongcraft.buildlogic.registerCoverageAggregate
import com.doublemoon1119.mahjongcraft.buildlogic.registerPublishedLibraryVerification

plugins {
    base
    alias(libs.plugins.mahjongcraft.target.management)
    alias(libs.plugins.mahjongcraft.repository.verification)
    // ktlint and detekt for the CI Kotlin scripts under .github/scripts.
    alias(libs.plugins.mahjongcraft.ci.scripts)
    alias(mc.plugins.mahjongcraft.minecraft.repository.verification)
    // Declared once here so every module loads the same classes of these plugins. Loom modules that apply
    // different plugin sets would otherwise load Loom in separate class loaders, and Loom fails when it
    // reaches another project's extension, for example while an IDE sync creates genSources tasks.
    alias(mc.plugins.fabric.loom) apply false
    alias(mc.plugins.fabric.loom.unobfuscated) apply false
    alias(mc.plugins.moddev.legacyforge) apply false
    alias(mc.plugins.moddev) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.koin.compiler) apply false
    alias(libs.plugins.sqldelight) apply false
}

group = "com.doublemoon1119.mahjongcraft"
version = "0.0.0-dev"

val projectId = "mahjongcraft"
val projectDisplayName = "MahjongCraft"
extra["projectId"] = projectId
extra["projectDisplayName"] = projectDisplayName

// -PmahjongcraftAutotest 時登記總任務 autotest：執行所選目標全部的自動測試並寫出總報告。
registerAutotestAggregate()

// -PmahjongcraftCoverage=true 時合併各模組的測試覆蓋率，koverHtmlReport 與 koverXmlReport 寫出總報告。
registerCoverageAggregate()

// verifyPublishedLibraries：把要發布的函式庫發布到 build 目錄，再由獨立的小專案引用並執行測試。
registerPublishedLibraryVerification()

// verifyPublishedMinecraftApi：把 Minecraft API 發布到 build 目錄，再由獨立的小專案引用並編譯範例。
registerPublishedMinecraftApiVerification()

// writeReleasePlan：寫出目前的版本要發布的 tag、Maven 內容與安裝檔。
registerReleasePlan()

// verifyReleasePolicy：檢查版本、更新說明與公開 API 是否符合版本規則。
registerReleasePolicyCheck()

// verifyReleasedSaves：確認仍可升級的已發布版本寫出的存檔範例都還保留著。
registerReleasedSavesCheck()

// verifyReleasedLibraries：確認版本沒有改變的函式庫，與 Maven Central 上的檔案相同。
// prepareLibraryBundle、verifyLibraryBundle：準備要上傳到 Maven Central 的檔案，並以獨立的小專案檢查它們。
registerLibraryBundle()

// verifyMinecraftApiBundle：以獨立的小專案檢查要上傳到 Maven Central 的 Minecraft API。
registerMinecraftApiBundleCheck()
