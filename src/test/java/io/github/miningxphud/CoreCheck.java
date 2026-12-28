package io.github.miningxphud;

import io.github.miningxphud.core.BossBarParser;
import io.github.miningxphud.core.GainCounter;
import io.github.miningxphud.core.LineOrder;
import io.github.miningxphud.core.MiningXPTracker;
import io.github.miningxphud.core.ProgressionTables;
import io.github.miningxphud.core.RankCurve;
import io.github.miningxphud.core.ReplyFilter;
import io.github.miningxphud.core.SessionStats;
import io.github.miningxphud.core.Versions;
import io.github.miningxphud.core.XPCalculator;
import io.github.miningxphud.core.XPParser;

public final class CoreCheck {
	public static void main(String[] args) {
		var rows = ProgressionTables.PRESTIGES;
		check(rows.size() == 40, "40 prestige rows");

		for (int i = 0; i < rows.size(); i++) {
			check(rows.get(i).prestige() == i + 1, "row order " + i);
			check(i == 0 || rows.get(i).xpBefore() >= rows.get(i - 1).xpBefore(), "XP never decreases " + i);
		}

		check(ProgressionTables.nextPrestige(0).xpBefore() == 69_999, "first prestige");
		check(ProgressionTables.nextPrestige(17).gems() == 68_000, "prestige 18 cost");
		check(ProgressionTables.nextPrestige(40) == null, "cap");

		// The wiki's own cumulative totals must agree with the rows.
		long[][] totals = {{5, 771_585, 44_000}, {10, 2_800_000, 189_000}, {20, 9_900_000, 775_000},
				{30, 23_900_000, 1_755_000}, {40, 43_900_000, 2_955_000}};

		for (long[] total : totals) {
			var upTo = rows.subList(0, (int) total[0]);
			long xpSum = upTo.stream().mapToLong(ProgressionTables.Prestige::xpBefore).sum();
			check(Math.abs(xpSum - total[1]) <= (total[0] == 5 ? 0 : 50_000), "XP total " + total[0]);
			check(upTo.stream().mapToLong(ProgressionTables.Prestige::gems).sum() == total[2], "gem total " + total[0]);
		}

		var parser = new XPParser(null, null, null, null);
		check(parser.parse("Rank Progress").isEmpty(), "HUD title is not a rank");
		var reading = parser.parse("§6Mining XP: 667.9k / 670.4k\nRank: g\nPrestige: 3");
		check(reading.xp() == 667_900 && reading.required() == 670_400, "pair");
		check(reading.rank().equals("G") && reading.prestige() == 3, "rank and prestige");
		check(parser.parse("XP: 1,999,999").xp() == 1_999_999, "commas");
		check(parser.parse("<Bob> XP: 5").isEmpty(), "player chat ignored");
		check(parser.parse("+12 XP").isEmpty(), "gain popups ignored");

		// The exact /xpinfo output from the server, one chat message per line.
		var seen = XPParser.Reading.EMPTY;

		for (String line : new String[] {"XP Info", "▪ Total XP: 0.00", "▪ XP to next rank: 16,247.00",
				"Melee Lvl 2 · 120/260 XP (140 to go)", "Hunting Lvl 1 · 108/113 XP (5 to go)"}) {
			seen = seen.merge(parser.parse(line));
		}

		check(seen.xp() == 0 && seen.toNext() == 16_247, "xpinfo lines");
		check(seen.required() == null, "skill lines ignored");
		var server = new MiningXPTracker();
		server.accept(seen, 0);
		check(server.latest().required() == 16_247, "target");
		server.accept(parser.parse("▪ Total XP: 1,000.50\n▪ XP to next rank: 15,246.50"), 60_000);
		check(server.latest().required() == 16_246 && server.latest().xp() == 1_000, "decimals");
		check(Math.round(server.xpPerHour(300_000, 600_000)) == 60_000, "rate holds between refreshes");

		check(XPCalculator.percent(1_999_998, 1_999_999) == 99, "no early 100%");
		check(XPCalculator.percent(5, 2) == 100, "capped");
		check(XPCalculator.compact(2_500).equals("2.5k"), "k");
		check(XPCalculator.compact(999_999).equals("1.0M"), "M");

		var tracker = new MiningXPTracker();
		tracker.accept(xp(1_000), 0);
		check(tracker.xpPerHour(10_000, 600_000) == 0, "too early for a rate");
		tracker.accept(xp(2_000), 60_000);
		check(Math.round(tracker.xpPerHour(60_000, 600_000)) == 60_000, "rate");
		tracker.accept(xp(0), 90_000);
		tracker.accept(xp(500), 120_000);
		check(Math.round(tracker.xpPerHour(120_000, 600_000)) == 45_000, "reset is not negative gain");
		check(tracker.xpPerHour(2_000_000, 600_000) == 0, "idle");

		// Boss bar text as recorded in game.
		var gains = new GainCounter();
		String hud = "\uF029" + "25 / 25\uF06A100 / 100\uF021" + "41.6%";
		String pop = "\uF044\uDB81\uDF96+10\u200AXP";
		String pop2 = "\uF021\uDB81\uDF46+10\u200AXP";
		check(gains.update(hud + pop) == 0, "first bar is the baseline");
		check(gains.update(hud + pop) == 0, "resent popup not counted");
		check(gains.update(hud + pop + pop2) == 10, "new popup");
		check(gains.update(hud.replace("41.6", "60") + pop2) == 0, "turbo percent ignored");
		check(gains.update(hud + "\uF07CSpecimen Case | +18 XP Earned" + pop2) == 0, "enchant line not added");
		check(gains.update(hud + "\uF07C\u1D1B\u1D1C\u0274\u1D07\u0280 | +1,296 XP over 12s" + pop2) == 0, "tuner not added");

		check(XPParser.isRankUp("          You ranked up to \uA8F6."), "rank-up message");
		check(!XPParser.isRankUp("Bob: You ranked up to B"), "player chat is not a rank-up");

		check(Versions.isNewer("1.10.0", "1.9.2") && !Versions.isNewer("1.3.0", "1.3.0")
				&& !Versions.isNewer("1.2.0", "1.3.0"), "versions");

		var badge = BossBarParser.badge("1\uF015\uEFCC\uE004" + "8\uF002-\uF002A\uF06E2.01K");
		check(badge != null && badge.prestige() == 8 && badge.rank().equals("A"), "badge");

		// From prestige 10 on there are two digits, with or without spacing between them.
		for (String ten : new String[] {"10", "1\uF0020"}) {
			badge = BossBarParser.badge("1\uF015\uEFCC\uE004" + ten + "\uF002-\uF002E\uF06E29.5K");
			check(badge != null && badge.prestige() == 10 && badge.rank().equals("E"), "prestige 10 badge");
		}

		badge = BossBarParser.badge("1\uF015\uEFCC\uE004" + "0\uF002-\uF002E\uF06E2.01K");
		check(badge != null && badge.prestige() == 0, "skill level is not part of prestige 0");

		// Figures from the game at prestige 10, rank E. 76,406 is enough for prestige 1 but not for 11.
		var ten = new MiningXPTracker();
		ten.badge("E", 10, true);
		ten.accept(parser.parse("Total XP: 76,406.00\nXP to next rank: 16,746.00"), 0);
		check(!ten.readyToPrestige() && ten.latest().required() == 93_152, "prestige 10 is not ready");
		check(RankCurve.start(93_152, 513_246) != null, "prestige 10 rank E");

		var session = new SessionStats();
		check(session.activeMillis(5_000) == 0 && !session.paused(5_000), "session not started");
		session.gain(10, 100_000);
		session.gain(10, 130_000);
		check(session.activeMillis(130_000) == 30_000 && session.xp() == 20, "session counts");
		check(session.paused(190_000) && session.activeMillis(600_000) == 90_000, "pauses after a minute");
		session.gain(5, 600_000);
		check(session.activeMillis(610_000) == 100_000 && !session.paused(610_000), "resumes");
		check(SessionStats.clock(3_725_000).equals("1h 2m 5s"), "clock");

		var order = LineOrder.normalize(java.util.List.of("session", "xp", "xp", "gone"));
		check(order.size() == LineOrder.DEFAULT.size() && order.indexOf("session") < order.indexOf("xp"), "saved order kept");
		check(LineOrder.normalize(null).equals(LineOrder.DEFAULT), "default order");
		LineOrder.move(order, 0, -1);
		String first = order.get(0);
		LineOrder.move(order, 0, 1);
		check(order.get(1).equals(first), "move down");
		// Prestige ETA from the figures in the game log: 390,546 of 447,977 at 100k an hour.
		check(XPCalculator.eta(447_977 - 390_546, 100_000).equals("~35m"), "prestige eta");

		// Rank Z, as /xpinfo printed it in game.
		var z = new MiningXPTracker();
		z.accept(parser.parse("▪ Total XP: 433,081.50").merge(parser.parse("▪ XP to prestige: 14,895.50")), 0);
		check(z.latest().toNext() == 14_895 && z.latest().required() == 447_976, "rank Z target");

		// Prestige: the old total goes, the rate survives, and the new run starts from the reply.
		var run = new MiningXPTracker();
		run.badge("Z", 8, true);
		run.accept(parser.parse("Total XP: 440,000\nXP to prestige: 7,977"), 0);
		run.accept(xp(447_977), 60_000);
		run.prestiged(8, 60_000);
		run.badge("A", 9, false);
		check(run.latest().xp() == null && run.latest().required() == null && run.latest().prestige() == 9, "prestige clears the run");
		double before = run.xpPerHour(60_000, 600_000);
		run.accept(parser.parse("Total XP: 20\nXP to next rank: 17,000"), 61_000);
		check(run.latest().xp() == 20 && run.latest().required() == 17_020, "new run");
		check(before > 0 && run.xpPerHour(61_000, 600_000) > 0, "rate survives prestige");
		run.badge("B", 9, true);
		check(run.latest().required() == 17_020, "late badge keeps a fresh target");
		run.badge("C", 9, false);
		check(run.latest().required() == null, "new rank drops the target");

		// A 30 minute break is left out of the rate, apart from the first minute.
		var rest = new MiningXPTracker();
		var clock = new SessionStats();
		rest.accept(xp(0), 0);
		rest.accept(xp(4_000), 120_000);
		clock.gain(4_000, 120_000);
		check(clock.pausedMillis(150_000) == 0 && clock.pausedMillis(1_920_000) == 1_740_000, "paused time");
		rest.skip(clock.pausedMillis(1_920_000), 1_920_000);
		rest.accept(xp(4_100), 1_920_000);
		check(Math.round(rest.xpPerHour(1_920_000, 600_000)) == 82_000, "break left out of the rate");

		// Rank ends the server reported at prestige 8, in neighbouring pairs: one rank's end is the next one's start.
		long[][] ranks = {{0, 16_247}, {16_247, 32_496}, {65_018, 81_305}, {353_354, 371_740}, {371_740, 390_378},
				{390_378, 409_286}};

		for (long[] rank : ranks) {
			Long start = RankCurve.start(rank[1], 447_977);
			check(start != null && Math.abs(start - rank[0]) <= 2, "rank start " + rank[0]);
		}

		check(RankCurve.start(447_976, 447_977) != null, "rank Z");
		check(Math.abs(RankCurve.start(264_900, 479_505) - 246_614) <= 50, "prestige 9 rank O");
		check(RankCurve.start(257_000, 479_505) == null, "not a rank end");

		// The reply as logged in game, with other chat in the middle of it.
		var filter = new ReplyFilter();
		String[] reply = {"XP Info", "• Total XP: 354,089.50", "• XP to next rank: 17,650.50", "",
				"Melee Lvl 2 · 120/260 XP (140 to go)", "", "Hunting Lvl 1 · 108/113 XP (5 to go)"};

		for (String line : reply) {
			check(!filter.hide(line, 0), "typed /xpinfo is shown");
		}

		filter.arm(0);
		check(!filter.hide("          You ranked up to B.", 10) && !filter.hide("      ", 11), "rank-up message shown");

		for (String line : reply) {
			check(filter.hide(line, 100), "hidden: " + line);
			check(!filter.hide("Bob: Total XP: 5", 100) && !filter.hide("Bob reached Prestige 3", 100), "chat shown");
			filter.hide(reply[0], 100);
		}

		check(filter.hide("• XP to prestige: 14,895.50", 100), "rank Z line hidden");
		check(!filter.hide("XP Info", 1_200), "only one reply");
		filter.arm(2_000);
		filter.disarm();
		check(!filter.hide("XP Info", 2_001), "disarmed");

		var near = new MiningXPTracker();
		near.badge("Z", 8, true);
		check(!near.readyToPrestige(), "no XP yet");
		near.accept(xp(447_970), 0);
		check(!near.readyToPrestige(), "not quite");
		near.accept(xp(447_980), 1);
		check(near.readyToPrestige(), "ready");
		near.prestiged(8, 1_000);
		near.badge("A", 9, false);
		check(!near.readyToPrestige(), "new run");

		// The HUD had 447,980 at the prestige. A late reply with the old total can be just below that.
		check(near.isOldTotal(447_970, 3_000) && near.isOldTotal(447_980, 3_000), "old total after a prestige");
		check(!near.isOldTotal(20, 3_000), "new total after a prestige");
		check(!near.isOldTotal(300_000, 3_600_000), "far into the new run");
		check(!new MiningXPTracker().isOldTotal(447_970, 3_000), "no prestige yet");

		System.out.println("Core checks passed");
	}

	private static XPParser.Reading xp(long value) {
		return new XPParser.Reading(value, null, null, null, null);
	}

	private static void check(boolean ok, String name) {
		if (!ok) {
			throw new AssertionError(name);
		}
	}
}
