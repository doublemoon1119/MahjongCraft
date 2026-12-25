package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

/**
 * 目前選取的一個資源包。
 *
 * @property id 資源包清單使用的識別碼。
 * @property isPlayerChoice 是否由玩家選取並決定位置。原版、模組與伺服器要求的資源包為 false。
 */
data class SelectedPack(val id: String, val isPlayerChoice: Boolean)
