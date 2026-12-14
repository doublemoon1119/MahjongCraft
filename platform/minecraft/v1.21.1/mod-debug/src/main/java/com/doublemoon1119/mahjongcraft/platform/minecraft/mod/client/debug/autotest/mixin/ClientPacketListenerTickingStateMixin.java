package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用戶端套用伺服器的凍結狀態之前，把凍結的變化交給 {@link AutotestClientFreezes}。 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTickingStateMixin {
    /** 套用凍結狀態之前（用戶端執行緒、有世界時）。 */
    @Inject(
        method = "handleTickingState(Lnet/minecraft/network/protocol/game/ClientboundTickingStatePacket;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/TickRateManager;setFrozen(Z)V"),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$beforeFrozenApplied(ClientboundTickingStatePacket packet, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if (level != null) AutotestClientFreezes.onTickingState(level.tickRateManager().isFrozen(), packet.isFrozen());
    }
}
