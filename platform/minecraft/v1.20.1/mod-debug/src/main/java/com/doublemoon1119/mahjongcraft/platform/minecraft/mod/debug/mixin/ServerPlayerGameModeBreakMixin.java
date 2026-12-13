package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking.AutotestBreakRequests;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 自動測試要求時，讓下一次破壞處理在開頭就回傳，模擬載入器在判斷之前取消（見 {@link AutotestBreakRequests}）。 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeBreakMixin {
    /** 玩家。 */
    @Shadow
    @Final
    protected ServerPlayer player;

    /** 破壞處理的開頭。 */
    @Inject(
        method = "handleBlockBreakAction(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        allow = 1
    )
    private void mahjongcraft$cancelForAutotest(BlockPos pos, ServerboundPlayerActionPacket.Action action, Direction direction, int maxBuildHeight, int sequence, CallbackInfo ci) {
        if (AutotestBreakRequests.shouldCancel(player, pos, action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK)) ci.cancel();
    }
}
