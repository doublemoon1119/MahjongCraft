package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Set;

/**
 * 建立 MahjongCraft 的方塊實體型別。
 *
 * <p>原版的建構子需要集合形式的方塊，這個類別把各版本的差異收在同一個方法之後。
 */
public final class MahjongBlockEntityTypes {
    private MahjongBlockEntityTypes() {
    }

    /**
     * 建立方塊實體型別。
     *
     * @param factory 建立方塊實體的函式
     * @param blocks 可以帶有這個方塊實體的方塊
     * @param <T> 方塊實體型別
     * @return 新的方塊實體型別
     */
    public static <T extends BlockEntity> BlockEntityType<T> create(
        BlockEntityType.BlockEntitySupplier<? extends T> factory,
        Block... blocks
    ) {
        return new BlockEntityType<>(factory, Set.of(blocks));
    }
}
