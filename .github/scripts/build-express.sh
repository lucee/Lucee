#!/usr/bin/env bash
# LDEV-6529: build lucee-express-<version>.zip from a Lucee jar, without cdn.lucee.org/lucee-express-*.zip.
# Same layout as createExpress() in lucee-data-provider (apps/updateserver/services/legacy/S3.cfc), which built the
# express zips on the update server until now:
#   - the Lucee Tomcat express template (built by lucee-installer express-template.yml and attached to the
#     lucee-installer "express-templates" GitHub release, whose express-templates.json has the current one per Tomcat major)
#   - lib/ext/lucee-<version>.jar
#   - License.txt and webapps/ROOT (welcome page) from lucee-data-provider
#   - empty lucee-server/context/deploy/
#   - LDEV-6589 the extensions of the manifest header Minimal-Extension: the jar has no bundled extensions, the express
#     zip bundles them physically (lucee-server/context/extensions/available/) and lists them in
#     lucee-server/context/.CFConfig.json, so they are installed on the first start without downloading them and are normal
#     installed extensions (updates, no pinning). An entry with ":lite" is bundled as the lite extension, the maven files
#     of its full version go into lucee-server/mvn/ (as the jar did before), this needs Java (the collector of the jar).
#     A library an extension does not ship is still downloaded by Lucee (LDEV-7210).
#     The list comes from (first that is defined): the environment variable EXPRESS_EXTENSIONS
#     (group:artifact:version, comma separated), the manifest of the jar, the manifest file EXPRESS_EXTENSIONS_MANIFEST.
#     A jar without the header (older versions bundle their extensions in the jar) gets no extensions bundled.
#
# usage: build-express.sh <version> <lucee jar> <target zip>
set -euo pipefail

if [ $# -ne 3 ]; then
	echo "usage: $0 <version> <lucee jar> <target zip>" >&2
	exit 2
fi
VERSION="$1"
JAR="$2"
TRG="$3"
TEMPLATES_URL="${EXPRESS_TEMPLATES_URL:-https://github.com/lucee/lucee-installer/releases/download/express-templates/express-templates.json}"
DATA_PROVIDER_REPO="${DATA_PROVIDER_REPO:-https://github.com/lucee/lucee-data-provider.git}"
DP_BUILD=apps/updateserver/services/legacy/build
read -r -a EXTENSION_REPOS <<< "${EXPRESS_EXTENSION_REPOS:-https://repo1.maven.org/maven2/ https://maven.lucee-services.com/}"

# the value of a manifest header, the continuation lines (start with a space) are joined
manifest_header() {
	local header="$1"
	tr -d '\r' | awk -v h="$header:" '
		/^ / { if (on) value = value substr($0, 2); next }
		{ if (on) { print value; on = 0; exit } }
		index($0, h) == 1 { on = 1; value = substr($0, length(h) + 1) }
		END { if (on) print value }'
}

# group:artifact:version[:lite] of every entry (without ;attributes), one per line
minimal_extensions() {
	local list=""
	if [ -n "${EXPRESS_EXTENSIONS:-}" ]; then
		list="$EXPRESS_EXTENSIONS"
		echo "extensions from EXPRESS_EXTENSIONS" >&2
	else
		list=$(unzip -p "$JAR" META-INF/MANIFEST.MF 2>/dev/null | manifest_header Minimal-Extension || true)
		if [ -n "${list// /}" ]; then
			echo "extensions from the header Minimal-Extension of $JAR" >&2
		elif [ -n "${EXPRESS_EXTENSIONS_MANIFEST:-}" ] && [ -f "$EXPRESS_EXTENSIONS_MANIFEST" ]; then
			list=$(manifest_header Minimal-Extension < "$EXPRESS_EXTENSIONS_MANIFEST" || true)
			[ -n "${list// /}" ] && echo "extensions from the header Minimal-Extension of $EXPRESS_EXTENSIONS_MANIFEST" >&2
		fi
	fi
	echo "$list" | tr ',' '\n' | sed -e 's/;.*//' -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' | awk -F: 'NF >= 3 { print $1 ":" $2 ":" $3 (tolower($4) == "lite" ? ":lite" : "") }'
}

if [ ! -s "$JAR" ]; then
	echo "::error::Lucee jar [$JAR] does not exist"
	exit 1
fi

# Tomcat major as in createExpress(): 6.2.1 and newer use Tomcat 11, 6.2.0 Tomcat 10, older Tomcat 9
IFS=. read -r MAJOR MINOR PATCH _ <<< "${VERSION%%-*}"
if (( MAJOR > 6 || (MAJOR == 6 && MINOR > 2) || (MAJOR == 6 && MINOR == 2 && PATCH >= 1) )); then
	TOMCAT=tomcat-11
elif (( MAJOR == 6 && MINOR == 2 )); then
	TOMCAT=tomcat-10
else
	TOMCAT=tomcat-9
fi

TRG_ABS=$(realpath -m "$TRG")
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

TEMPLATE_URL=$(curl -fsSL --retry 3 "$TEMPLATES_URL" | jq -er --arg t "$TOMCAT" '.[$t]')
echo "express template ($TOMCAT): $TEMPLATE_URL"
curl -fsSL --retry 3 -o "$WORK/template.zip" "$TEMPLATE_URL"

git clone -q --depth 1 --filter=blob:none --sparse "$DATA_PROVIDER_REPO" "$WORK/data-provider"
git -C "$WORK/data-provider" sparse-checkout set "$DP_BUILD/common" "$DP_BUILD/website"
echo "lucee-data-provider: $(git -C "$WORK/data-provider" rev-parse HEAD)"

EXPRESS="$WORK/express"
mkdir -p "$EXPRESS"
unzip -q "$WORK/template.zip" -d "$EXPRESS"
mkdir -p "$EXPRESS/lib/ext" "$EXPRESS/lucee-server/context/deploy" "$EXPRESS/webapps/ROOT"
cp "$JAR" "$EXPRESS/lib/ext/lucee-$VERSION.jar"
cp -a "$WORK/data-provider/$DP_BUILD/common/." "$EXPRESS/"
cp -a "$WORK/data-provider/$DP_BUILD/website/." "$EXPRESS/webapps/ROOT/"

# LDEV-6589 the extensions of Minimal-Extension
CONTEXT="$EXPRESS/lucee-server/context"
AVAILABLE="$CONTEXT/extensions/available"
mkdir -p "$AVAILABLE"
CACHE="$WORK/cache"
STAGE="$WORK/stage"
mkdir -p "$CACHE" "$STAGE"
COUNT=0
EXT_JSON="[]"
LITE=()
NAMES=()
while IFS= read -r gav; do
	[ -z "$gav" ] && continue
	IFS=: read -r G A V VARIANT <<< "$gav"
	gav="$G:$A:$V"
	if [[ "$V" == *SNAPSHOT* ]]; then
		echo "::error::the extension [$gav] is a snapshot, a snapshot cannot be bundled"
		exit 1
	fi
	# the name the collector of the maven files expects
	NAME="mvn_${G}_${A}_${V}.lex"
	LEX="$CACHE/$NAME"
	FOUND=""
	for repo in "${EXTENSION_REPOS[@]}"; do
		url="${repo%/}/${G//.//}/$A/$V/$A-$V.lex"
		if curl -fsSL --retry 3 -o "$LEX" "$url" 2>/dev/null && unzip -tq "$LEX" > /dev/null 2>&1; then
			FOUND="$url"
			break
		fi
	done
	if [ -z "$FOUND" ]; then
		echo "::error::the extension [$gav] was not found in ${EXTENSION_REPOS[*]}"
		exit 1
	fi
	# the name in the base folder of Lucee uses the version of the manifest of the extension
	LEXVERSION=$(unzip -p "$LEX" META-INF/MANIFEST.MF 2>/dev/null | tr -d '\r' | sed -n 's/^version:[[:space:]]*//p' | head -1 | sed -e 's/^"//' -e 's/"$//' || true)
	[ -z "$LEXVERSION" ] && LEXVERSION="$V"
	cp "$LEX" "$STAGE/$NAME"
	NAMES+=("$NAME|mvn_${G}_${A}_${LEXVERSION}.lex")
	if [ "${VARIANT:-}" = "lite" ]; then
		LITE+=("$gav:lite")
	fi
	EXT_JSON=$(jq -c --arg m "$gav" '. + [{"maven": $m}]' <<< "$EXT_JSON")
	COUNT=$((COUNT + 1))
	echo "extension $gav: $FOUND"
done < <(minimal_extensions)

# the lite extensions replace the full ones, the maven files of the full ones go into the maven folder of Lucee
if (( ${#LITE[@]} > 0 )); then
	JAVA="${JAVA_HOME_21_X64:-${JAVA_HOME:-}}"
	JAVA="${JAVA:+$JAVA/bin/}java"
	# one entry per line, a line of a manifest has a maximum length
	{
		printf 'Manifest-Version: 1.0\nRequire-Extension: %s' "${LITE[0]}"
		for entry in "${LITE[@]:1}"; do
			printf ',\n %s' "$entry"
		done
		printf '\n'
	} > "$WORK/lite.mf"
	"$JAVA" -cp "$JAR" lucee.runtime.mvn.MavenBundleCollector "$WORK/lite.mf" "$CACHE" "$EXPRESS/lucee-server/mvn" "$STAGE" "${EXTENSION_REPOS[@]%/}"
	# only needed for the maven folder inside a jar
	rm -f "$EXPRESS/lucee-server/mvn/.index"
fi
for names in ${NAMES[@]+"${NAMES[@]}"}; do
	cp "$STAGE/${names%|*}" "$AVAILABLE/${names#*|}"
done
CFCONFIG="$CONTEXT/.CFConfig.json"
if (( COUNT == 0 )); then
	# older versions have their extensions inside the jar
	echo "no Minimal-Extension defined for $JAR, no extensions are bundled in the express zip"
	rmdir "$AVAILABLE" "$CONTEXT/extensions" 2>/dev/null || true
elif [ -f "$CFCONFIG" ]; then
	# an extension that is already defined (same group and artifact, any version) is kept as it is
	jq --argjson new "$EXT_JSON" 'def ga: (. // "") | split(":")[0:2] | join(":"); .extensions = ((.extensions // []) as $old | $old + ($new | map(select(.maven | ga as $n | all($old[]; (.maven | ga) != $n)))))' "$CFCONFIG" > "$WORK/cfconfig.json"
	mv "$WORK/cfconfig.json" "$CFCONFIG"
else
	jq -n --argjson new "$EXT_JSON" '{"extensions": $new}' > "$CFCONFIG"
fi
if (( COUNT > 0 )); then
	echo "$COUNT extensions bundled, $CFCONFIG:"
	cat "$CFCONFIG"
fi

rm -f "$TRG_ABS"
mkdir -p "$(dirname "$TRG_ABS")"
(cd "$EXPRESS" && zip -qrX "$TRG_ABS" .)
unzip -tq "$TRG_ABS"
ls -l "$TRG_ABS"
