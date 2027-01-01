package io.github.miningxphud;

import io.github.miningxphud.core.LineOrder;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Up, down and show/hide buttons for each HUD line. The HUD behind the screen updates as you go. */
public final class HUDOrderScreen extends Screen {
	private static final int ROW = 18;
	private static final Map<String, String> NAMES = Map.of(
			"title", "Title", "bar", "Progress bar", "xp", "XP", "togo", "To go", "rate", "XP rate",
			"rank", "Rank | Prestige", "prestige", "XP to prestige", "prestigeEta", "Prestige ETA",
			"session", "Session time", "sessionXp", "Session XP");

	private final Screen parent;

	/** Goes back to the parent when it closes. */
	public HUDOrderScreen(Screen parent) {
		super(Component.literal("Line order"));
		this.parent = parent;
	}

	private int top() {
		return Math.max(20, (height - LineOrder.DEFAULT.size() * ROW - 24) / 2);
	}

	@Override
	protected void init() {
		HUDConfig c = MiningXPHudClient.config;
		c.lineOrder = LineOrder.normalize(c.lineOrder);

		for (int i = 0; i < c.lineOrder.size(); i++) {
			int index = i;
			int y = top() + i * ROW;
			addRenderableWidget(Button.builder(Component.literal("Up"), button -> move(index, -1))
					.pos(width / 2 + 10, y).size(36, 16).build());
			addRenderableWidget(Button.builder(Component.literal("Down"), button -> move(index, 1))
					.pos(width / 2 + 48, y).size(36, 16).build());
			String id = c.lineOrder.get(i);
			addRenderableWidget(Button.builder(Component.literal(c.hiddenLines.contains(id) ? "Show" : "Hide"), button -> {
				c.toggleLine(id);
				rebuildWidgets();
			}).pos(width / 2 + 86, y).size(36, 16).build());
		}

		addRenderableWidget(Button.builder(Component.literal("Reset"), button -> {
			c.lineOrder = LineOrder.normalize(null);
			c.hiddenLines.clear();
			rebuildWidgets();
		})
				.pos(width / 2 - 78, top() + c.lineOrder.size() * ROW + 4).size(76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
				.pos(width / 2 + 2, top() + c.lineOrder.size() * ROW + 4).size(76, 20).build());
	}

	private void move(int index, int direction) {
		LineOrder.move(MiningXPHudClient.config.lineOrder, index, direction);
		// The show/hide button belongs to the line that moved.
		rebuildWidgets();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		var order = MiningXPHudClient.config.lineOrder;
		graphics.text(font, "Line order (top to bottom)", width / 2 - 70, top() - 14, 0xFFFFFFFF, true);

		for (int i = 0; i < order.size(); i++) {
			graphics.text(font, (i + 1) + ". " + NAMES.get(order.get(i)), width / 2 - 122, top() + i * ROW + 4,
					MiningXPHudClient.config.hiddenLines.contains(order.get(i)) ? 0xFF808080 : 0xFFFFFFFF, true);
		}
	}

	@Override
	public void onClose() {
		MiningXPHudClient.config.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
