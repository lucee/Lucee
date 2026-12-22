#!/usr/bin/env bash
# Publishes an already built Lucee 6.2 version (final, RC or BETA) to Maven Central without rebuilding it.
#
# The published lucee-<version>.jar, lucee-<version>-light.jar, lucee-<version>-zero.jar and lucee-<version>.lco are
# downloaded from maven.lucee-services.com and checked against the checksums published there. Only the pom
# (loader/pom.xml), the sources jar and the javadoc jar are taken/built from the source ref, the same way the
# 6.2 build does (maven-source-plugin 3.2.1, maven-javadoc-plugin 3.7.0). Everything is signed with the imported
# Lucee GPG key and deployed with the same central-publishing-maven-plugin 0.8.0 setup as loader/pom.xml on 6.2.
#
# Environment:
#   VERSION        e.g. 6.2.10.1-RC
#   SOURCE_DIR     checkout of the source ref (contains loader/pom.xml)
#   DRY_RUN        true: build, sign and bundle only, upload nothing to Maven Central (default true)
#   WORK_DIR       scratch directory (default ./central-publish)
#   MAVEN_USERNAME, MAVEN_PASSWORD, GPG_PASSPHRASE   only needed when DRY_RUN is not true
set -euo pipefail

VERSION="${VERSION:-}"
SOURCE_DIR="${SOURCE_DIR:?SOURCE_DIR is required}"
DRY_RUN="${DRY_RUN:-true}"
WORK_DIR="${WORK_DIR:-$PWD/central-publish}"
MVN_REPO_SRC="https://maven.lucee-services.com/org/lucee/lucee"
CENTRAL="https://repo1.maven.org/maven2/org/lucee/lucee"

fail() { echo "::error::$*"; exit 1; }

# 1. version: 6.2 only, never a SNAPSHOT
if [[ "$VERSION" == *-SNAPSHOT* ]]; then fail "[$VERSION] is a SNAPSHOT, snapshots are never published to Maven Central"; fi
if ! [[ "$VERSION" =~ ^6\.2\.[0-9]+\.[0-9]+(-(RC|BETA))?$ ]]; then
  fail "[$VERSION] is not a 6.2 final, RC or BETA version (a.b.c.d, a.b.c.d-RC or a.b.c.d-BETA with a.b = 6.2)"
fi

# 2. never overwrite a version that is already on Maven Central
code=$(curl -s -o /dev/null -w '%{http_code}' -I "$CENTRAL/$VERSION/lucee-$VERSION.jar")
if [ "$code" == "200" ]; then fail "lucee-$VERSION.jar is already on Maven Central, refusing to publish it again"; fi
if [ "$code" != "404" ]; then fail "could not check Maven Central for $VERSION (HTTP $code)"; fi
echo "ok: $VERSION is not on Maven Central"

rm -rf "$WORK_DIR"
DL="$WORK_DIR/download"
STAGE="$WORK_DIR/stage/org/lucee/lucee/$VERSION"
mkdir -p "$DL" "$STAGE"

# 3. download the published files and verify them against the checksums on maven.lucee-services.com
check() { # file algo
  local f=$1 algo=$2 ext=$2 remote local_
  remote=$(curl -fsSL --retry 3 "$MVN_REPO_SRC/$VERSION/$f.$ext" | tr -d ' \r\n' | cut -d' ' -f1) || return 1
  local_=$(${algo}sum "$DL/$f" | cut -d' ' -f1)
  [ -n "$remote" ] && [ "$remote" == "$local_" ] || { echo "::error::$f: $algo mismatch (published [$remote], downloaded [$local_])"; return 1; }
  echo "ok: $f $algo $local_"
}
for f in "lucee-$VERSION.jar" "lucee-$VERSION-light.jar" "lucee-$VERSION-zero.jar" "lucee-$VERSION.lco"; do
  curl -fsSL --retry 3 -o "$DL/$f" "$MVN_REPO_SRC/$VERSION/$f" || fail "could not download $MVN_REPO_SRC/$VERSION/$f"
  # sha256 and sha512 are published for every file; sha1 and md5 are checked too when they are published
  check "$f" sha256 || exit 1
  check "$f" sha512 || exit 1
  for algo in sha1 md5; do
    if [ "$(curl -s -o /dev/null -w '%{http_code}' "$MVN_REPO_SRC/$VERSION/$f.$algo")" == "200" ]; then check "$f" $algo || exit 1; fi
  done
done
# the jar has to be the requested version
jv=$(unzip -p "$DL/lucee-$VERSION.lco" META-INF/MANIFEST.MF | tr -d '\r' | awk -F': ' '$1=="Bundle-Version"{print $2}')
[ "$jv" == "$VERSION" ] || fail "the downloaded lco has Bundle-Version [$jv], expected [$VERSION]"

# 4. pom, sources and javadoc from the source ref (no build of the Lucee jars)
POM="$SOURCE_DIR/loader/pom.xml"
[ -f "$POM" ] || fail "$POM does not exist"
POM_VERSION=$(mvn -f "$POM" help:evaluate -Dexpression=project.version -q -DforceStdout | tr -d '\r')
echo "pom version at the source ref: $POM_VERSION"
if [ "$POM_VERSION" != "$VERSION" ]; then
  if [ "${POM_VERSION%%-*}" != "${VERSION%%-*}" ]; then
    fail "loader/pom.xml at the source ref is [$POM_VERSION], not the same build number as [$VERSION]; use the commit the version was built from"
  fi
  # same as the 6.2 build: set the version in loader/pom.xml
  mvn -B -f "$POM" org.codehaus.mojo:versions-maven-plugin:2.17.1:set -DnewVersion="$VERSION" -DgenerateBackupPoms=false
  CHECK=$(mvn -f "$POM" help:evaluate -Dexpression=project.version -q -DforceStdout | tr -d '\r')
  [ "$CHECK" == "$VERSION" ] || fail "could not set the pom version to [$VERSION], pom says [$CHECK]"
fi
mvn -B -f "$POM" org.apache.maven.plugins:maven-source-plugin:3.2.1:jar
mvn -B -f "$POM" org.apache.maven.plugins:maven-javadoc-plugin:3.7.0:jar
T="$SOURCE_DIR/loader/target"
for f in "lucee-$VERSION-sources.jar" "lucee-$VERSION-javadoc.jar"; do
  [ -s "$T/$f" ] || fail "$T/$f was not built"
done

# 5. stage the Maven Central layout, same files as 6.2.9.4 on Central
cp "$POM" "$STAGE/lucee-$VERSION.pom"
cp "$DL/lucee-$VERSION.jar" "$DL/lucee-$VERSION-light.jar" "$DL/lucee-$VERSION-zero.jar" "$DL/lucee-$VERSION.lco" "$STAGE/"
cp "$T/lucee-$VERSION-sources.jar" "$T/lucee-$VERSION-javadoc.jar" "$STAGE/"
# the published files must still be the downloaded ones
for f in "lucee-$VERSION.jar" "lucee-$VERSION-light.jar" "lucee-$VERSION-zero.jar" "lucee-$VERSION.lco"; do
  cmp "$DL/$f" "$STAGE/$f" || fail "$f changed while staging"
done

# 6. sign (binary .asc like maven-gpg-plugin) and write checksums
if [ -n "${GPG_PASSPHRASE:-}" ] && gpg --list-secret-keys >/dev/null 2>&1 && [ -n "$(gpg --list-secret-keys 2>/dev/null)" ]; then
  for f in "$STAGE"/*; do
    gpg --batch --yes --pinentry-mode loopback --passphrase "$GPG_PASSPHRASE" --detach-sign -o "$f.asc" "$f"
    gpg --verify "$f.asc" "$f" 2>&1 | grep -q 'Good signature' || fail "signature of $(basename "$f") does not verify"
  done
  echo "ok: all files signed"
else
  [ "$DRY_RUN" == "true" ] || fail "no GPG secret key or GPG_PASSPHRASE, cannot sign for Maven Central"
  echo "::warning::dry run without a GPG key: files are not signed"
fi
for f in "$STAGE"/*; do
  case "$f" in *.asc) continue;; esac
  md5sum "$f" | cut -d' ' -f1 > "$f.md5"
  sha1sum "$f" | cut -d' ' -f1 > "$f.sha1"
done
ls -l "$STAGE"

# bundle zip in Maven layout, for inspection
( cd "$WORK_DIR/stage" && zip -qr "../central-bundle-$VERSION.zip" org )
echo "bundle: $WORK_DIR/central-bundle-$VERSION.zip"

# 7. upload the bundle to the Maven Central Portal (the same Portal API the central-publishing-maven-plugin uses)
if [ "$DRY_RUN" == "true" ]; then
  echo "dry run: bundle built, nothing is uploaded to Maven Central"
  unzip -l "$WORK_DIR/central-bundle-$VERSION.zip"
  exit 0
fi
[ -n "${MAVEN_USERNAME:-}" ] && [ -n "${MAVEN_PASSWORD:-}" ] || fail "MAVEN_USERNAME or MAVEN_PASSWORD is empty"
TOKEN=$(printf '%s:%s' "$MAVEN_USERNAME" "$MAVEN_PASSWORD" | base64 -w 0)
PORTAL="${CENTRAL_PORTAL_URL:-https://central.sonatype.com}"
DEPLOY_ID=$(curl -fsS -X POST -H "Authorization: Bearer $TOKEN"   -F "bundle=@$WORK_DIR/central-bundle-$VERSION.zip;type=application/octet-stream"   "$PORTAL/api/v1/publisher/upload?name=lucee-$VERSION&publishingType=AUTOMATIC" | tr -d ' 
"')
[[ "$DEPLOY_ID" =~ ^[0-9a-fA-F-]{36}$ ]] || fail "unexpected response from the Central Portal upload: [$DEPLOY_ID]"
echo "uploaded, deployment id $DEPLOY_ID"
for i in $(seq 1 120); do
  STATE=$(curl -fsS -X POST -H "Authorization: Bearer $TOKEN" "$PORTAL/api/v1/publisher/status?id=$DEPLOY_ID"     | python3 -c 'import json,sys; print(json.load(sys.stdin).get("deploymentState",""))' || true)
  echo "deployment state: $STATE"
  case "$STATE" in
    PUBLISHED) echo "ok: $VERSION is published on Maven Central"; exit 0;;
    FAILED) curl -sS -X POST -H "Authorization: Bearer $TOKEN" "$PORTAL/api/v1/publisher/status?id=$DEPLOY_ID"; echo; fail "Central deployment $DEPLOY_ID failed";;
  esac
  sleep 15
done
fail "Central deployment $DEPLOY_ID did not reach PUBLISHED in time, check https://central.sonatype.com/publishing/deployments"
