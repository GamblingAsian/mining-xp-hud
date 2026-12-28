package io.github.miningxphud.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Which HUD line is drawn where. */
public final class LineOrder {
	public static final List<String> DEFAULT = List.of(
			"title", "bar", "xp", "togo", "rate", "rank", "prestige", "prestigeEta", "session", "sessionXp");

	private LineOrder() { }

	/** Keeps the saved order, drops unknown or repeated names and adds any that are missing. */
	public static List<String> normalize(List<String> saved) {
		List<String> result = new ArrayList<>();

		if (saved != null) {
			for (String id : saved) {
				if (id != null && DEFAULT.contains(id) && !result.contains(id)) {
					result.add(id);
				}
			}
		}

		// A missing line goes after the line that precedes it by default.
		for (int i = 0; i < DEFAULT.size(); i++) {
			if (!result.contains(DEFAULT.get(i))) {
				int after = i == 0 ? -1 : result.indexOf(DEFAULT.get(i - 1));
				result.add(after + 1, DEFAULT.get(i));
			}
		}

		return result;
	}

	/** Moves one line up (-1) or down (+1). Does nothing at either end. */
	public static void move(List<String> order, int index, int direction) {
		int other = index + direction;

		if (index >= 0 && index < order.size() && other >= 0 && other < order.size()) {
			Collections.swap(order, index, other);
		}
	}
}
