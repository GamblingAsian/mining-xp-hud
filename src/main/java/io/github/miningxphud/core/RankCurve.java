package io.github.miningxphud.core;

/**
 * Where each rank starts within the A to Z run. The server only sends the run total and the amount
 * left, so this curve was fitted to its /xpinfo replies: it is within 1 XP of all nine exact
 * totals seen at prestige 8, and scales with the prestige's own total.
 */
public final class RankCurve {
	private static final int RANKS = 26;
	private static final double[] END = new double[RANKS + 1];

	static {
		for (int i = 0; i < RANKS; i++) {
			END[i + 1] = END[i] + 1 + 8.83e-5 * Math.pow(i, 2.4);
		}
	}

	private RankCurve() { }

	/** Total XP at which the rank ending at "required" began, or null when that is not a known rank end. */
	public static Long start(long required, long runTotal) {
		for (int i = 1; i <= RANKS; i++) {
			double end = runTotal * END[i] / END[RANKS];

			// Neighbouring ranks are at least 4% apart, so this can only match one.
			if (Math.abs(end - required) <= Math.max(5, end * 0.005)) {
				// Same distance back from the server's own figure, so rank A starts at exactly 0.
				return i == 1 ? 0L : Math.round(required - (END[i] - END[i - 1]) * runTotal / END[RANKS]);
			}
		}

		return null;
	}
}
