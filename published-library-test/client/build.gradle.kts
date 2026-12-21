plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    sourceSets {
        // 只宣告直接使用的函式庫，其餘都必須由發布資訊帶出。
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("com.doublemoon1119.mahjongcraft:mahjong-flow-client:${libs.versions.flow.version.get()}")
        }
    }
}
