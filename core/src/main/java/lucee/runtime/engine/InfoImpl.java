/**
 * Copyright (c) 2015, Lucee Association Switzerland. All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 */
package lucee.runtime.engine;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
import java.util.Locale;

import lucee.commons.io.SystemUtil;
import lucee.loader.util.VersionImpl;
import lucee.runtime.config.maven.Version;

import lucee.Info;
import lucee.commons.io.SystemUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.runtime.config.Constants;
import lucee.runtime.extension.ExtensionDefintion;
import lucee.runtime.extension.RHExtension;
import lucee.runtime.mvn.MavenUtil;
import lucee.runtime.mvn.MavenUtil.MavenCoordinate;
import lucee.runtime.op.Caster;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.dt.DateTime;
import lucee.runtime.type.util.ListUtil;

/**
 * Info to this Version
 */
public final class InfoImpl implements Info {

	public static final int STATE_ALPHA = 2 * 100000000;
	public static final int STATE_BETA = 1 * 100000000;
	public static final int STATE_RC = 3 * 100000000;
	public static final int STATE_FINAL = 0;

	// Mod this

	private lucee.runtime.config.maven.Version version;
	private long fullVersionInfo;

	private long releaseTime;
	private DateTime releaseDate;
	private String versionName;
	private String versionNameExplanation;
	private String level;
	private List<ExtensionDefintion> requiredExtensions;
	public String requiredExtensionsRaw;
	private List<ExtensionDefintion> minimalExtensions;
	private String minimalExtensionsRaw;
	private final Boolean extensionsConfigOnlyManifest;

	public InfoImpl(Version version, Dictionary<String, String> headers) {

		// version
		this.version = VersionImpl.parseVersion(version.toString(), VersionImpl.emptyVersion);
		this.fullVersionInfo = KeyImpl.createHash64(this.version.toString());
		this.versionName = headers.get("Minor-Name");
		if (this.versionName == null) throw new RuntimeException("missing Minor-Name");
		this.versionNameExplanation = headers.get("Minor-Name-Explanation");

		// release date
		this.releaseTime = parseDateTime(headers.get("Built-Date"));
		this.level = "os";

		// required extension
		String str = headers.get("Require-Extension");
		if (StringUtil.isEmpty(str, true)) {
			this.requiredExtensions = new ArrayList<ExtensionDefintion>();
		}
		else {
			this.requiredExtensionsRaw = str;
		}

		// LDEV-6589 minimal versions: never installs an extension, with lucee.extensions.config.only=false an installed extension below the version is updated
		str = headers.get("Minimal-Extension");
		if (StringUtil.isEmpty(str, true)) {
			this.minimalExtensions = new ArrayList<ExtensionDefintion>();
		}
		else {
			this.minimalExtensionsRaw = str;
		}

		// LDEV-6951 optional manifest override for the default of lucee.extensions.config.only
		str = headers.get("Extensions-Config-Only");
		this.extensionsConfigOnlyManifest = StringUtil.isEmpty(str, true) ? null : Caster.toBoolean(str, null);
	}

	public static long parseDateTime(String dateStr) {

		int index1 = dateStr.indexOf('/');
		int index2 = dateStr.indexOf('/', index1 + 1);
		int index3 = dateStr.indexOf(' ', index2 + 1);
		int index4 = dateStr.indexOf(':', index3 + 1);
		int index5 = dateStr.indexOf(':', index4 + 1);
		int index6 = dateStr.indexOf(' ', index5 + 1);

		if (index6 != -1) {
			LocalDateTime ldt = LocalDateTime.of(Integer.parseInt(dateStr.substring(0, index1)), // year
					Integer.parseInt(dateStr.substring(index1 + 1, index2)), // month
					Integer.parseInt(dateStr.substring(index2 + 1, index3)), // day
					Integer.parseInt(dateStr.substring(index3 + 1, index4)), // hour
					Integer.parseInt(dateStr.substring(index4 + 1, index5)), // minute
					Integer.parseInt(dateStr.substring(index5 + 1, index6)) // second
			);
			// short zone names like IST or EST are not region ids, ZoneId.SHORT_IDS maps them (IST -> Asia/Kolkata)
			try {
				return ldt.atZone(ZoneId.of(dateStr.substring(index6 + 1), ZoneId.SHORT_IDS)).toInstant().toEpochMilli();
			}
			catch (DateTimeException e) {
				// unknown zone (e.g. CEST), use the fallback below
			}
		}
		// fallback (slower, but more forgiving)
		DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss z", Locale.ENGLISH);
		ZonedDateTime zdt = ZonedDateTime.parse(dateStr, formatter);
		return zdt.toInstant().toEpochMilli();
	}

	@Override
	public String getLevel() {
		return level;
	}

	@Override
	public long getRealeaseTime() {
		return releaseTime;
	}

	@Override
	public lucee.runtime.config.maven.Version getVersion() {
		return version;
	}

	/**
	 * LDEV-6951 default value of lucee.extensions.config.only when neither system property nor env var is
	 * set: explicit manifest header Extensions-Config-Only wins, otherwise false when Require-Extension is
	 * non-empty (e.g. a custom-built lucee.jar), true when it is empty (standard Lucee 9 jar).
	 */
	public boolean getExtensionsConfigOnlyDefault() {
		if (extensionsConfigOnlyManifest != null) return extensionsConfigOnlyManifest.booleanValue();
		return StringUtil.isEmpty(requiredExtensionsRaw, true);
	}

	/**
	 * LDEV-6951 effective value of lucee.extensions.config.only / LUCEE_EXTENSIONS_CONFIG_ONLY for this
	 * core: an explicit system property or environment variable always wins over the manifest default.
	 */
	public boolean isExtensionsConfigOnly() {
		return isExtensionsConfigOnly(this);
	}

	public static boolean isExtensionsConfigOnly(Info info) {
		boolean def = info instanceof InfoImpl ? ((InfoImpl) info).getExtensionsConfigOnlyDefault() : true;
		String val = SystemUtil.getSystemPropOrEnvVar("lucee.extensions.config.only", null);
		if (StringUtil.isEmpty(val, true)) return def;
		return Caster.toBooleanValue(val, def);
	}

	public List<ExtensionDefintion> getRequiredExtension() {
		if (isDisabled("lucee.extensions.require.disable")) return new ArrayList<ExtensionDefintion>();
		return getDefinedRequiredExtension();
	}

	/**
	 * the entries of Require-Extension, also when the header is disabled, to look up the version of an
	 * extension that gets installed on demand or replaced because it cannot be loaded at all
	 */
	public List<ExtensionDefintion> getDefinedRequiredExtension() {
		if (requiredExtensions == null) {
			this.requiredExtensions = RHExtension.toExtensionDefinitions(requiredExtensionsRaw);
		}
		return requiredExtensions;
	}

	/**
	 * LDEV-6589 the header Minimal-Extension, same syntax as Require-Extension. An extension in this list is
	 * not installed by Lucee. With lucee.extensions.config.only=false an installed one in a lower version is
	 * replaced by the version of the list.
	 */
	public List<ExtensionDefintion> getMinimalExtension() {
		if (isDisabled("lucee.extensions.minimal.disable")) return new ArrayList<ExtensionDefintion>();
		return getDefinedMinimalExtension();
	}

	/**
	 * the entries of Minimal-Extension, also when the header is disabled, to replace an installed extension
	 * that cannot be loaded at all
	 */
	public List<ExtensionDefintion> getDefinedMinimalExtension() {
		if (minimalExtensions == null) {
			// the entries are only Maven coordinates (group:artifact:version[:lite]), they are not resolved, resolving an
			// entry can download the extension just to read its id
			List<ExtensionDefintion> list = new ArrayList<ExtensionDefintion>();
			if (!StringUtil.isEmpty(minimalExtensionsRaw, true)) {
				for (String entry: minimalExtensionsRaw.split(",")) {
					String gav = entry.split(";")[0].trim();
					if (gav.length() > 5 && gav.regionMatches(true, gav.length() - 5, ":lite", 0, 5)) gav = gav.substring(0, gav.length() - 5);
					MavenCoordinate coordinate = MavenUtil.toCoordinate(gav, null);
					if (coordinate != null) list.add(new ExtensionDefintion().setCoordinate(coordinate));
				}
			}
			this.minimalExtensions = list;
		}
		return minimalExtensions;
	}

	/**
	 * the definition of the extension with this group and artifact in Minimal-Extension, the version of
	 * it is the minimal version
	 */
	public ExtensionDefintion getMinimalExtension(String groupId, String artifactId) {
		if (groupId == null || artifactId == null) return null;
		for (ExtensionDefintion ed: getMinimalExtension()) {
			if (groupId.equalsIgnoreCase(ed.getGroupId()) && artifactId.equalsIgnoreCase(ed.getArtifactId())) return ed;
		}
		return null;
	}

	private static boolean isDisabled(String name) {
		return Caster.toBooleanValue(SystemUtil.getSystemPropOrEnvVar(name, null), false);
	}

	@Override
	public String getVersionName() {
		return versionName;
	}

	@Override
	public String getVersionNameExplanation() {
		return versionNameExplanation;
	}

	@Override
	public long getFullVersionInfo() {
		return fullVersionInfo;
	}

	@Override
	public String[] getCFMLTemplateExtensions() {
		return Constants.getCFMLTemplateExtensions();
	}

	@Override
	public String[] getLuceeTemplateExtensions() {
		return null;
	}

	@Override
	public String[] getCFMLComponentExtensions() {
		return new String[] { getCFMLComponentExtension() };
	}

	@Override
	public String[] getLuceeComponentExtensions() {
		return new String[] { getLuceeComponentExtension() };
	}

	@Override
	public String getCFMLComponentExtension() {
		return Constants.getCFMLComponentExtension();
	}

	@Override
	public String getLuceeComponentExtension() {
		return null;
	}

	@Override
	public String toString() {
		return "releaseDate:" + releaseDate + ";versionName:" + versionName + ";versionNameExplanation:" + versionNameExplanation + ";level" + level + ";requiredExtensions:"
				+ requiredExtensionsRaw;
	}

	public static int toIntVersion(String version, int defaultValue) {
		try {
			String[] aVersion = ListUtil.toStringArray(ListUtil.listToArrayRemoveEmpty(version, '.'));
			int ma = Caster.toIntValue(aVersion[0]);
			int mi = Caster.toIntValue(aVersion[1]);
			int re = Caster.toIntValue(aVersion[2]);
			int pa = Caster.toIntValue(aVersion[3]);
			return (ma * 1000000) + (mi * 10000) + (re * 100) + pa;
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			return defaultValue;
		}
	}

}