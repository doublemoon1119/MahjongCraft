plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    sourceSets {
        // 只宣告直接使用的函式庫，其餘都必須由發布資訊帶出。
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:${libs.versions.extension.api.version.get()}")
        }
    }
}
