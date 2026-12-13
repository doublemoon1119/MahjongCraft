package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import java.io.Serializable

/**
 * 一個有伺服器自動測試的目標。可序列化，以便放進任務屬性並存進設定快取。
 *
 * @property id 目標目錄中的識別碼，例如 `minecraft-v1.21.1-fabric`，也是 CI 矩陣與 `mahjongcraftTarget` 用的名稱。
 * @property name 報告中的名稱，也就是執行伺服器自動測試的模組的專案名稱，例如 `minecraft_v1.21.1_fabric`。
 */
data class AutotestServerTarget(val id: String, val name: String) : Serializable
