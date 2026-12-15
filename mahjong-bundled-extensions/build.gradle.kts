plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = libs.versions.bundled.extensions.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":mahjong-extension-api"))
            // 規則專屬的用例（例如立直宣告）仍在 flow server；搬進各自的規則模組後移除。
            implementation(project(":mahjong-flow:mahjong-flow-server"))
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
