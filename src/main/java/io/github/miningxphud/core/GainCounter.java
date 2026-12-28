package io.github.miningxphud.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts XP from the pickaxe popups on the HUD boss bar. Enchant lines such as Tuner and
 * Specimen Case are not added: the popups already include their XP. The bar is resent many
 * times with the same popups on it, so only new ones are counted.
 */
public final class GainCounter {
	// Entries are separated by spacing characters from the basic private-use area.
	private static final Pattern SEPARATOR = Pattern.compile("[\\uE000-\\uF8FF]+");
	// Pickaxe popup: icon, then "+10 XP" with a hair space.
	private static final Pattern POPUP = Pattern.compile(
			"^[\\x{F0000}-\\x{10FFFD}]+\\+([0-9][0-9,]*(?:\\.[0-9]+)?[kKmM]?)[\\s\\u200A]*XP$");

	private record Entry(String key, long xp) { }

	// Null until the first bar is seen: what is already on it may have been counted by /xpinfo.
	private List<Entry> popups;

	/** XP that appeared since the previous call. */
	public long update(String bar) {
		if (!bar.contains(" / ")) {
			return 0;
		}

		List<Entry> current = new ArrayList<>();

		for (String part : SEPARATOR.split(bar)) {
			Matcher m = POPUP.matcher(part);

			if (m.find()) {
				current.add(new Entry(part, XPParser.number(m.group(1))));
			}
		}

		long gained = 0;

		if (popups != null) {
			// Popups are added at the end and leave from the front.
			for (Entry entry : current.subList(overlap(popups, current), current.size())) {
				gained += entry.xp();
			}
		}

		popups = current;
		return gained;
	}

	/** Length of the longest end of "first" that is also the start of "second". */
	private static int overlap(List<Entry> first, List<Entry> second) {
		for (int n = Math.min(first.size(), second.size()); n > 0; n--) {
			if (first.subList(first.size() - n, first.size()).equals(second.subList(0, n))) {
				return n;
			}
		}

		return 0;
	}

	public void clear() {
		popups = null;
	}
}
