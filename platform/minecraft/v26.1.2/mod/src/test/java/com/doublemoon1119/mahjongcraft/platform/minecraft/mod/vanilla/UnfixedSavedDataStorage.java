package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla;

import com.mojang.datafixers.DataFixer;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;

/** 接受沒有資料修正類型的存檔資料，直接讀取檔案。原版的參數標為不可為 null，只有 Java 能覆寫成可為 null。 */
final class UnfixedSavedDataStorage extends SavedDataStorage {
    UnfixedSavedDataStorage(Path dataFolder, DataFixer fixer, HolderLookup.Provider registries) {
        super(dataFolder, fixer, registries);
    }

    @Override
    public CompoundTag readTagFromDisk(Path dataFile, @Nullable DataFixTypes type, int newVersion) throws IOException {
        return type == null
            ? NbtIo.readCompressed(dataFile, NbtAccounter.unlimitedHeap())
            : super.readTagFromDisk(dataFile, type, newVersion);
    }
}
