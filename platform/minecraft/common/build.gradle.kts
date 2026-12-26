plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.mahjongcraft.format.contracts)
}

kotlin {
    jvm()

    sourceSets {
        commonMain {
            dependencies {
                api(project(":minecraft_api"))
                implementation(project(":mahjong-logic:mahjong-logic"))
                implementation(project(":mahjong-ai"))
                implementation(project(":mahjong-flow:mahjong-flow-common"))
                implementation(project(":mahjong-format:mahjong-format-protocol"))
                implementation(project(":mahjong-flow:mahjong-flow-client"))
                implementation(project(":mahjong-flow:mahjong-flow-server"))
                implementation(project(":mahjong-format:mahjong-format-persistence"))
                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.core)
                implementation(libs.ktoml.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines)
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project(":mahjong-format:mahjong-format-testing"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":mahjong-logic:mahjong-logic-testing"))
            implementation(project(":mahjong-rules:mahjong-rules-testing"))
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-testing"))
            implementation(project(":mahjong-flow:mahjong-flow-testing"))
            // 用內建規則的呈現確認 registry 與資源檔的整體結果。
            implementation(project(":mahjong-rules:riichi:mahjong-rules-riichi-minecraft-common"))
            implementation(project(":mahjong-rules:taiwan:mahjong-rules-taiwan-minecraft-common"))
            implementation(project(":mahjong-rules:sichuan:mahjong-rules-sichuan-minecraft-common"))
            implementation(project(":mahjong-rules:guobiao:mahjong-rules-guobiao-minecraft-common"))
            implementation(project(":mahjong-rules:hongkong:mahjong-rules-hongkong-minecraft-common"))
        }

        jvmTest {
            dependencies {
                implementation(libs.kotlinx.serialization.json)
            }
        }
    }
}

// 從標準牌面與牌身貼圖產生透明牌的牌面、平面預覽、模型與牌身。改動標準牌面或牌身後手動執行，檢查並視需要修圖；
// 產生的檔案與其他資源一起保存在 src 底下，一般建置不會執行這個任務。
tasks.register<com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources.GenerateTransparentTileTexturesTask>("generateTransparentTileTextures") {
    group = "mahjongcraft"
    description = "Regenerates the transparent tile textures and models from the standard tile textures."
    textureDirectory.set(layout.projectDirectory.dir("src/jvmMain/resources/assets/mahjongcraft/textures/item/mahjong_tile"))
    modelDirectory.set(layout.projectDirectory.dir("src/jvmMain/resources/assets/mahjongcraft/models/item/mahjong_tile"))
}
