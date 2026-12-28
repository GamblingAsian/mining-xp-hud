package io.github.miningxphud.core;

import java.util.ArrayDeque;
import java.util.Deque;

/** Holds the latest known values and a rolling history for the XP/hour rate. */
public final class MiningXPTracker {
	private static final long MIN_SPAN_MS = 30_000;
	// How long after a prestige the server may still send the old total.
	private static final long OLD_TOTAL_MS = 20_000;

	private record Sample(long time, long gained) { }

	private final Deque<Sample> history = new ArrayDeque<>();
	private XPParser.Reading latest = XPParser.Reading.EMPTY;
	private long gained;
	private long updatedAt;
	// The last XP value used as the rate baseline. Null right after a reset or reconnect.
	private Long baseline;
	private long prestigedAt;
	// What the run before the last prestige took. 0 means there was none.
	private long oldRunXp;

	public void accept(XPParser.Reading reading, long now) {
		XPParser.Reading merged = latest.merge(reading);

		// A "required" value belongs to one rank or prestige. Drop it when that changes.
		if (reading.required() == null && (changed(latest.rank(), reading.rank())
				|| changed(latest.prestige(), reading.prestige()))) {
			merged = new XPParser.Reading(merged.xp(), null, merged.rank(), merged.prestige(), merged.toNext());
		}

		// Target = current total + amount remaining.
		if (reading.toNext() != null && merged.xp() != null) {
			merged = new XPParser.Reading(merged.xp(), merged.xp() + reading.toNext(),
					merged.rank(), merged.prestige(), reading.toNext());
		}

		latest = merged;

		if (reading.xp() == null) {
			return;
		}

		// A drop in XP is a rank-up or reset: it is not counted as negative gain.
		if (baseline != null && reading.xp() > baseline) {
			gained += reading.xp() - baseline;
		}

		baseline = reading.xp();
		updatedAt = now;
		Sample last = history.peekLast();

		if (last == null || last.gained() != gained || now - last.time() >= 5_000) {
			history.addLast(new Sample(now, gained));
		}
	}

	private static boolean changed(Object before, Object after) {
		return before != null && after != null && !before.equals(after);
	}

	/** Rank and prestige from the badge. The target belongs to one rank, so it is kept only if it is fresh. */
	public void badge(String rank, int prestige, boolean keepTarget) {
		latest = new XPParser.Reading(latest.xp(), keepTarget ? latest.required() : null, rank, prestige,
				keepTarget ? latest.toNext() : null);
	}

	/** Total XP restarts at each prestige, so the old total means nothing until the next /xpinfo. */
	public void prestiged(int from, long now) {
		var finished = ProgressionTables.nextPrestige(from);
		oldRunXp = finished == null ? 0 : finished.xpBefore();
		prestigedAt = now;
		latest = new XPParser.Reading(null, null, latest.rank(), latest.prestige(), null);
		baseline = null;
	}

	/**
	 * True when a total sent right after a prestige still belongs to the old run. It is not compared with
	 * the total on the HUD, which can be a little higher than the server's. Nobody mines half a run this fast.
	 */
	public boolean isOldTotal(long xp, long now) {
		return oldRunXp > 0 && now - prestigedAt < OLD_TOTAL_MS && xp >= oldRunXp / 2;
	}

	/** True when Total XP covers the whole A to Z run. Allows for the decimals that are cut off. */
	public boolean readyToPrestige() {
		var next = latest.prestige() == null ? null : ProgressionTables.nextPrestige(latest.prestige());
		return next != null && latest.xp() != null && latest.xp() >= next.xpBefore() - 1;
	}

	/** Leaves a break out of the rate by moving the history up to now. */
	public void skip(long pausedMs, long now) {
		if (pausedMs > 0) {
			var moved = history.stream().map(s -> new Sample(Math.min(now, s.time() + pausedMs), s.gained())).toList();
			history.clear();
			history.addAll(moved);
		}
	}

	/** XP per hour over the window, or 0 when there is not enough data to say. */
	public double xpPerHour(long now, long windowMs) {
		// Keep one sample at or before the window start as the baseline.
		while (history.size() > 1) {
			var it = history.iterator();
			it.next();

			if (it.next().time() > now - windowMs) {
				break;
			}

			history.removeFirst();
		}

		Sample first = history.peekFirst();

		if (first == null || history.peekLast().time() - first.time() < MIN_SPAN_MS) {
			return 0;
		}

		// Stale baseline with no gain inside the window means the player has stopped.
		Sample last = history.peekLast();

		if (now - last.time() > windowMs) {
			return 0;
		}

		return (gained - first.gained()) * 3_600_000.0 / (last.time() - first.time());
	}

	/** Called on reconnect or world change: keep the display, restart the rate. */
	public void resetRate() {
		history.clear();
		baseline = null;
		gained = 0;
	}

	public void clear() {
		resetRate();
		latest = XPParser.Reading.EMPTY;
		updatedAt = 0;
		oldRunXp = 0;
	}

	public XPParser.Reading latest() {
		return latest;
	}

	public long updatedAt() {
		return updatedAt;
	}
}
