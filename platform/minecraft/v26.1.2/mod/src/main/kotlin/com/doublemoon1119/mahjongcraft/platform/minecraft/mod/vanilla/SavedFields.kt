package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.mojang.serialization.MapCodec
import net.minecraft.nbt.CompoundTag

/** 把自己的欄位直接放在實體或方塊實體資料的最上層，與其他版本的存檔相同。 */
internal val ALL_FIELDS: MapCodec<CompoundTag> = MapCodec.assumeMapUnsafe(CompoundTag.CODEC)
