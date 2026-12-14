package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking.AutotestBreakRequests;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 在呼叫端包住伺服器處理破壞動作的呼叫（見 {@link AutotestBreakRequests}）：呼叫前開啟這次要求的範圍，正常回傳時交出判斷與方塊，
 * 例外時也關掉範圍。載入器在被呼叫的方法開頭取消時，結果照樣交出。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerBreakMixin {
    /** 這個連線的玩家。 */
    @Shadow
    public ServerPlayer player;

    /** 包住 {@code handleBlockBreakAction} 的呼叫。 */
    @WrapOperation(
        method = "handlePlayerAction(Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;handleBlockBreakAction(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V"
        ),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$trackBreakRequest(
        ServerPlayerGameMode gameMode,
        BlockPos pos,
        ServerboundPlayerActionPacket.Action action,
        Direction direction,
        int maxBuildHeight,
        int sequence,
        Operation<Void> original
    ) {
        boolean opened = AutotestBreakRequests.open(this, player, pos, action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, sequence);
        try {
            original.call(gameMode, pos, action, direction, maxBuildHeight, sequence);
            if (opened) AutotestBreakRequests.close(player.serverLevel(), pos);
        } finally {
            if (opened) AutotestBreakRequests.clear();
        }
    }
}
