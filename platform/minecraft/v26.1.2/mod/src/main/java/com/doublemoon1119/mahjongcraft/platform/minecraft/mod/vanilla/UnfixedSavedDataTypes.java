package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.function.Supplier;

/**
 * 建立不經過原版資料修正的世界保存資料型別。
 *
 * <p>原版把修正類型標為不可為 null，載入器則接受 {@code null} 表示不修正，所以由 Java 建立。
 */
final class UnfixedSavedDataTypes {
    private UnfixedSavedDataTypes() {
    }

    /**
     * 建立資料型別。
     *
     * @param id 資料的識別碼
     * @param constructor 沒有檔案時建立新資料的函式
     * @param codec 資料的編碼方式
     * @param <T> 資料型別
     * @return 不指定修正類型的資料型別
     */
    static <T extends SavedData> SavedDataType<T> create(Identifier id, Supplier<T> constructor, Codec<T> codec) {
        return new SavedDataType<>(id, constructor, codec, null);
    }
}
