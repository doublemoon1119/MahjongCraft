package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import kotlin.uuid.Uuid

/**
 * 一張桌子上由中途胡牌演出保留的牌。
 *
 * @property matchId 演出所屬場次。
 * @property roundSerial 演出所屬的局序。其他局的步驟不受保留影響。
 * @property tileIds 保留的牌。
 */
internal data class HeldWinnerTiles(val matchId: Uuid, val roundSerial: Int, val tileIds: Set<Uuid>)
