package io.github.miningxphud;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the HUD to move it. Buttons cycle through settings. */
public final class HUDConfigScreen extends Screen {
	private static final List<String> COLORS = List.of("#4AEDD9", "#FF9A1F", "#FFD24A", "#4AD2FF", "#6BE675", "#FFFFFF");

	private boolean dragging;
	private double grabX;
	private double grabY;
	private int count;

	public HUDConfigScreen() {
		super(Component.literal("Mining XP HUD"));
	}

	@Override
	protected void init() {
		HUDConfig c = MiningXPHudClient.config;
		count = 0;

		option(() -> "HUD: " + onOff(c.enabled), () -> c.enabled = !c.enabled);
		option(() -> "Scale: " + c.scale, () -> c.scale = c.scale >= 2f ? 0.5f : c.scale + 0.25f);
		option(() -> "Background: " + c.panelOpacity + "%", () -> c.panelOpacity = (c.panelOpacity + 20) % 120);
		option(() -> "Rate window: " + c.rateWindowMinutes + "m", () -> c.rateWindowMinutes = c.rateWindowMinutes >= 60 ? 5 : c.rateWindowMinutes + 5);
		option(() -> "Accent " + c.highlightColor, () -> c.highlightColor = next(c.highlightColor));
		option(() -> "Text " + c.textColor, () -> c.textColor = next(c.textColor));
		option(() -> "Auto detect: " + onOff(c.autoDetect), () -> c.autoDetect = !c.autoDetect);
		option(() -> "Auto refresh: " + onOff(c.refreshOnRankUp), () -> c.refreshOnRankUp = !c.refreshOnRankUp);
		option(() -> "Quiet refresh: " + onOff(c.quietRefresh), () -> c.quietRefresh = !c.quietRefresh);
		option(() -> "Prestige alert: " + onOff(c.prestigeAlert), () -> c.prestigeAlert = !c.prestigeAlert);
		option(() -> "XP is run total: " + onOff(c.xpIsPrestigeTotal), () -> c.xpIsPrestigeTotal = !c.xpIsPrestigeTotal);

		int column = count % 2;
		int row = count / 2;
		addRenderableWidget(Button.builder(Component.literal("Lines: order, show, hide"), button -> {
			c.save();
			minecraft.gui.setScreen(new HUDOrderScreen(this));
		}).pos(width / 2 - 152 + column * 154, height - 188 + row * 22).size(150, 20).build());
	}

	private void option(Supplier<String> label, Runnable change) {
		int column = count % 2;
		int row = count / 2;
		count++;

		addRenderableWidget(Button.builder(Component.literal(label.get()), button -> {
			change.run();
			button.setMessage(Component.literal(label.get()));
		}).pos(width / 2 - 152 + column * 154, height - 188 + row * 22).size(150, 20).build());
	}

	private static String onOff(boolean value) {
		return value ? "on" : "off";
	}

	private static String next(String color) {
		return COLORS.get((COLORS.indexOf(color) + 1) % COLORS.size());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		graphics.text(font, "Drag the HUD to move it. Esc saves.", width / 2 - 90, height - 202, 0xFFFFFFFF, true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}

		HUDConfig c = MiningXPHudClient.config;
		double w = MiningHUDRenderer.width * MiningHUDRenderer.scale(c);
		double h = MiningHUDRenderer.height * MiningHUDRenderer.scale(c);
		int x = MiningHUDRenderer.left(c, width);
		int y = MiningHUDRenderer.top(c, height);

		if (event.x() >= x && event.x() <= x + w && event.y() >= y && event.y() <= y + h) {
			dragging = true;
			grabX = event.x() - x;
			grabY = event.y() - y;
			return true;
		}

		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		if (!dragging) {
			return super.mouseDragged(event, deltaX, deltaY);
		}

		// Stop at the edges, so the saved position is where the HUD is drawn.
		HUDConfig c = MiningXPHudClient.config;
		c.x = (int) (event.x() - grabX);
		c.y = (int) (event.y() - grabY);
		c.x = MiningHUDRenderer.left(c, width);
		c.y = MiningHUDRenderer.top(c, height);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public void onClose() {
		MiningXPHudClient.config.save();
		minecraft.gui.setScreen(null);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
