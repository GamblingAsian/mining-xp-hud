package io.github.miningxphud.core;

import java.util.Locale;

/** Percentages, time remaining and number formatting. */
public final class XPCalculator {
	private XPCalculator() { }

	/** 0..1, never above 1. */
	public static double fraction(long xp, long required) {
		return required <= 0 ? 0 : Math.max(0, Math.min(1, (double) xp / required));
	}

	/** Rounded down, so 100% only shows once the target is reached. */
	public static int percent(long xp, long required) {
		return (int) Math.floor(fraction(xp, required) * 100);
	}

	public static String eta(long remaining, double xpPerHour) {
		if (remaining <= 0) {
			return "ready";
		}

		if (xpPerHour <= 0) {
			return "(no rate yet)";
		}

		double seconds = remaining / (xpPerHour / 3600);

		if (seconds < 60) {
			return "under 1m";
		}

		long minutes = (long) Math.ceil(seconds / 60);
		return minutes < 60 ? "~" + minutes + "m" : "~" + minutes / 60 + "h " + minutes % 60 + "m";
	}

	public static String compact(long value) {
		if (value >= 999_950_000L) {
			return String.format(Locale.ROOT, "%.1fB", value / 1e9);
		}

		if (value >= 999_950L) {
			return String.format(Locale.ROOT, "%.1fM", value / 1e6);
		}

		return value >= 1_000 ? String.format(Locale.ROOT, "%.1fk", value / 1e3) : Long.toString(value);
	}

	public static String age(long millis) {
		long s = Math.max(0, millis / 1000);
		return s < 60 ? s + "s" : s < 3600 ? s / 60 + "m" : s / 3600 + "h";
	}
}
