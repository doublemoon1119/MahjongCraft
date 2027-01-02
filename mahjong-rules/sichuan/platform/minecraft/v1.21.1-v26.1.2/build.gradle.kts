// 規則只適用於 Minecraft 1.21.1 與 26.1.2 的資源，例如這些版本格式的進度 JSON。各載入器打包進 mod。
plugins {
    alias(libs.plugins.mahjongcraft.kotlin.multiplatform)
}

version = libs.versions.rules.version.get()

kotlin {
    jvm()
}
