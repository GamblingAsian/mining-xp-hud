package io.github.miningxphud;

import static io.github.miningxphud.MenuHook.choice;
import static io.github.miningxphud.MenuHook.number;
import static io.github.miningxphud.MenuHook.screen;
import static io.github.miningxphud.MenuHook.toggle;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** This mod's page in the MineBounds Mod Menu. Only loaded when that mod is installed. */
public final class MenuEntry implements Supplier<Map<String, Object>> {
	private static final List<String> COLORS = List.of("#4AEDD9", "#FF9A1F", "#FFD24A", "#4AD2FF", "#6BE675", "#FFFFFF");
	private static final List<String> COLOR_NAMES = List.of("Aqua", "Orange", "Gold", "Blue", "Green", "White");

	@Override
	public Map<String, Object> get() {
		return MenuHook.page(() -> c().save(), MenuHook.hud(() -> c().enabled, MenuEntry::draw, MenuEntry::move,
				steps -> c().scale = MenuHook.resized(c().scale, steps, 0.5f, 3f)), List.of(
				toggle("Show HUD", () -> c().enabled, value -> c().enabled = value),
				screen("Lines: order, show, hide", HUDOrderScreen::new),
				number("Size", 50, 300, 5, "%", () -> Math.round(c().scale * 100), value -> c().scale = value / 100f),
				number("Background", 0, 100, 5, "%", () -> c().panelOpacity, value -> c().panelOpacity = value),
				choice("Accent color", COLOR_NAMES, () -> COLORS.indexOf(c().highlightColor),
						value -> c().highlightColor = COLORS.get(value)),
				choice("Text color", COLOR_NAMES, () -> COLORS.indexOf(c().textColor),
						value -> c().textColor = COLORS.get(value)),
				number("Rate window", 1, 60, 1, " min", () -> c().rateWindowMinutes, value -> c().rateWindowMinutes = value),
				toggle("Prestige alert", () -> c().prestigeAlert, value -> c().prestigeAlert = value),
				toggle("Auto detect", () -> c().autoDetect, value -> c().autoDetect = value),
				toggle("Auto refresh", () -> c().refreshOnRankUp, value -> c().refreshOnRankUp = value),
				toggle("Quiet refresh", () -> c().quietRefresh, value -> c().quietRefresh = value),
				toggle("XP is run total", () -> c().xpIsPrestigeTotal, value -> c().xpIsPrestigeTotal = value)));
	}

	/** Read each time, because /xphud can load the file again. */
	private static HUDConfig c() {
		return MiningXPHudClient.config;
	}

	private static float[] draw(GuiGraphicsExtractor graphics) {
		MiningHUDRenderer.extract(graphics);
		float scale = MiningHUDRenderer.scale(c());
		return new float[] {MiningHUDRenderer.left(c(), graphics.guiWidth()), MiningHUDRenderer.top(c(), graphics.guiHeight()),
				MiningHUDRenderer.width * scale, MiningHUDRenderer.height * scale};
	}

	/** Stops at the edges, so the saved position is where the HUD is drawn. */
	private static void move(double x, double y) {
		var window = Minecraft.getInstance().getWindow();
		c().x = (int) Math.round(x);
		c().y = (int) Math.round(y);
		c().x = MiningHUDRenderer.left(c(), window.getGuiScaledWidth());
		c().y = MiningHUDRenderer.top(c(), window.getGuiScaledHeight());
	}
}
