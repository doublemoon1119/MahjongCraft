package com.doublemoon1119.mahjongcraft.platform.forge.mixin;

import com.doublemoon1119.mahjongcraft.platform.forge.client.loader.ForgeVersionRefusalScreen;
import com.doublemoon1119.mahjongcraft.platform.forge.loader.ForgeLoaderPlatform;
import io.netty.util.AttributeKey;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.realms.RealmsScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.ConnectionData;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 登入因 MahjongCraft 版本不同而中斷時，讓畫面寫出伺服器需要的版本與用戶端的版本。
 *
 * <p>伺服器的版本從這條連線收到的頻道資料讀出；顯示內容由 {@link ForgeVersionRefusalScreen} 決定。</p>
 */
@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class ClientHandshakePacketListenerImplMixin {
    /** Forge 存放模組不符資料的連線屬性；同名的屬性鍵在 Netty 中是同一個。 */
    @SuppressWarnings("unchecked")
    private static final AttributeKey<ConnectionData.ModMismatchData> MAHJONGCRAFT$MISMATCH_DATA =
        (AttributeKey<ConnectionData.ModMismatchData>) (AttributeKey<?>) AttributeKey.valueOf("fml:mismatchdata");

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    @Nullable
    private Screen parent;

    @Shadow
    @Final
    private Connection connection;

    /**
     * 只有本 mod 版本不符時改顯示本 mod 的訊息；其他 mod 也不符時補上 Forge 畫面中本 mod 的伺服器版本。
     * 從 Realms 連線時照原版顯示 Realms 的斷線畫面。
     */
    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void mahjongcraft$showVersionRefusal(Component reason, CallbackInfo callbackInfo) {
        ConnectionData.ModMismatchData mismatch = NetworkHooks.getModMismatchData(connection);
        ConnectionData connectionData = NetworkHooks.getConnectionData(connection);
        Map<ResourceLocation, String> serverChannels = connectionData != null ? connectionData.getChannels() : Map.of();
        Component refusal = ForgeVersionRefusalScreen.INSTANCE.reason(mismatch, serverChannels, ForgeLoaderPlatform.INSTANCE.getModVersion());
        if (refusal != null && !(parent instanceof RealmsScreen)) {
            minecraft.setScreen(new DisconnectedScreen(parent, CommonComponents.CONNECT_FAILED, refusal));
            callbackInfo.cancel();
            return;
        }
        ConnectionData.ModMismatchData filled = ForgeVersionRefusalScreen.INSTANCE.withServerVersions(mismatch, serverChannels);
        if (filled != null) {
            connection.channel().attr(MAHJONGCRAFT$MISMATCH_DATA).set(filled);
        }
    }
}
