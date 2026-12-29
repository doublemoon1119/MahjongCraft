package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.logic.table.TilePose

/** 這個姿態對應的共用姿態。 */
internal val MahjongTilePose.sharedPose: TilePose
    get() = when (this) {
        MahjongTilePose.STANDING -> TilePose.UPRIGHT
        MahjongTilePose.FACE_UP -> TilePose.FACE_UP
        MahjongTilePose.FACE_DOWN -> TilePose.FACE_DOWN
    }

/** 牌實體使用的對應姿態。 */
internal val TilePose.entityPose: MahjongTilePose
    get() = when (this) {
        TilePose.UPRIGHT -> MahjongTilePose.STANDING
        TilePose.FACE_UP -> MahjongTilePose.FACE_UP
        TilePose.FACE_DOWN -> MahjongTilePose.FACE_DOWN
    }
