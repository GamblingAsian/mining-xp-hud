package io.github.miningxphud;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** "/xphud debug": writes incoming server text to logs/latest.log for 30 seconds. */
public final class DebugRecorder {
	private static final int MAX_LINES = 1_500;
	private static final int MAX_CHARS = 3_000;
	private static final Map<String, String> LAST = new HashMap<>();
	private static long until;
	private static int lines;
	private static int packets;
	private static boolean running;

	private DebugRecorder() { }

	static void start() {
		until = System.currentTimeMillis() + 30_000;
		lines = 0;
		packets = 0;
		running = true;
		LAST.clear();
	}

	static boolean active() {
		return System.currentTimeMillis() < until && lines < MAX_LINES;
	}

	/** Chat: plain text only, so other players' hover data does not fill the log. */
	static void text(String source, Component message) {
		if (active()) {
			write(source, message.getString());
		}
	}

	/** Action bar and boss bars: also keep fonts and styles. Unchanged repeats are skipped. */
	public static void packetText(String source, Component message) {
		if (!active()) {
			return;
		}

		packets++;
		String raw = message.toString();

		if (!raw.equals(LAST.put(source, raw))) {
			write(source, message.getString());
			write(source + " raw", raw);
		}
	}

	static void tick(Minecraft client, String sidebar) {
		if (!active() || client.player == null) {
			return;
		}

		if (!sidebar.equals(LAST.put("sidebar", sidebar))) {
			write("sidebar", sidebar);
		}
	}

	/** True once, when a recording has just ended. */
	static boolean finished() {
		if (!running || active()) {
			return false;
		}

		running = false;
		write("summary", "action bar and boss bar updates seen: " + packets);
		return true;
	}

	private static void write(String source, String text) {
		lines++;
		MiningXPHudClient.LOGGER.info("[xphud-debug] {}: {}", source,
				text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text);
	}
}
