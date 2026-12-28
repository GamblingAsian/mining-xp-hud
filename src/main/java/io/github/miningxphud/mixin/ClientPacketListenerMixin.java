package io.github.miningxphud.mixin;

import io.github.miningxphud.DebugRecorder;
import io.github.miningxphud.MiningXPHudClient;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads text that Fabric's message events did not report. TAIL runs once, on the client thread.
 * require = 0: if a method is renamed, the game still starts.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Inject(method = "setActionBarText", at = @At("TAIL"), require = 0)
	private void miningxphud$actionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
		DebugRecorder.packetText("action bar packet", packet.text());
	}

	@Inject(method = "handleBossUpdate", at = @At("TAIL"), require = 0)
	private void miningxphud$bossBar(ClientboundBossEventPacket packet, CallbackInfo ci) {
		packet.dispatch(new ClientboundBossEventPacket.Handler() {
			public void add(UUID id, Component name, float progress, BossEvent.BossBarColor color,
					BossEvent.BossBarOverlay overlay, boolean darken, boolean music, boolean fog) {
				DebugRecorder.packetText("boss bar " + id + " added", name);
				MiningXPHudClient.onBossBar(name.getString());
			}

			public void updateName(UUID id, Component name) {
				DebugRecorder.packetText("boss bar " + id + " renamed", name);
				MiningXPHudClient.onBossBar(name.getString());
			}
		});
	}
}
