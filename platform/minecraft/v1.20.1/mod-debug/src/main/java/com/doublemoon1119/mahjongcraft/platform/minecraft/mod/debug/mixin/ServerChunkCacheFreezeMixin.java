package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ServerWorldFreezeAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 凍結的一刻（見 {@link ServerWorldFreezeAccess}）區塊照常同步：方塊變化與實體追蹤照常送出，但不生怪、不執行隨機刻，
 * 和原版 1.21 之後的凍結一樣。
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheFreezeMixin {
    /** 所屬的伺服器世界。 */
    @Shadow
    @Final
    ServerLevel level;

    /** 區塊的隨機刻；凍結時略過。 */
    @WrapOperation(
        method = "tickChunks()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$tickChunk(ServerLevel target, LevelChunk chunk, int randomTickSpeed, Operation<Void> original) {
        if (mahjongcraft$simulates()) original.call(target, chunk, randomTickSpeed);
    }

    /** 區塊的自然生怪；凍結時略過。 */
    @WrapOperation(
        method = "tickChunks()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/NaturalSpawner;spawnForChunk(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/NaturalSpawner$SpawnState;ZZZ)V"
        ),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$spawnForChunk(
        ServerLevel target,
        LevelChunk chunk,
        NaturalSpawner.SpawnState state,
        boolean spawnFriendlies,
        boolean spawnEnemies,
        boolean spawnPersistent,
        Operation<Void> original
    ) {
        if (mahjongcraft$simulates()) original.call(target, chunk, state, spawnFriendlies, spawnEnemies, spawnPersistent);
    }

    /** 特殊生怪（例如巡邏隊）；凍結時略過。 */
    @WrapOperation(
        method = "tickChunks()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tickCustomSpawners(ZZ)V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$tickCustomSpawners(ServerLevel target, boolean spawnEnemies, boolean spawnFriendlies, Operation<Void> original) {
        if (mahjongcraft$simulates()) original.call(target, spawnEnemies, spawnFriendlies);
    }

    /**
     * 這一刻是否模擬世界。
     *
     * @return 沒有凍結時為 true。
     */
    @Unique
    private boolean mahjongcraft$simulates() {
        return !(level.getServer() instanceof ServerWorldFreezeAccess access) || access.mahjongcraft$worldRanThisTick();
    }
}
