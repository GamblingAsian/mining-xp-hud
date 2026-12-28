package io.github.miningxphud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.miningxphud.core.XPParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** Runs the mod in the real client. The local server stands in for Minebounds' boss bar and /xpinfo. */
public final class MiningXPHudGameTest implements FabricClientGameTest {
	private static final String STATS = "\uF02925 / 25\uF06A100 / 100\uF02141.6%";

	/** Server messages that were let through to chat. */
	private final List<String> chat = new CopyOnWriteArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	// What the stand-in server answers to /xpinfo.
	private volatile String total;
	private volatile String left;
	private volatile int requests;
	private int popups;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> chat.add(message.getString()));
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
				dispatcher.register(Commands.literal("xpinfo").executes(command -> {
					for (String line : new String[] {"XP Info", "• Total XP: " + total, "• " + left, "",
							"Melee Lvl 2 · 120/260 XP (140 to go)"}) {
						command.getSource().sendSystemMessage(Component.literal(line));
					}
					requests++;
					return 1;
				})));

		try (TestSingleplayerContext created = context.worldBuilder().create()) {
			world = created;
			created.getConnection().waitForChunksRender();
			server("time set day");
			mining();
		}
		context.waitTicks(5);
		check("values cleared after disconnect", reading().isEmpty());
	}

	private void mining() {
		server("bossbar add test:hud \"\"");
		server("bossbar set test:hud players @a");
		total = "354,089.50";
		left = "XP to next rank: 17,650.50";
		bar("8", "V", "");
		until("automatic /xpinfo after joining", 8_000, () -> reading().xp() != null);
		sleep(1_500);
		var reading = reading();
		check("XP and target", Long.valueOf(354_089).equals(reading.xp()) && Long.valueOf(371_739).equals(reading.required()));
		check("rank and prestige", "V".equals(reading.rank()) && Integer.valueOf(8).equals(reading.prestige()));
		check("automatic reply kept out of chat", chat.stream().noneMatch(line -> line.contains("Total XP")));

		sleep(3_500);
		command("xpinfo");
		until("typed /xpinfo is shown", 4_000, () -> chat.stream().anyMatch(line -> line.contains("Total XP")));
		sleep(500);
		context.takeScreenshot("xpinfo");

		// 40 XP every 2 seconds is 72,000 an hour.
		long before = reading().xp();
		long session = MiningXPHudClient.SESSION.xp();
		for (int i = 0; i < 18; i++) {
			popup("8", "V", 40);
			sleep(2_000);
		}
		check("popups added to XP, got +" + (reading().xp() - before), reading().xp() - before == 720);
		check("popups added to session", MiningXPHudClient.SESSION.xp() - session == 720);
		double rate = MiningXPHudClient.TRACKER.xpPerHour(System.currentTimeMillis(), 600_000);
		check("XP rate near 72k/h, got " + Math.round(rate), rate > 55_000 && rate < 90_000);
		clearChat();
		context.takeScreenshot("rate");

		int asked = requests;
		total = "371,800.00";
		left = "XP to next rank: 18,578.00";
		bar("8", "W", "");
		server("tellraw @a \"          You ranked up to W.\"");
		until("refresh after rank-up", 5_000, () -> requests > asked && reading().xp() == 371_800);
		sleep(500);
		check("new rank", "W".equals(reading().rank()) && reading().required() == 390_378);

		key(InputConstants.KEY_K);
		context.waitForScreen(HUDConfigScreen.class);
		context.waitTicks(3);
		context.takeScreenshot("settings");
		drag(MiningXPHudClient.config.x + 10, MiningXPHudClient.config.y + 10, 210, 60);
		check("HUD dragged to " + MiningXPHudClient.config.x + "," + MiningXPHudClient.config.y,
				Math.abs(MiningXPHudClient.config.x - 200) <= 2 && Math.abs(MiningXPHudClient.config.y - 50) <= 2);
		context.clickScreenButton("Lines: order, show, hide");
		context.waitForScreen(HUDOrderScreen.class);
		context.waitTicks(3);
		context.takeScreenshot("lines");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(HUDConfigScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
		check("position saved", json("miningxphud.json").get("x").getAsInt() == MiningXPHudClient.config.x);
		key(InputConstants.KEY_N);
		check("N hides the HUD", !MiningXPHudClient.config.enabled);
		key(InputConstants.KEY_N);
		check("N shows it again", MiningXPHudClient.config.enabled);

		sleep(3_500);
		total = "447,970.00";
		left = "XP to prestige: 7.00";
		bar("8", "Z", "");
		command("xpinfo");
		until("rank Z reply", 4_000, () -> reading().xp() == 447_970);
		check("not ready at 447,970", !MiningXPHudClient.readyToPrestige());
		popup("8", "Z", 10);
		until("ready to prestige", 2_000, MiningXPHudClient::readyToPrestige);
		sleep(500);
		context.takeScreenshot("prestige-ready");

		// The server still sends the old total at first, 10 below the HUD's, so the mod must ask again.
		int askedBefore = requests;
		bar("9", "A", "");
		until("asked after prestige", 5_000, () -> requests > askedBefore);
		total = "20.00";
		left = "XP to next rank: 17,370.00";
		until("new run after a late server total", 12_000, () -> Long.valueOf(20).equals(reading().xp()));
		check("prestige 9 A", Integer.valueOf(9).equals(reading().prestige()) && !MiningXPHudClient.readyToPrestige());
		sleep(500);
		clearChat();
		context.takeScreenshot("new-run");

		// Two digits, with spacing between them. This was once read as prestige 0.
		int askedAtNine = requests;
		total = "76,406.00";
		left = "XP to next rank: 16,746.00";
		bar("1\uF0020", "E", "");
		until("refresh at prestige 10", 8_000, () -> requests > askedAtNine && Long.valueOf(76_406).equals(reading().xp()));
		sleep(500);
		check("prestige 10 E", Integer.valueOf(10).equals(reading().prestige()) && "E".equals(reading().rank()));
		check("not ready to prestige at 10 E", !MiningXPHudClient.readyToPrestige());
		clearChat();
		context.takeScreenshot("prestige-10");
	}

	private static XPParser.Reading reading() {
		return MiningXPHudClient.TRACKER.latest();
	}

	private void bar(String prestige, String rank, String popup) {
		server("bossbar set test:hud name \"1\uF015\uEFCC\uE004" + prestige + "\uF002-\uF002" + rank + "\uF06E2.01K"
				+ STATS + popup + "\"");
		world.getConnection().waitForClientboundPackets();
		context.waitTicks(2);
	}

	/** A popup with its own icon, as a different block gives. */
	private void popup(String prestige, String rank, int xp) {
		String icon = popups++ % 2 == 0 ? "\uDB81\uDF96" : "\uDB81\uDF46";
		bar(prestige, rank, "\uF044" + icon + "+" + xp + "\u200AXP");
	}

	private void drag(double fromX, double fromY, double toX, double toY) {
		double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
		context.getInput().setCursorPos(fromX * scale, fromY * scale);
		context.waitTick();
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.getInput().setCursorPos((fromX + toX) / 2 * scale, (fromY + toY) / 2 * scale);
		context.waitTick();
		context.getInput().setCursorPos(toX * scale, toY * scale);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private void key(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(3);
	}

	private void command(String command) {
		context.runOnClient(client -> client.player.connection.sendCommand(command));
		context.waitTicks(2);
	}

	private void server(String command) {
		world.getServer().runCommand(command);
	}

	private void clearChat() {
		context.runOnClient(client -> {
			client.gui.hud.getChat().clearMessages(false);
			client.gui.toastManager().clear();
		});
	}

	private static JsonObject json(String file) {
		try {
			return JsonParser.parseString(Files.readString(
					FabricLoader.getInstance().getConfigDir().resolve(file))).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The mod times things with the real clock, which test ticks do not follow. */
	private void sleep(long millis) {
		long end = System.currentTimeMillis() + millis;
		while (System.currentTimeMillis() < end) {
			context.waitTick();
		}
	}

	private void until(String what, long millis, BooleanSupplier done) {
		long end = System.currentTimeMillis() + millis;
		while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
			context.waitTick();
		}
		check(what, done.getAsBoolean());
	}

	private static void check(String what, boolean ok) {
		if (!ok) {
			throw new AssertionError(what);
		}
		MiningXPHudClient.LOGGER.info("[test] {} OK", what);
	}
}
