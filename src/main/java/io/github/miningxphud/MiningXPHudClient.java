package io.github.miningxphud;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.miningxphud.core.BossBarParser;
import io.github.miningxphud.core.GainCounter;
import io.github.miningxphud.core.MiningXPTracker;
import io.github.miningxphud.core.ReplyFilter;
import io.github.miningxphud.core.SessionStats;
import io.github.miningxphud.core.XPParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MiningXPHudClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("miningxphud");
	private static final long COOLDOWN_MS = 3_000;
	private static final long QUIET_MS = 1_500;

	static HUDConfig config;
	static XPParser parser;
	static final MiningXPTracker TRACKER = new MiningXPTracker();
	private static final GainCounter GAINS = new GainCounter();
	static final SessionStats SESSION = new SessionStats();

	// State of the /xpinfo request in flight. requestedAt == 0 means none.
	private static long requestedAt;
	private static long lastRequestAt;
	private static long lastMatchAt;
	private static XPParser.Reading pending = XPParser.Reading.EMPTY;
	private static final List<String> received = new ArrayList<>();
	private static int ticks;
	// When to send /xpinfo without being asked: after joining, a rank-up or a prestige. 0 means never.
	private static long autoRefreshAt;
	private static boolean joinRefreshed;
	private static BossBarParser.Badge lastBadge;
	private static final ReplyFilter FILTER = new ReplyFilter();
	// True while the latest /xpinfo is one the player did not type.
	private static boolean quiet;
	private static boolean prestigeAlerted;
	// The last /xpinfo result, to compare the server's gain with the session count.
	private static long refreshedAt;
	private static Long serverTotal;
	private static long sessionAtRefresh;

	@Override
	public void onInitializeClient() {
		config = HUDConfig.load();
		parser = config.parser();

		// Every launch, with no setting to turn it off. The result is shown once you join a world.
		AutoUpdater.start();

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("miningxphud", "hud"), new MiningHUDRenderer());

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("miningxphud", "main"));
		KeyMapping settings = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.miningxphud.settings", InputConstants.KEY_K, category));
		KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.miningxphud.toggle", InputConstants.KEY_N, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (settings.consumeClick()) {
				client.gui.setScreen(new HUDConfigScreen());
			}

			while (toggle.consumeClick()) {
				config.enabled = !config.enabled;
				config.save();
			}

			tick(client);
		});

		// An automatic /xpinfo reply is read here and kept out of chat.
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (overlay || !FILTER.hide(message.getString(), System.currentTimeMillis())) {
				return true;
			}

			DebugRecorder.text("hidden chat", message);
			onServerText(message.getString(), false);
			return false;
		});

		// Server messages only. Signed player chat is deliberately ignored.
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			DebugRecorder.text(overlay ? "action bar" : "chat", message);
			onServerText(message.getString(), overlay);
		});
		ClientReceiveMessageEvents.TITLE.register(title -> DebugRecorder.text("title", title));
		ClientReceiveMessageEvents.SUBTITLE.register(subtitle -> DebugRecorder.text("subtitle", subtitle));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			TRACKER.resetRate();

			if (config.prestige >= 0 && TRACKER.latest().prestige() == null) {
				TRACKER.accept(savedPrestige(), System.currentTimeMillis());
			}

			requestedAt = 0;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TRACKER.clear();
			autoRefreshAt = 0;
			joinRefreshed = false;
			lastBadge = null;
			serverTotal = null;
			GAINS.clear();
			requestedAt = 0;
		});

		registerCommands();
	}

	/** Called by the mixin for every boss bar the server sends or renames. */
	public static void onBossBar(String text) {
		long now = System.currentTimeMillis();
		BossBarParser.Badge badge = BossBarParser.badge(text);

		if (badge != null) {
			onBadge(badge, now);
		}

		long gained = GAINS.update(text);

		if (gained > 0) {
			TRACKER.skip(SESSION.pausedMillis(now), now);
		}

		SESSION.gain(gained, now);
		Long total = TRACKER.latest().xp();

		// Before the first /xpinfo there is no total to add to.
		if (gained > 0 && total != null && config.autoDetect) {
			TRACKER.accept(new XPParser.Reading(total + gained, null, null, null, null), now);
		}
	}

	private static void onBadge(BossBarParser.Badge badge, long now) {
		if (badge.equals(lastBadge)) {
			return;
		}

		XPParser.Reading known = TRACKER.latest();

		if (lastBadge != null && badge.prestige() > lastBadge.prestige()) {
			serverTotal = null;
			TRACKER.prestiged(lastBadge.prestige(), now);
			autoRefresh(now + 1_000);
		} else if (!joinRefreshed && known.xp() == null) {
			// The badge shows that this is the right server and that the player has loaded in.
			autoRefresh(now + 2_000);
		}

		joinRefreshed = true;
		TRACKER.badge(badge.rank(), badge.prestige(), lastBadge == null || now - refreshedAt <= 5_000);
		lastBadge = badge;
	}

	private static XPParser.Reading savedPrestige() {
		return new XPParser.Reading(null, null, null, config.prestige, null);
	}

	private static void registerCommands() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			dispatcher.register(ClientCommands.literal("xpinfo").executes(context -> {
				requestRefresh(Minecraft.getInstance(), false);
				return 1;
			}));

			dispatcher.register(ClientCommands.literal("updatexphud").executes(context -> {
				say("Checking GitHub for updates...", ChatFormatting.GRAY);
				AutoUpdater.checkNow();
				return 1;
			}));

			// Manual input and settings, for when the server does not expose a value.
			dispatcher.register(ClientCommands.literal("xphud")
					.then(ClientCommands.literal("xp").then(ClientCommands.argument("value", LongArgumentType.longArg(0)).executes(context -> {
						manual(new XPParser.Reading(LongArgumentType.getLong(context, "value"), null, null, null, null));
						return 1;
					})))
					.then(ClientCommands.literal("rank").then(ClientCommands.argument("letter", StringArgumentType.word()).executes(context -> {
						String rank = StringArgumentType.getString(context, "letter").toUpperCase(Locale.ROOT);

						if (!rank.matches("[A-Z]")) {
							say("Rank is one letter, A to Z", ChatFormatting.RED);
							return 0;
						}

						manual(new XPParser.Reading(null, null, rank, null, null));
						return 1;
					})))
					.then(ClientCommands.literal("prestige").then(ClientCommands.argument("value", IntegerArgumentType.integer(0, 40)).executes(context -> {
						config.prestige = IntegerArgumentType.getInteger(context, "value");
						config.save();
						manual(savedPrestige());
						return 1;
					})))
					.then(ClientCommands.literal("debug").executes(context -> {
						DebugRecorder.start();
						say("Recording for 30 seconds. Mine now.", ChatFormatting.GREEN);
						return 1;
					}))
					.then(ClientCommands.literal("reset").executes(context -> {
						if (SESSION.paused(System.currentTimeMillis())) {
							TRACKER.resetRate();
						}

						SESSION.reset();
						sessionAtRefresh = 0;
						say("Session reset", ChatFormatting.GREEN);
						return 1;
					}))
					.then(ClientCommands.literal("reload").executes(context -> {
						config = HUDConfig.load();
						parser = config.parser();
						say("Config reloaded", ChatFormatting.GREEN);
						return 1;
					})));
		});
	}

	private static void manual(XPParser.Reading reading) {
		TRACKER.accept(reading, System.currentTimeMillis());
		say("Value set", ChatFormatting.GREEN);
	}

	private static void autoRefresh(long when) {
		if (config.refreshOnRankUp) {
			autoRefreshAt = when;
		}
	}

	private static void requestRefresh(Minecraft client, boolean automatic) {
		long now = System.currentTimeMillis();

		if (requestedAt != 0 && quiet && !automatic) {
			// One is already on its way. Show its reply instead of sending another.
			quiet = false;
			FILTER.disarm();
			return;
		}

		if (requestedAt != 0 || !automatic && !quiet && now - lastRequestAt < COOLDOWN_MS) {
			say("Already refreshing, wait a few seconds", ChatFormatting.YELLOW);
			return;
		}

		if (client.getConnection() == null) {
			return;
		}

		requestedAt = lastRequestAt = now;
		quiet = automatic && config.quietRefresh;

		if (quiet) {
			FILTER.arm(now);
		} else {
			FILTER.disarm();
		}

		lastMatchAt = 0;
		pending = XPParser.Reading.EMPTY;
		received.clear();
		// Send the packet directly. connection.sendCommand("xpinfo") would be intercepted
		// by this same client command and loop forever.
		client.getConnection().send(new ServerboundChatCommandPacket("xpinfo"));
	}

	private static void onServerText(String text, boolean overlay) {
		XPParser.Reading reading = parser.parse(text);
		long now = System.currentTimeMillis();

		if (!overlay && XPParser.isRankUp(text)) {
			// Sent on the next tick, at most a twentieth of a second from now.
			autoRefresh(now);
		}

		if (requestedAt != 0 && !overlay) {
			if (received.size() < 40) {
				received.add(text);
			}

			if (!reading.isEmpty()) {
				pending = pending.merge(reading);
				lastMatchAt = now;

				// Apply at once when complete, so XP mined afterwards is not overwritten.
				if (pending.xp() != null && pending.toNext() != null) {
					finishRefresh(now);
				}
			}
		} else if (config.autoDetect && !reading.isEmpty()) {
			TRACKER.accept(reading, now);
		}
	}

	private static void tick(Minecraft client) {
		long now = System.currentTimeMillis();

		if (AutoUpdater.notice != null && client.player != null) {
			say(AutoUpdater.notice, ChatFormatting.GREEN);
			AutoUpdater.notice = null;
		}

		// Skips the cooldown, but never overlaps a request that is still waiting for its reply.
		if (autoRefreshAt != 0 && now >= autoRefreshAt && requestedAt == 0) {
			autoRefreshAt = 0;
			requestRefresh(client, true);
		}

		if (requestedAt != 0 && (lastMatchAt != 0 && now - lastMatchAt >= QUIET_MS
				|| now - requestedAt >= config.xpinfoTimeoutSeconds * 1000L)) {
			finishRefresh(now);
		}

		if (TRACKER.latest().xp() == null) {
			prestigeAlerted = false;
		} else if (!prestigeAlerted && client.player != null && readyToPrestige()) {
			prestigeAlerted = true;
			say("You have enough XP to prestige!", ChatFormatting.GOLD);
			client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE));
		}

		if (DebugRecorder.active() && client.level != null) {
			DebugRecorder.tick(client, sidebar(client.level.getScoreboard()));
		}

		if (DebugRecorder.finished()) {
			say("Recording finished. Send logs/latest.log", ChatFormatting.GREEN);
		}

		// Read the sidebar once a second.
		if (++ticks % 20 == 0 && config.autoDetect && requestedAt == 0 && client.level != null) {
			XPParser.Reading reading = parser.parse(sidebar(client.level.getScoreboard()));

			if (!reading.isEmpty()) {
				TRACKER.accept(reading, now);
			}
		}
	}

	private static void finishRefresh(long now) {
		requestedAt = 0;

		if (pending.xp() != null && TRACKER.isOldTotal(pending.xp(), now)) {
			// The server has not reset the total yet. Ask again shortly.
			autoRefresh(now + 3_000);
			return;
		}

		if (pending.xp() != null) {
			Long shown = TRACKER.latest().xp();
			TRACKER.accept(pending, now);
			refreshedAt = now;
			report(shown == null ? "XP stats refreshed" : String.format(Locale.ROOT,
					"XP stats refreshed. HUD had %,d, server says %,d", shown, pending.xp()), ChatFormatting.GREEN);

			// Total XP drops at prestige, so there is nothing to compare then.
			if (serverTotal != null && pending.xp() >= serverTotal) {
				report(String.format(Locale.ROOT, "Since the last refresh: server +%,d, session +%,d",
						pending.xp() - serverTotal, SESSION.xp() - sessionAtRefresh), ChatFormatting.GRAY);
			}

			serverTotal = pending.xp();
			sessionAtRefresh = SESSION.xp();
			return;
		}

		received.forEach(line -> LOGGER.info("[xpinfo reply] {}", line));
		say(received.isEmpty()
				? "No reply from the server to /xpinfo"
				: "Could not find XP in the reply. The lines are in logs/latest.log as [xpinfo reply]", ChatFormatting.RED);
	}

	private static String sidebar(Scoreboard scoreboard) {
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);

		if (objective == null) {
			return "";
		}

		StringBuilder text = new StringBuilder(objective.getDisplayName().getString());

		for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			Component name = entry.display() != null ? entry.display() : Component.literal(entry.owner());
			text.append('\n').append(PlayerTeam.formatNameForTeam(team, name).getString());
		}

		return text.toString();
	}

	static boolean readyToPrestige() {
		return config.prestigeAlert && config.xpIsPrestigeTotal && TRACKER.readyToPrestige();
	}

	/** The result of a refresh: in chat if the player asked for it, otherwise only in the log. */
	private static void report(String text, ChatFormatting color) {
		if (quiet) {
			LOGGER.info("[auto refresh] {}", text);
		} else {
			say(text, color);
		}
	}

	private static void say(String text, ChatFormatting color) {
		Minecraft.getInstance().gui.hud.getChat()
				.addClientSystemMessage(Component.literal("[XP HUD] " + text).withStyle(color));
	}
}
