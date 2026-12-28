package io.github.miningxphud.core;

import java.util.regex.Pattern;

/** Picks out the server's /xpinfo reply, so that a refresh the player did not ask for stays out of chat. */
public final class ReplyFilter {
	private static final long WAIT_MS = 10_000;
	private static final long BLOCK_MS = 1_000;
	// Whole lines only. Player chat starts with a name and a colon, so it cannot match.
	private static final Pattern LINE = Pattern.compile("XP Info"
			+ "|\\W*(?:Total XP|XP to (?:next rank|prestige))\\s*:\\s*[0-9][0-9,.]*[kKmMbB]?"
			+ "|[A-Z][a-z]+ Lvl [0-9]+\\W+[0-9][0-9,.]*[kKmMbB]?\\s*/\\s*[0-9][0-9,.]*[kKmMbB]? XP(?: \\(.*\\))?");

	// Lines are hidden up to this time. 0 means none.
	private long until;
	private boolean started;
	private boolean lastHidden;

	/** Hide the next reply. */
	public void arm(long now) {
		until = now + WAIT_MS;
		started = false;
		lastHidden = false;
	}

	/** Show everything again. */
	public void disarm() {
		until = 0;
	}

	public boolean hide(String text, long now) {
		if (now >= until) {
			return false;
		}

		String line = text.replaceAll("§.", "").strip();

		// The reply has blank lines between its parts. Only those right after a hidden line belong to it.
		boolean hidden = line.isEmpty() ? lastHidden : LINE.matcher(line).matches();

		if (hidden && !started) {
			started = true;
			until = now + BLOCK_MS;
		}

		lastHidden = hidden;
		return hidden;
	}
}
