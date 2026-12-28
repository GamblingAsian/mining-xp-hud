package io.github.miningxphud.core;

/** Time and XP for this game session. The clock pauses after a minute without XP. */
public final class SessionStats {
	public static final long IDLE_MS = 60_000;

	private long banked;
	private long lastGain = -1;
	private long xp;

	public void gain(long amount, long now) {
		if (amount <= 0) {
			return;
		}

		banked = activeMillis(now);
		lastGain = now;
		xp += amount;
	}

	/** Time spent mining. Zero until the first XP. */
	public long activeMillis(long now) {
		return lastGain < 0 ? 0 : banked + Math.min(Math.max(0, now - lastGain), IDLE_MS);
	}

	public boolean paused(long now) {
		return lastGain >= 0 && now - lastGain >= IDLE_MS;
	}

	/** How long the clock has been paused. Zero while it is running. */
	public long pausedMillis(long now) {
		return lastGain < 0 ? 0 : Math.max(0, now - lastGain - IDLE_MS);
	}

	public long xp() {
		return xp;
	}

	public void reset() {
		banked = 0;
		lastGain = -1;
		xp = 0;
	}

	public static String clock(long millis) {
		long s = millis / 1000;
		return s >= 3600 ? s / 3600 + "h " + s % 3600 / 60 + "m " + s % 60 + "s"
				: s >= 60 ? s / 60 + "m " + s % 60 + "s" : s + "s";
	}
}
