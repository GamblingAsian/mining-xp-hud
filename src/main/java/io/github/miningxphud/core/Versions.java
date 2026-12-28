package io.github.miningxphud.core;

/** Compares dotted version numbers such as 1.10.0 and 1.9.2. */
public final class Versions {
	private Versions() { }

	public static boolean isNewer(String candidate, String current) {
		if (!candidate.matches("[0-9]+(\\.[0-9]+)*") || !current.matches("[0-9]+(\\.[0-9]+)*")) {
			return false;
		}

		String[] a = candidate.split("\\.");
		String[] b = current.split("\\.");

		for (int i = 0; i < Math.max(a.length, b.length); i++) {
			int x = i < a.length ? Integer.parseInt(a[i]) : 0;
			int y = i < b.length ? Integer.parseInt(b[i]) : 0;

			if (x != y) {
				return x > y;
			}
		}

		return false;
	}
}
