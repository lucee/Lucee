package lucee.loader.engine.mvn;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import lucee.loader.util.Util;

/**
 * the default Maven repositories of the loader (same as lucee.runtime.config.maven.MavenUpdateProvider of the core), used
 * by the bundle provider. LDEV-7015: the core download (getCore) is gone, the core is part of the Lucee jar.
 */
public final class MavenUpdateProvider {

	private static final String DEFAULT_REPOSITORY_SNAPSHOT = "https://central.sonatype.com/repository/maven-snapshots/";
	private static final String DEFAULT_REPOSITORY_RELEASES = "https://repo1.maven.org/maven2/";
	// same default as lucee.runtime.config.maven.MavenUpdateProvider (core)
	private static final String DEFAULT_REPOSITORY_MIXED = "https://maven.lucee-services.com/";

	public static final String DEFAULT_GROUP = "org.lucee";
	public static final String DEFAULT_ARTIFACT = "lucee";

	private static String[] defaultRepositoryReleases;
	private static String[] defaultRepositorySnapshots;
	private static String[] defaultRepositoryMixed;

	private MavenUpdateProvider() {
	}

	public static String getDefaultRepositoryReleases() {
		return getDefaultRepositoriesReleases()[0];
	}

	public static String getDefaultRepositorySnapshots() {
		return getDefaultRepositoriesSnapshots()[0];
	}

	/**
	 * repositories used for release versions, the release repositories (lucee.mvn.repo.releases) followed
	 * by the mixed repositories (lucee.mvn.repo.mixed), same as the core
	 */
	public static String[] getDefaultRepositoriesReleases() {
		if (defaultRepositoryReleases == null) {
			defaultRepositoryReleases = readReposFromEnvVar("lucee.mvn.repo.releases", DEFAULT_REPOSITORY_RELEASES);
		}
		return merge(defaultRepositoryReleases, getDefaultRepositoriesMixed());
	}

	/**
	 * repositories used for snapshot versions, the snapshot repositories (lucee.mvn.repo.snapshots)
	 * followed by the mixed repositories (lucee.mvn.repo.mixed), same as the core
	 */
	public static String[] getDefaultRepositoriesSnapshots() {
		if (defaultRepositorySnapshots == null) {
			defaultRepositorySnapshots = readReposFromEnvVar("lucee.mvn.repo.snapshots", DEFAULT_REPOSITORY_SNAPSHOT);
		}
		return merge(defaultRepositorySnapshots, getDefaultRepositoriesMixed());
	}

	private static String[] getDefaultRepositoriesMixed() {
		if (defaultRepositoryMixed == null) {
			defaultRepositoryMixed = readReposFromEnvVar("lucee.mvn.repo.mixed", DEFAULT_REPOSITORY_MIXED);
		}
		return defaultRepositoryMixed;
	}

	private static String[] readReposFromEnvVar(String name, String defaultValue) {
		String str = Util.getSystemPropOrEnvVar(name, null);
		List<String> list = new ArrayList<>();
		if (!Util.isEmpty(str, true)) {
			for (String s: str.split(",")) {
				s = s.trim();
				if (s.isEmpty()) continue;
				try {
					new URL(s);
					list.add(s.endsWith("/") ? s : (s + "/"));
				}
				catch (Exception e) {
				}
			}
		}
		if (list.isEmpty()) list.add(defaultValue);
		return list.toArray(new String[list.size()]);
	}

	private static String[] merge(String[] left, String[] right) {
		List<String> list = new ArrayList<>();
		for (String s: left) {
			if (!list.contains(s)) list.add(s);
		}
		for (String s: right) {
			if (!list.contains(s)) list.add(s);
		}
		return list.toArray(new String[list.size()]);
	}
}
