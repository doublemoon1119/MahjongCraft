package com.doublemoon1119.mahjongcraft.publishedapi;

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTableControllerStateNbtKt;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongExtension;
import net.minecraft.nbt.CompoundTag;

/** 確認以 Java 撰寫的 mod 也能對發布的 API 編譯，包含寫成 Kotlin 擴充函式的 API。 */
public abstract class JavaUsage implements NativeMahjongExtension {
    /**
     * 把桌子狀態存入 NBT 再讀回。
     *
     * @param state 桌子狀態
     */
    public static void roundTrip(MahjongTableControllerState state) {
        CompoundTag nbt = new CompoundTag();
        MahjongTableControllerStateNbtKt.writeNbt(state, nbt);
        MahjongTableControllerStateNbtKt.readNbt(state, nbt);
    }
}
