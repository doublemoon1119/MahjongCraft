package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/**
 * 整個建置共用的排隊名額，讓 Minecraft 模組帶型別解析的 detekt 任務一次只執行一個。
 *
 * detekt 在 Gradle daemon 內分析程式碼。兩個帶型別解析的任務同時執行，而且各自的 classpath 有同名但內容不同的類別時，
 * 例如共用 Minecraft 模組的原版 Minecraft 與 loader 模組重新映射過的 Minecraft，其中一個任務可能解析到另一份類別，
 * 回報不存在的問題，例如 `UnsafeCast` 認為子類別轉型不可能成功。名額上限由 `serializeTypeResolvedDetekt` 登記時設為 1。本服務不保存任何狀態。
 */
abstract class DetektTypeResolutionService : BuildService<BuildServiceParameters.None>
