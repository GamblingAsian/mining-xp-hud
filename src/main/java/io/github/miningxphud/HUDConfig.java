package io.github.miningxphud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.miningxphud.core.LineOrder;
import io.github.miningxphud.core.XPParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Saved to config/miningxphud.json. */
public final class HUDConfig {
	public boolean enabled = true;
	// Set with /xphud prestige, because /xpinfo does not report it. -1 means not set.
	public int prestige = -1;
	public int x = 6;
	public int y = 6;
	public float scale = 1.0f;
	public String textColor = "#FFFFFF";
	public String highlightColor = "#4AEDD9";
	// 0 is fully transparent.
	public int panelOpacity = 0;
	// Top to bottom. Change it under K > Line order.
	public List<String> lineOrder = LineOrder.DEFAULT;
	// Lines turned off under K > Line order.
	public List<String> hiddenLines = new ArrayList<>();
	public int rateWindowMinutes = 10;
	// Settings from before 1.5.2, moved into hiddenLines when the config is read.
	private boolean showRemaining = true;
	private boolean showRate = true;
	private boolean showRankPrestige = true;
	public boolean autoDetect = true;
	// Send /xpinfo after joining, a rank-up or a prestige.
	public boolean refreshOnRankUp = true;
	// Keep those automatic refreshes out of chat.
	public boolean quietRefresh = true;
	// Sound, chat message and HUD color when there is enough XP to prestige.
	public boolean prestigeAlert = true;
	// Total XP counts the whole A-Z run and resets on prestige.
	public boolean xpIsPrestigeTotal = true;
	public int xpinfoTimeoutSeconds = 6;
	public String pairPattern = XPParser.DEFAULT_PAIR;
	public String xpPattern = XPParser.DEFAULT_XP;
	public String rankPattern = XPParser.DEFAULT_RANK;
	public String prestigePattern = XPParser.DEFAULT_PRESTIGE;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("miningxphud.json");
	}

	public static HUDConfig load() {
		if (Files.exists(path())) {
			try {
				HUDConfig loaded = GSON.fromJson(Files.readString(path()), HUDConfig.class);

				if (loaded != null) {
					loaded.lineOrder = LineOrder.normalize(loaded.lineOrder);
					loaded.moveOldSettings();
					return loaded;
				}
			} catch (IOException | RuntimeException e) {
				MiningXPHudClient.LOGGER.warn("Could not read the config, using defaults", e);
				HUDConfig fallback = new HUDConfig();
				fallback.lineOrder = LineOrder.normalize(null);
				return fallback; // leave the broken file in place so it can be fixed
			}
		}

		HUDConfig config = new HUDConfig();
		config.lineOrder = LineOrder.normalize(null);
		config.save();
		return config;
	}

	private void moveOldSettings() {
		hiddenLines = hiddenLines == null ? new ArrayList<>() : new ArrayList<>(hiddenLines);

		if (!showRemaining) {
			hide("togo");
		}

		if (!showRate) {
			hide("rate");
		}

		if (!showRankPrestige) {
			hide("rank");
			hide("prestige");
			hide("prestigeEta");
		}

		showRemaining = showRate = showRankPrestige = true;
	}

	private void hide(String line) {
		if (!hiddenLines.contains(line)) {
			hiddenLines.add(line);
		}
	}

	public void toggleLine(String line) {
		if (!hiddenLines.remove(line)) {
			hiddenLines.add(line);
		}
	}

	public void save() {
		try {
			Files.writeString(path(), GSON.toJson(this));
		} catch (IOException e) {
			MiningXPHudClient.LOGGER.warn("Could not save the config", e);
		}
	}

	public XPParser parser() {
		return new XPParser(pairPattern, xpPattern, rankPattern, prestigePattern);
	}

	/** "#RRGGBB" to opaque ARGB. */
	public static int color(String hex, int fallback) {
		try {
			return 0xFF000000 | Integer.parseInt(hex.replace("#", ""), 16);
		} catch (RuntimeException e) {
			return fallback;
		}
	}
}
