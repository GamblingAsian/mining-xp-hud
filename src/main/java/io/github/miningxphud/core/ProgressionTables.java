package io.github.miningxphud.core;

import java.util.List;

/**
 * Prestige table from https://minebounds.com/wiki/ranks. xpBefore is the total XP for one
 * whole rank A to Z run, not the requirement of a single rank. No per-rank table is published.
 */
public final class ProgressionTables {
	public record Prestige(int prestige, int gems, long xpBefore) { }

	public static final int MAX_PRESTIGE = 40;

	public static final List<Prestige> PRESTIGES = List.of(
			p(1, 0, 69_999), p(2, 5_000, 107_037), p(3, 9_000, 148_940), p(4, 13_000, 196_211),
			p(5, 17_000, 249_398), p(6, 21_000, 309_099), p(7, 25_000, 375_968), p(8, 29_000, 418_522),
			p(9, 33_000, 447_977), p(10, 37_000, 479_505), p(11, 41_000, 513_246), p(12, 45_000, 549_366),
			p(13, 49_000, 588_026), p(14, 53_000, 629_408), p(15, 57_000, 673_699), p(16, 61_000, 721_111),
			p(17, 64_000, 771_858), p(18, 68_000, 826_177), p(19, 72_000, 884_320), p(20, 76_000, 946_548),
			p(21, 80_000, 1_013_160), p(22, 84_000, 1_084_458), p(23, 88_000, 1_160_772), p(24, 92_000, 1_242_465),
			p(25, 96_000, 1_329_897), p(26, 100_000, 1_423_490), p(27, 104_000, 1_523_666), p(28, 108_000, 1_630_889),
			p(29, 112_000, 1_745_657), p(30, 116_000, 1_868_505), p(31, 120_000, 1_999_999), p(32, 120_000, 1_999_999),
			p(33, 120_000, 1_999_999), p(34, 120_000, 1_999_999), p(35, 120_000, 1_999_999), p(36, 120_000, 1_999_999),
			p(37, 120_000, 1_999_999), p(38, 120_000, 1_999_999), p(39, 120_000, 1_999_999), p(40, 120_000, 1_999_999));

	private ProgressionTables() { }

	private static Prestige p(int prestige, int gems, long xpBefore) {
		return new Prestige(prestige, gems, xpBefore);
	}

	/** The row for the prestige after the current one, or null if maxed or unknown. */
	public static Prestige nextPrestige(int current) {
		return current >= 0 && current < MAX_PRESTIGE ? PRESTIGES.get(current) : null;
	}

}
