import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest.registerAutotestClientTasks
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestClientArguments
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestClientEnvironment
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotestSystemProperties
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.clientRunDirectory
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.hideForgeDeprecationsOfVanillaApis
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.includeSourcesOf
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.kotlinForForge
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.minecraftModAccessTransformer
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.modrinth
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MahjongCraftDependencyRange
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.MinecraftModPackagingExtension
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.ModPackagingTestArguments
import com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging.UnpackLibraryJars

plugins {
    alias(libs.plugins.mahjongcraft.minecraft.loader)
    alias(libs.plugins.moddev.legacyforge)
}

// 開發執行要載入本體的輸出，本體的設定須先完成。
evaluationDependsOn(":minecraft_v1.20.1_forge")
val mainMod = project(":minecraft_v1.20.1_forge")
val mainModSourceSets = mainMod.extensions.getByType<SourceSetContainer>()
// 開發專用的 debug 工具以它自己整理過的輸出載入，讓範例也能使用 debug 指令與自動測試；不進入測試也不打包。
evaluationDependsOn(":minecraft_v1.20.1_forge-debug")
val debugSourceSets = project(":minecraft_v1.20.1_forge-debug").extensions.getByType<SourceSetContainer>()

configure<MinecraftModPackagingExtension> {
    modId.set("mahjongcraft_example")
    displayName.set("MahjongCraft Extension Example")
    description.set("An isolated example of extending MahjongCraft.")
    archiveBaseName.set("mahjongcraft-example-forge-1.20.1")
    // 範例模組不是交付給玩家的成品，CI 不收集它的 JAR。
    distributable.set(false)
    // 依賴本體的範圍照 docs/contributing/versioning.md 的寫法，接受同一系列的版本。
    dependencyRequirements.put("mahjongcraft", MahjongCraftDependencyRange.maven(version.toString()))
    dependencyRequirements.put("minecraft", mc1201.versions.require.forge.minecraft)
    dependencyRequirements.put("forge", mc1201.versions.require.forge.loader)
    dependencyRequirements.put("kotlinForForge", mc1201.versions.require.forge.kotlinforforge)
}

repositories {
    // Kotlin for Forge 只發布在作者自己的 Maven 倉庫。
    kotlinForForge()
    // 相容測試模組只發布在 Modrinth 的 Maven 倉庫。
    modrinth()
}

// 範例中呼叫 Minecraft 但不用載入器的程式在 :example-minecraft_v1.20.1_mod 與它一起編譯的跨版本共用
// example/platform/minecraft/mod；它們的 JAR 使用 Mojang 名稱，因此把原始碼納入本模組，由 ModDevGradle 一起轉成
// Forge 執行時的名稱並打包。
includeSourcesOf(":example-minecraft_v1.20.1_mod")

// 與 Fabric 共用的程式只能用原版寫法，不顯示 Forge 對原版寫法的過時警告。
hideForgeDeprecationsOfVanillaApis()

// 只收集兩份範例程式庫，不將它們依賴的本體與 Kotlin 套件再打包一次。
val exampleLibraries = configurations.create("exampleLibraries") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    modImplementation(mc1201.kotlinforforge)
    modCompileOnly(mc1201.kotlinforforge.lib)

    // 對本體編譯；開發執行時本體由下方的開發用 mod 載入，不放在啟動 classpath，以免同一個 mod 出現兩次。
    compileOnly(project(":minecraft_v1.20.1_forge"))
    compileOnly(project(":mahjong-extension:mahjong-extension-api"))
    compileOnly(project(":minecraft_api"))
    compileOnly(project(":example:example-rule"))
    compileOnly(project(":example-minecraft_common"))
    exampleLibraries(project(":example:example-rule"))
    exampleLibraries(project(":example-minecraft_common"))
    // 本體的 mixin 使用 MixinExtras；正式環境由本體的 JAR 附帶，開發執行由這個依賴提供。
    runtimeOnly(mc1201.mixinextras.forge)

    testImplementation(kotlin("test"))
}

// 開發執行時範例程式庫要與範例同屬一個 mod，才看得到 Kotlin for Forge 提供的 Kotlin；解開放進只供開發執行的 source set。
val unpackLibraryJars = objects.newInstance<UnpackLibraryJars>()
val unpackExampleLibraries = tasks.register<Sync>("unpackExampleLibraries") {
    from(exampleLibraries.elements.map(unpackLibraryJars)) {
        exclude("META-INF/MANIFEST.MF")
    }
    into(layout.buildDirectory.dir("exampleLibraries"))
}
val exampleLibrariesSourceSet = sourceSets.create("exampleLibraries") {
    output.dir(mapOf("builtBy" to unpackExampleLibraries), layout.buildDirectory.dir("exampleLibraries"))
}

legacyForge {
    version = mc1201.versions.forge.get()
    // 與本體使用同一份 access transformer，開發用的 Minecraft 與本體的開發執行相同。
    accessTransformers.from(minecraftModAccessTransformer())
    runs {
        create("client") {
            client()
            gameDirectory.set(layout.projectDirectory.dir(clientRunDirectory()))
            // -PmahjongcraftAutotest 時，debug 模組在遊戲啟動後自動執行測試並關閉遊戲，與本體的開發執行相同。
            autotestSystemProperties(modProjects = listOf(mainMod)).forEach { (name, value) -> systemProperty(name, value) }
            autotestClientEnvironment().forEach { (name, value) -> environment(name, value) }
            autotestClientArguments().forEach(::programArgument)
        }
        create("server") {
            server()
            // 範例沒有伺服器自動測試，伺服器不帶自動測試開關，平常的開發世界不受影響。
            gameDirectory.set(layout.projectDirectory.dir("run/server"))
            programArgument("--nogui")
        }
    }
    mods {
        create("mahjongcraft_example") {
            sourceSet(sourceSets.main.get())
            sourceSet(exampleLibrariesSourceSet)
        }
        // 本體以它自己開發執行時的內容載入：本體的輸出與解開的函式庫。
        create("mahjongcraft") {
            sourceSet(mainModSourceSets.main.get())
            sourceSet(mainModSourceSets.getByName("devLibraries"))
        }
        // debug 模組整理過的輸出，不含與本體同名的套件。
        create("mahjongcraft_debug") {
            sourceSet(debugSourceSets.getByName("devMod"))
        }
    }
    // 單元測試只測不需要啟動遊戲的程式；測試也要對 Minecraft 與 Forge 的類別編譯。
    addModdingDependenciesTo(sourceSets.test.get())
}

// 開發執行載入本體與 debug 模組的 mixin；範例自己沒有 mixin。
mixin {
    config("mahjongcraft.forge.mixins.json")
    config("mahjongcraft.mixins.json")
    config("mahjongcraft.debug.mixins.json")
    config("mahjongcraft.debug.server.mixins.json")
}

tasks.jar {
    dependsOn(exampleLibraries)
    // 將範例程式庫的內容合併進同一個 mod；不產生額外的 Forge mod 或 jar-in-jar。
    from(exampleLibraries.elements.map(unpackLibraryJars)) {
        exclude("META-INF/MANIFEST.MF")
    }
}

// 測試讀取轉成 Forge 執行時名稱後、實際交付的兩份 JAR。
val mainModJar = mainMod.tasks.named("reobfJar")
val exampleModJar = tasks.named("reobfJar")
val packagingTestArguments = objects.newInstance<ModPackagingTestArguments>().apply {
    mainJar.from(mainModJar)
    exampleJar.from(exampleModJar)
}
tasks.test {
    dependsOn(mainModJar, exampleModJar)
    jvmArgumentProviders.add(packagingTestArguments)
}

// 與本體相同的相容測試組合，讓範例的開發執行也能在同樣的環境中測試；本體的組合不會傳到這裡。
// 光影包要放進用戶端的執行目錄，因此在執行設定建立之後宣告。
devMods {
    // Oculus 與它需要的 Embeddium，測試光影。
    group("shaders", mc1201.bundles.dev.forge.oculus)
    // Forge 內建的模組清單就有設定按鈕，不需要另外的模組；宣告這個組合，讓同時選擇 Fabric 時同一個開關也能使用。
    group("modmenu")
    group("object-info", mc1201.bundles.dev.forge.jade)
    group("maids", mc1201.bundles.dev.forge.touhou.little.maid)
    group("recipes", mc1201.bundles.dev.forge.jei)
    shaderPack(group = "shaders", pack = mc1201.dev.shader.complementary.reimagined, settings = "config/oculus.properties")
}

// 總任務 autotest 也執行範例的用戶端自動測試。
registerAutotestClientTasks(clientTask = "runClient")
