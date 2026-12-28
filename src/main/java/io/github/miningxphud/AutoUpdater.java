package io.github.miningxphud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.miningxphud.core.Versions;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Checks this mod's own GitHub releases at launch and on /updatexphud. A newer jar is downloaded,
 * checked against GitHub's SHA-256 and swapped in after the game closes.
 */
final class AutoUpdater {
	/** A message to show in chat once the player is in a world, or null. */
	static volatile String notice;

	private static final AtomicBoolean BUSY = new AtomicBoolean();
	// The update waiting for the game to close. Guarded by BUSY.
	private static volatile String staged;
	private static volatile Path stagedJar;
	private static volatile Path stagedDownload;
	private static volatile Path stagedTarget;
	private static boolean hooked;

	private AutoUpdater() { }

	/** The check at launch. Like /updatexphud, it reports what happened. */
	static void start() {
		run(false);
	}

	/** /updatexphud: always reports what happened. */
	static void checkNow() {
		run(true);
	}

	private static void run(boolean manual) {
		if (!BUSY.compareAndSet(false, true)) {
			if (manual) {
				notice = "Already checking for updates";
			}

			return;
		}

		Thread thread = new Thread(() -> {
			try {
				deleteOldHelpers();
				notice = check();
			} catch (Exception e) {
				MiningXPHudClient.LOGGER.warn("Update check failed", e);

				notice = "Update check failed. Details are in logs/latest.log";
			} finally {
				BUSY.set(false);
			}
		}, "miningxphud-update");
		thread.setDaemon(true);
		thread.start();
	}

	/** Each update runs from a temporary copy of the jar, which cannot delete itself. */
	private static void deleteOldHelpers() {
		try (var files = Files.newDirectoryStream(Path.of(System.getProperty("java.io.tmpdir")), "miningxphud-swapper*.jar")) {
			for (Path file : files) {
				try {
					Files.deleteIfExists(file);
				} catch (IOException e) {
					// Still in use. The next launch gets it.
				}
			}
		} catch (IOException | DirectoryIteratorException e) {
			MiningXPHudClient.LOGGER.warn("Could not clean up old update files", e);
		}
	}

	private static String check() throws Exception {
		Properties build = new Properties();

		try (InputStream in = AutoUpdater.class.getResourceAsStream("/miningxphud-build.properties")) {
			if (in != null) {
				build.load(in);
			}
		}

		// Filled in by GitHub Actions. Empty for a jar built anywhere else.
		String repo = build.getProperty("repo", "");

		if (!repo.matches("[\\w.-]+/[\\w.-]+")) {
			return "This jar was not built by GitHub Actions, so it cannot update itself";
		}

		var mod = FabricLoader.getInstance().getModContainer("miningxphud").orElseThrow();
		String current = mod.getMetadata().getVersion().getFriendlyString();
		Path jar = mod.getOrigin().getPaths().get(0).toAbsolutePath();
		MiningXPHudClient.LOGGER.info("Update check: version {}, jar {}, repo {}", current, jar, repo);

		if (!Files.isRegularFile(jar) || !jar.getFileName().toString().endsWith(".jar")) {
			return "Cannot find this mod's jar file";
		}

		HttpClient http = HttpClient.newBuilder()
				.followRedirects(HttpClient.Redirect.NORMAL)
				.connectTimeout(Duration.ofSeconds(10))
				.build();
		HttpResponse<String> response = http.send(
				request("https://api.github.com/repos/" + repo + "/releases/latest"),
				HttpResponse.BodyHandlers.ofString());

		if (response.statusCode() != 200) {
			// 404 also means the repository is private.
			MiningXPHudClient.LOGGER.warn("Update check got HTTP {}", response.statusCode());
			return "GitHub answered " + response.statusCode() + ". Is the repository public, with a release?";
		}

		JsonObject release = JsonParser.parseString(response.body()).getAsJsonObject();
		String latest = release.get("tag_name").getAsString().replaceFirst("^v", "");

		if (!Versions.isNewer(latest, current)) {
			return "You have the newest version (" + current + ")";
		}

		if (latest.equals(staged)) {
			return "Version " + latest + " is already downloaded. Close Minecraft to install it.";
		}

		String name = "mining-xp-hud-" + latest + ".jar";

		for (JsonElement element : release.getAsJsonArray("assets")) {
			JsonObject asset = element.getAsJsonObject();

			if (name.equals(asset.get("name").getAsString())
					&& asset.has("digest") && !asset.get("digest").isJsonNull()) {
				install(http, asset.get("browser_download_url").getAsString(),
						asset.get("digest").getAsString(), jar, jar.resolveSibling(name), latest);
				return "Version " + latest + " downloaded. Close Minecraft to install it.";
			}
		}

		MiningXPHudClient.LOGGER.warn("Release {} has no usable {}", latest, name);
		return "Release " + latest + " has no jar to download yet";
	}

	private static HttpRequest request(String url) {
		return HttpRequest.newBuilder(URI.create(url))
				.header("User-Agent", "miningxphud")
				.timeout(Duration.ofSeconds(30))
				.build();
	}

	private static void install(HttpClient http, String url, String digest, Path jar, Path target, String version)
			throws Exception {
		// ".update" is not loaded by Fabric, so a half-finished update cannot break the game.
		Path download = target.resolveSibling(target.getFileName() + ".update");
		HttpResponse<byte[]> response = http.send(request(url), HttpResponse.BodyHandlers.ofByteArray());

		if (response.statusCode() != 200) {
			throw new IllegalStateException("Download got HTTP " + response.statusCode());
		}

		String actual = "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(response.body()));

		if (!actual.equalsIgnoreCase(digest)) {
			throw new IllegalStateException("Download does not match GitHub's checksum");
		}

		Files.write(download, response.body());

		// A newer release replaces one downloaded earlier in this session.
		if (stagedDownload != null && !stagedDownload.equals(download)) {
			Files.deleteIfExists(stagedDownload);
		}

		stagedJar = jar;
		stagedDownload = download;
		stagedTarget = target;
		staged = version;

		if (!hooked) {
			hooked = true;
			Runtime.getRuntime().addShutdownHook(new Thread(AutoUpdater::swapAfterExit));
		}
	}

	private static void swapAfterExit() {
		try {
			// The helper runs from a temporary copy so that it holds no file in the mods folder.
			Path helper = Files.createTempFile("miningxphud-swapper", ".jar");
			Files.copy(stagedDownload, helper, StandardCopyOption.REPLACE_EXISTING);
			Path bin = Path.of(System.getProperty("java.home"), "bin");
			Path java = Files.exists(bin.resolve("javaw.exe")) ? bin.resolve("javaw.exe") : bin.resolve("java");
			new ProcessBuilder(java.toString(), "-cp", helper.toString(), Swapper.class.getName(),
					Long.toString(ProcessHandle.current().pid()), stagedJar.toString(), stagedDownload.toString(),
					stagedTarget.toString())
					.redirectOutput(ProcessBuilder.Redirect.DISCARD)
					.redirectError(ProcessBuilder.Redirect.DISCARD)
					.start();
		} catch (Exception e) {
			MiningXPHudClient.LOGGER.warn("Could not start the updater", e);
		}
	}
}
