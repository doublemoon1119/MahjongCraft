plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

version = libs.versions.format.version.get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            // 格式快照只給測試原始碼使用，正式程式不得依賴這個模組。
            api(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.io)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
