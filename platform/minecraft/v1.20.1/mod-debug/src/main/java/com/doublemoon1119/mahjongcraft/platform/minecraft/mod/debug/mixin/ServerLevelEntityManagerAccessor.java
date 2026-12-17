package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 伺服器世界的實體管理，供凍結的一刻照常處理實體的載入、卸載與追蹤狀態（見 {@link MinecraftServerTickRateMixin}）。 */
@Mixin(ServerLevel.class)
public interface ServerLevelEntityManagerAccessor {
    /**
     * 實體管理。
     *
     * @return 實體管理。
     */
    @Accessor("entityManager")
    PersistentEntitySectionManager<Entity> mahjongcraft$entityManager();
}
