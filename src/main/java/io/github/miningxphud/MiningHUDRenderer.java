package io.github.miningxphud;

import static io.github.miningxphud.core.XPCalculator.compact;

import io.github.miningxphud.core.ProgressionTables;
import io.github.miningxphud.core.RankCurve;
import io.github.miningxphud.core.SessionStats;
import io.github.miningxphud.core.XPCalculator;
import io.github.miningxphud.core.XPParser;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class MiningHUDRenderer implements HudElement {
	private static final int LINE = 10;
	private static final int PAD = 4;
	private static final int READY = 0xFFFFD24A;
	private static double shownFraction;
	private static long lastFrame;
	// The text is rebuilt a few times a second, not every frame.
	private static final long TEXT_MS = 200;
	private static Map<String, String> lines = Map.of();
	private static double target;
	private static long builtAt;
	private static ItemStack icon;

	/** Size of the panel in unscaled pixels, used by the drag screen. */
	static int width = 130;
	static int height = 70;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		if (MiningXPHudClient.config.enabled && !MenuHook.moving()) {
			extract(graphics);
		}
	}

	static void extract(GuiGraphicsExtractor graphics) {
		HUDConfig config = MiningXPHudClient.config;
		long now = System.currentTimeMillis();

		if (now - builtAt >= TEXT_MS || now < builtAt) {
			builtAt = now;
			build(config, now);
		}

		// Ease the bar toward its target, independent of frame rate.
		double step = 1 - Math.exp(-(now - lastFrame) / 200.0);
		shownFraction = target < shownFraction ? target : shownFraction + (target - shownFraction) * step;
		lastFrame = now;

		draw(graphics, config, lines);
	}

	private static void build(HUDConfig config, long now) {
		var session = MiningXPHudClient.SESSION;
		boolean paused = session.paused(now);
		XPParser.Reading data = MiningXPHudClient.TRACKER.latest();
		// Not asked for while paused: the history is needed when mining starts again.
		double rate = paused ? 0
				: MiningXPHudClient.TRACKER.xpPerHour(now, Math.max(1, config.rateWindowMinutes) * 60_000L);

		ProgressionTables.Prestige nextPrestige = data.prestige() == null ? null : ProgressionTables.nextPrestige(data.prestige());

		Long required = data.required();

		// Progress within this rank only. If its start is unknown, 0 shows the whole run instead.
		Long start = required == null || nextPrestige == null || !config.xpIsPrestigeTotal ? null
				: RankCurve.start(required, nextPrestige.xpBefore());
		long from = start == null ? 0 : start;
		long rankXp = data.xp() == null ? 0 : Math.max(0, data.xp() - from);
		long rankSize = required == null ? 0 : required - from;

		// Text for each line that currently has something to show.
		Map<String, String> text = new HashMap<>();

		if (data.xp() == null) {
			text.put("xp", "No XP data yet");
		} else if (required == null) {
			text.put("xp", "XP: " + compact(data.xp()));
			text.put("togo", data.prestige() != null && data.prestige() >= ProgressionTables.MAX_PRESTIGE
					? "Max prestige" : "Rank XP needed unknown");
		} else {
			text.put("xp", "XP: " + compact(rankXp) + " / " + compact(rankSize)
					+ " (" + XPCalculator.percent(rankXp, rankSize) + "%)");

			long remaining = Math.max(0, required - data.xp());
			text.put("togo", "To go " + compact(remaining) + " " + eta(remaining, rate, paused));
		}

		text.put("rate", "XP rate " + (paused ? "-- (paused)" : rate > 0 ? compact(Math.round(rate)) + "/h" : "--"));

		text.put("rank", "Rank " + (data.rank() == null ? "?" : data.rank())
				+ " | Prestige " + (data.prestige() == null ? "?" : data.prestige()));

		if (nextPrestige != null) {
			boolean known = config.xpIsPrestigeTotal && data.xp() != null;
			text.put("prestige", known
					? "P" + nextPrestige.prestige() + ": "
							+ compact(Math.max(0, nextPrestige.xpBefore() - data.xp())) + " to go ("
							+ XPCalculator.percent(data.xp(), nextPrestige.xpBefore()) + "%)"
					: "P" + nextPrestige.prestige() + " run: " + compact(nextPrestige.xpBefore()) + " XP A-Z");

			if (known) {
				// Total XP counts the whole run, so what is left of it over the current rate.
				long left = Math.max(0, nextPrestige.xpBefore() - data.xp());
				text.put("prestigeEta", "Prestige ETA " + eta(left, rate, paused));
			}
		}

		text.put("session", "Session " + SessionStats.clock(session.activeMillis(now)) + (paused ? " (paused)" : ""));
		text.put("sessionXp", "Session XP " + compact(session.xp()));

		target = data.xp() == null || required == null ? 0 : XPCalculator.fraction(rankXp, rankSize);
		lines = text;
	}

	private static String eta(long remaining, double rate, boolean paused) {
		return paused && remaining > 0 ? "(paused)" : XPCalculator.eta(remaining, rate);
	}

	/** Where the HUD is really drawn: a saved position past the edge is pulled back in. */
	static int left(HUDConfig config, int screenWidth) {
		return Math.clamp(config.x, 0, Math.max(0, screenWidth - (int) (width * scale(config))));
	}

	static int top(HUDConfig config, int screenHeight) {
		return Math.clamp(config.y, 0, Math.max(0, screenHeight - (int) (height * scale(config))));
	}

	static float scale(HUDConfig config) {
		return Math.clamp(config.scale, 0.5f, 3f);
	}

	private static int rowHeight(String id) {
		return id.equals("title") ? 11 : id.equals("bar") ? 7 : LINE;
	}

	private static void draw(GuiGraphicsExtractor graphics, HUDConfig config, Map<String, String> lines) {
		Font font = Minecraft.getInstance().font;
		boolean ready = MiningXPHudClient.readyToPrestige();
		String title = ready ? "Ready to prestige!" : "Rank Progress";
		int accent = ready ? READY : HUDConfig.color(config.highlightColor, 0xFF4AEDD9);
		int text = HUDConfig.color(config.textColor, 0xFFFFFFFF);
		int background = (Math.clamp(config.panelOpacity, 0, 100) * 255 / 100) << 24 | 0x141414;

		int inner = font.width(title) + 12;
		int content = 0;

		for (String id : config.lineOrder) {
			if (config.hiddenLines.contains(id)) {
				continue;
			}

			String line = lines.get(id);

			if (line != null) {
				inner = Math.max(inner, font.width(line));
			}

			if (line != null || id.equals("title") || id.equals("bar")) {
				content += rowHeight(id);
			}
		}

		width = inner + PAD * 2;
		height = PAD + content + PAD;

		float scale = scale(config);
		int x = left(config, graphics.guiWidth());
		int y = top(config, graphics.guiHeight());

		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);

		graphics.fill(0, 0, width, height, background);

		int row = PAD;

		for (String id : config.lineOrder) {
			if (config.hiddenLines.contains(id)) {
				continue;
			}

			if (id.equals("title")) {
				if (icon == null) {
					icon = new ItemStack(Items.IRON_PICKAXE);
				}

				// Pickaxe icon at half size.
				graphics.pose().pushMatrix();
				graphics.pose().translate(PAD, row);
				graphics.pose().scale(0.5f, 0.5f);
				graphics.item(icon, 0, 0);
				graphics.pose().popMatrix();
				graphics.text(font, title, PAD + 11, row, accent, true);
			} else if (id.equals("bar")) {
				graphics.fill(PAD, row + 1, width - PAD, row + 5, 0xFF3A3A3A);
				graphics.fill(PAD, row + 1, PAD + (int) Math.round((width - PAD * 2) * shownFraction), row + 5, accent);
			} else if (lines.containsKey(id)) {
				graphics.text(font, lines.get(id), PAD, row, text, true);
			} else {
				continue;
			}

			row += rowHeight(id);
		}

		graphics.pose().popMatrix();
	}
}
