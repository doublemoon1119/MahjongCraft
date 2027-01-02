package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.server;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.BlockReplacementHook;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 方塊換成另一種時通知 {@link BlockReplacementHook}。 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    /** 區塊所在的世界。 */
    @Shadow @Final Level level;

    /** 原版確認方塊換成另一種之後，才檢查舊方塊是否有方塊實體；這時方塊實體還在。 */
    @Inject(
        method = "setBlockState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;hasBlockEntity()Z", ordinal = 0)
    )
    private void mahjongcraft$beforeBlockEntityRemoved(
        BlockPos pos,
        BlockState state,
        int flags,
        CallbackInfoReturnable<BlockState> callback,
        @Local(ordinal = 1) BlockState oldState
    ) {
        if (level instanceof ServerLevel serverLevel) BlockReplacementHook.beforeBlockEntityRemoved(serverLevel, pos, oldState, flags);
    }
}
