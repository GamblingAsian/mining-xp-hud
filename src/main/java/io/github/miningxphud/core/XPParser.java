package io.github.miningxphud.core;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Extracts progression values from one line of server text using configurable regexes. */
public final class XPParser {
	private static final String NUMBER = "([0-9][0-9,]*(?:\\.[0-9]+)?[kKmMbB]?)";
	// Patterns are anchored to the start of the line so other players' chat cannot match.
	public static final String DEFAULT_PAIR = "(?i)^\\W*(?:mining )?(?:XP|experience)\\s*[:»-]?\\s*" + NUMBER + "\\s*/\\s*" + NUMBER;
	public static final String DEFAULT_XP = "(?i)^\\W*(?:current |total |mining |your )?(?:XP|experience)\\s*[:»-]\\s*" + NUMBER;
	public static final String DEFAULT_RANK = "(?i)^\\W*(?:current |mining |your )?rank\\s*[:»-]\\s*([a-z])\\b";
	public static final String DEFAULT_PRESTIGE = "(?i)^\\W*(?:mining )?prestige\\s*[:»-]?\\s*([0-9]+)";

	// "XP to next rank: 16,247.00" is the amount remaining, not the amount required.
	// On rank Z the server says "XP to prestige: 14,895.50" instead.
	private static final Pattern TO_NEXT = Pattern.compile("(?i)^\\W*XP to (?:next rank|prestige)\\s*:\\s*" + NUMBER);

	// The server's own announcement. Anchored, so a player quoting it does not match.
	private static final Pattern RANK_UP = Pattern.compile("(?m)^\\s*You ranked up to ");

	public static boolean isRankUp(String text) {
		return RANK_UP.matcher(text).find();
	}

	/** Any field may be null when the text did not contain it. */
	public record Reading(Long xp, Long required, String rank, Integer prestige, Long toNext) {
		public static final Reading EMPTY = new Reading(null, null, null, null, null);

		public Reading merge(Reading newer) {
			return new Reading(
					newer.xp != null ? newer.xp : xp,
					newer.required != null ? newer.required : required,
					newer.rank != null ? newer.rank : rank,
					newer.prestige != null ? newer.prestige : prestige,
					newer.toNext != null ? newer.toNext : toNext);
		}

		public boolean isEmpty() {
			return equals(EMPTY);
		}
	}

	private final Pattern pair;
	private final Pattern xp;
	private final Pattern rank;
	private final Pattern prestige;

	public XPParser(String pair, String xp, String rank, String prestige) {
		this.pair = compile(pair, DEFAULT_PAIR);
		this.xp = compile(xp, DEFAULT_XP);
		this.rank = compile(rank, DEFAULT_RANK);
		this.prestige = compile(prestige, DEFAULT_PRESTIGE);
	}

	private static Pattern compile(String custom, String fallback) {
		try {
			return Pattern.compile(custom == null || custom.isBlank() ? fallback : custom);
		} catch (PatternSyntaxException e) {
			return Pattern.compile(fallback);
		}
	}

	public Reading parse(String text) {
		Reading result = Reading.EMPTY;

		for (String raw : text.split("\n")) {
			String line = raw.replaceAll("§.", "").trim();
			Long current = null;
			Long required = null;
			Matcher m = pair.matcher(line);

			if (m.find() && m.groupCount() >= 2) {
				current = number(m.group(1));
				required = number(m.group(2));
			} else {
				m = xp.matcher(line);

				if (m.find() && m.groupCount() >= 1) {
					current = number(m.group(1));
				}
			}

			Matcher next = TO_NEXT.matcher(line);
			Long toNext = next.find() ? number(next.group(1)) : null;
			result = result.merge(new Reading(current, required, letter(rank, line), small(prestige, line), toNext));
		}

		return result;
	}

	private static String letter(Pattern pattern, String line) {
		Matcher m = pattern.matcher(line);
		return m.find() && m.groupCount() >= 1 ? m.group(1).toUpperCase(java.util.Locale.ROOT) : null;
	}

	private static Integer small(Pattern pattern, String line) {
		Matcher m = pattern.matcher(line);

		if (!m.find() || m.groupCount() < 1) {
			return null;
		}

		Long value = number(m.group(1));
		return value == null || value > 10_000 ? null : value.intValue();
	}

	/** Parses "1,999,999" or "667.9k". Returns null if it is not a number. */
	public static Long number(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}

		String s = text.replace(",", "").trim().toLowerCase(java.util.Locale.ROOT);
		long multiplier = switch (s.charAt(s.length() - 1)) {
			case 'k' -> 1_000L;
			case 'm' -> 1_000_000L;
			case 'b' -> 1_000_000_000L;
			default -> 1L;
		};

		if (multiplier != 1) {
			s = s.substring(0, s.length() - 1);
		}

		try {
			return new BigDecimal(s).multiply(BigDecimal.valueOf(multiplier)).longValue();
		} catch (NumberFormatException | ArithmeticException e) {
			return null;
		}
	}
}
