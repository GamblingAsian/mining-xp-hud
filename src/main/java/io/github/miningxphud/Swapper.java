package io.github.miningxphud;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/**
 * Runs in its own Java process after the game closes, because Windows will not delete a jar
 * that is in use. Uses only the JDK. Arguments: game process id, old jar, download, new jar.
 */
public final class Swapper {
	private Swapper() { }

	public static void main(String[] args) throws Exception {
		var game = ProcessHandle.of(Long.parseLong(args[0]));

		if (game.isPresent()) {
			game.get().onExit().get(2, TimeUnit.MINUTES);
		}

		Path old = Path.of(args[1]);
		Path download = Path.of(args[2]);
		Path target = Path.of(args[3]);

		for (int attempt = 0; attempt < 60; attempt++) {
			try {
				// Delete first: two copies of one mod would stop the game from starting.
				Files.deleteIfExists(old);
				Files.move(download, target, StandardCopyOption.REPLACE_EXISTING);
				return;
			} catch (java.io.IOException e) {
				Thread.sleep(500);
			}
		}
	}
}
