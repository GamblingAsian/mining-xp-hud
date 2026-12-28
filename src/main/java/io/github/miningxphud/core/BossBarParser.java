package io.github.miningxphud.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the server's HUD boss bars. Spacing and icons are private-use characters. */
public final class BossBarParser {
	// The pickaxe badge, such as 8-A: prestige 8, rank A. The two digits of 10 and up can have spacing
	// (F0xx) between them. Icons are outside that range, so the skill level before the badge is not joined on.
	private static final Pattern BADGE = Pattern.compile(
			"(?<![0-9.])([0-9](?:[\\uF000-\\uF0FF]*[0-9])?)[\\uE000-\\uF8FF]*-[\\uE000-\\uF8FF]*([A-Z])(?![A-Za-z])");

	public record Badge(int prestige, String rank) { }

	private BossBarParser() { }

	public static Badge badge(String text) {
		Matcher m = BADGE.matcher(text);

		if (!m.find()) {
			return null;
		}

		int prestige = Integer.parseInt(m.group(1).replaceAll("[^0-9]", ""));
		return prestige <= ProgressionTables.MAX_PRESTIGE ? new Badge(prestige, m.group(2)) : null;
	}
}
