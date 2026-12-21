plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    sourceSets {
        // 只宣告平台直接使用的函式庫。伺服器流程的型別出現在登記用的平台 API，由平台自己宣告。
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("com.doublemoon1119.mahjongcraft:mahjong-extension-api:${libs.versions.extension.api.version.get()}")
            implementation("com.doublemoon1119.mahjongcraft:mahjong-flow-server:${libs.versions.flow.version.get()}")
        }
    }
}
