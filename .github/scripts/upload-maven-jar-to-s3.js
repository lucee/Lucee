// Uploads one jar that is not on a public Maven repository (for example an OSGi bundle a Lucee extension requires) into
// the Maven layout of the lucee-downloads bucket (cdn.lucee.org / maven.lucee-services.com):
//   org/lucee/<artifactId>/<version>/<artifactId>-<version>.jar (+ .pom, .sha1)
//   org/lucee/<artifactId>/<version>/maven-metadata.xml
//   org/lucee/<artifactId>/maven-metadata.xml
// The jar and the optional POM are downloaded from the given URLs. Without a POM URL the POM embedded in the jar
// (META-INF/maven/org.lucee/<artifactId>/pom.xml) is used, when there is one. A version that is already there is never overwritten.
// When R2_ENDPOINT, R2_BUCKET, R2_ACCESS_KEY_ID and R2_SECRET_ACCESS_KEY are set, the files are uploaded to R2 (LDEV-6804);
// maven-metadata.xml is not written to R2 (the Maven bridge generates it). S3 is only written when its credentials are
// passed (INPUT_S3_ACCESS_KEY / INPUT_S3_SECRET_KEY; upload-maven-jar.yml passes them only with the variable S3_UPLOAD=true).
//
// Batch mode: INPUT_BATCH_URL is an https URL of a list with one entry per line, "artifactId,version,jar_url[,pom_url]"
// (CSV, an optional header line is ignored) or a JSON array of { "artifactId", "version", "jar_url", "pom_url" }.
// The entries are processed one after the other with the same checks as a single upload. An entry that already exists
// is skipped, a failing entry is reported and the next one is processed. At the end a summary is printed, and the run
// fails when at least one entry failed. Nothing is published to Maven Central.
import { PutObjectCommand } from '@aws-sdk/client-s3';
import { createHash } from 'node:crypto';
import { basename } from 'node:path';
import { r2Config, r2Exists, r2Key, uploadToR2 } from './r2.js';
import { DEFAULT_ORG_LUCEE_PREFIX, mavenTimestamp } from './maven-group-metadata.js';
import { artifactMetadataXml, versionMetadataXml, readZip, client, getText } from './upload-extension-to-s3.js';

const log = (m, l = 'INFO') => console.log(`[${new Date().toISOString()}] [${l}] ${m}`);
const sha1 = body => createHash('sha1').update(body).digest('hex');

export function validate(artifactId, version, jarUrl, pomUrl) {
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(artifactId)) throw new Error(`[${artifactId}] is not a valid artifactId`);
  if (!/^[0-9][A-Za-z0-9._-]*$/.test(version)) throw new Error(`[${version}] is not a valid version`);
  for (const [n, u] of [['jar_url', jarUrl], ['pom_url', pomUrl]]) {
    if (n === 'pom_url' && !u) continue;
    if (!/^https:\/\//.test(u || '')) throw new Error(`${n} has to be an https URL, got [${u}]`);
  }
}

// the POM embedded in a bundle built with maven-bundle-plugin, null when there is none
export function embeddedPom(jarBuffer, artifactId) {
  const entries = readZip(jarBuffer);
  const read = entries.get(`META-INF/maven/org.lucee/${artifactId}/pom.xml`);
  return read ? read().toString('utf8') : null;
}

// the coordinates of a POM, the parent is ignored
export function pomCoordinates(pom) {
  const own = pom.replace(/<parent>[\s\S]*?<\/parent>/, '').replace(/<(build|dependencies|dependencyManagement|profiles|properties)>[\s\S]*?<\/\1>/g, '');
  const tag = t => (own.match(new RegExp(`<${t}>([^<]+)</${t}>`)) || [])[1]?.trim();
  return { groupId: tag('groupId'), artifactId: tag('artifactId'), version: tag('version') };
}

// the POM has to describe the file that is uploaded, otherwise Maven ignores or rejects it
export function checkPom(pom, artifactId, version) {
  const c = pomCoordinates(pom);
  if (c.groupId !== 'org.lucee' || c.artifactId !== artifactId || c.version !== version) {
    throw new Error(`the POM is for [${c.groupId}:${c.artifactId}:${c.version}], not for [org.lucee:${artifactId}:${version}]`);
  }
}

// the Bundle-Version of a jar, null when it is not a bundle
export function bundleVersion(jarBuffer) {
  const read = readZip(jarBuffer).get('META-INF/MANIFEST.MF');
  if (!read) return null;
  const mf = read().toString('utf8').replace(/\r?\n /g, '');
  return (mf.match(/^Bundle-Version:\s*(.+?)\s*$/m) || [])[1] || null;
}

// the files of one upload, in Maven layout: jar, pom (optional) and the version metadata, each with a .sha1
export function planUpload({ artifactId, version, jar, pom, ts }) {
  const vbase = `${DEFAULT_ORG_LUCEE_PREFIX}${artifactId}/${version}/`;
  const puts = [{ key: `${vbase}${artifactId}-${version}.jar`, body: jar, type: 'application/java-archive' }];
  if (pom) puts.push({ key: `${vbase}${artifactId}-${version}.pom`, body: pom, type: 'application/xml' });
  for (const p of [...puts]) puts.push({ key: `${p.key}.sha1`, body: sha1(p.body), type: 'text/plain' });
  puts.push({ key: `${vbase}maven-metadata.xml`, body: versionMetadataXml(artifactId, version, ts, pom ? ['jar', 'pom'] : ['jar']), type: 'application/xml' });
  return puts;
}

async function download(url) {
  const res = await fetch(url, { redirect: 'follow' });
  if (!res.url.startsWith('https://')) throw new Error(`[${url}] was redirected to [${res.url}], which is not https`);
  if (!res.ok) throw new Error(`failed to download [${url}], status code ${res.status}`);
  return Buffer.from(await res.arrayBuffer());
}


// one line of CSV, fields may be quoted with "
function csvFields(line) {
  const out = [];
  let cur = '', quoted = false;
  for (let i = 0; i < line.length; i++) {
    const ch = line[i];
    if (quoted) {
      if (ch === '"' && line[i + 1] === '"') { cur += '"'; i++; }
      else if (ch === '"') quoted = false;
      else cur += ch;
    }
    else if (ch === '"') quoted = true;
    else if (ch === ',') { out.push(cur); cur = ''; }
    else cur += ch;
  }
  out.push(cur);
  return out.map(s => s.trim());
}

// the entries of a batch list: CSV lines "artifactId,version,jar_url[,pom_url]" or a JSON array. Blank lines and
// lines starting with # are ignored, as is a CSV header line whose first field is artifactId (or artifact_id).
export function parseBatch(text) {
  const t = text.replace(/^\uFEFF/, '').trim();
  if (!t) throw new Error('the batch list is empty');
  const entries = [];
  if (t.startsWith('[')) {
    const arr = JSON.parse(t);
    if (!Array.isArray(arr)) throw new Error('the batch list has to be a JSON array');
    arr.forEach((e, i) => {
      if (!e || typeof e !== 'object') throw new Error(`batch entry ${i + 1} is not an object`);
      entries.push({ line: i + 1, artifactId: String(e.artifactId ?? e.artifact_id ?? '').trim(), version: String(e.version ?? '').trim(),
        jarUrl: String(e.jar_url ?? e.jarUrl ?? '').trim(), pomUrl: String(e.pom_url ?? e.pomUrl ?? '').trim() });
    });
  }
  else {
    t.split(/\r?\n/).forEach((raw, i) => {
      const line = raw.trim();
      if (!line || line.startsWith('#')) return;
      const f = csvFields(line);
      if (!entries.length && /^(artifact_?id)$/i.test(f[0])) return;
      if (f.length < 3 || f.length > 4) throw new Error(`batch line ${i + 1} has ${f.length} fields, expected artifactId,version,jar_url[,pom_url]`);
      entries.push({ line: i + 1, artifactId: f[0], version: f[1], jarUrl: f[2], pomUrl: f[3] || '' });
    });
  }
  if (!entries.length) throw new Error('the batch list has no entries');
  return entries;
}

class AlreadyExists extends Error {}

// uploads one jar, throws on any problem. Returns 'uploaded' or 'dry-run'
async function uploadOne({ artifactId, version, jarUrl, pomUrl, dryRun, bucket, region }) {
  validate(artifactId, version, jarUrl, pomUrl);

  const jar = await download(jarUrl);
  const bv = bundleVersion(jar); // throws when it is not a zip
  if (bv && bv !== version) throw new Error(`the Bundle-Version of the jar is [${bv}], not [${version}]`);
  log(`downloaded ${jarUrl} (${jar.length} bytes, sha1 ${sha1(jar)})`);
  let pom = null;
  if (pomUrl) pom = (await download(pomUrl)).toString('utf8');
  else {
    pom = embeddedPom(jar, artifactId);
    log(pom ? 'using the POM embedded in the jar' : 'no POM given and none embedded in the jar, uploading the jar only', pom ? 'INFO' : 'WARN');
  }

  if (pom) checkPom(pom, artifactId, version);

  const ts = mavenTimestamp();
  const puts = planUpload({ artifactId, version, jar, pom, ts });
  const base = `${DEFAULT_ORG_LUCEE_PREFIX}${artifactId}/`;
  const r2 = r2Config(process.env);
  if (!dryRun && !process.env.INPUT_S3_ACCESS_KEY && !r2.enabled) throw new Error('neither S3 credentials nor R2 are configured, nothing to upload to');

  // never overwrite: the public repositories (S3 and R2 are both behind them), the jar in R2 and in S3
  const rel = `${base}${version}/${artifactId}-${version}.jar`;
  for (const host of ['https://maven.lucee-services.com/', 'https://cdn.lucee.org/']) {
    const res = await fetch(host + rel, { method: 'HEAD' });
    if (res.status === 200) throw new AlreadyExists(`org.lucee:${artifactId}:${version} already exists at ${host}${rel}, it is not overwritten`);
    if (res.status !== 404) throw new Error(`could not check if ${host}${rel} exists, status code ${res.status}`);
  }
  // and the jar in R2 itself (the public repositories may still answer from a cache)
  if (r2.enabled && (await r2Exists(r2, r2Key(r2, rel, version)) || await r2Exists(r2, r2Key(r2, rel + '.sha1', version)))) {
    throw new AlreadyExists(`org.lucee:${artifactId}:${version} already exists in R2, it is not overwritten`);
  }
  let c = null;
  if (process.env.INPUT_S3_ACCESS_KEY) {
    c = await client(process.env.INPUT_S3_ACCESS_KEY, process.env.INPUT_S3_SECRET_KEY, bucket, region);
    // the jar itself, not maven-metadata.xml: the metadata also lists a version that only has a .lex (for example
    // org.lucee:kinesis-extension:1.0.0.82), and that must not stop the jar from being uploaded
    if (await getText(c, bucket, rel) !== null || await getText(c, bucket, rel + '.sha1') !== null) throw new AlreadyExists(`org.lucee:${artifactId}:${version} already exists in S3, it is not overwritten`);
  }
  else log('no S3 credentials, S3 is neither checked nor written (R2 only)');
  if (dryRun) {
    if (c) {
      puts.forEach(p => log(`DRY RUN would upload ${bucket}/${p.key}`));
      log(`DRY RUN would update ${base}maven-metadata.xml`);
    }
    if (r2.enabled) puts.forEach(p => log(`DRY RUN would upload to R2 ${r2.bucket}/${r2Key(r2, p.key, version)}`));
    return 'dry-run';
  }

  const errors = [];
  if (c) {
    try {
      for (const p of puts) {
        await c.send(new PutObjectCommand({ Bucket: bucket, Key: p.key, Body: p.body, ContentType: p.type }));
        log(`uploaded ${p.key}`);
      }
      const key = `${base}maven-metadata.xml`;
      await c.send(new PutObjectCommand({ Bucket: bucket, Key: key, Body: artifactMetadataXml(artifactId, await getText(c, bucket, key), version, ts), ContentType: 'application/xml' }));
      log(`updated ${key}`);
    }
    catch (e) { log(`S3 upload failed: ${e.message}`, 'ERROR'); errors.push(e); }
  }
  if (r2.enabled) {
    try { await uploadToR2(r2, version, puts, log); }
    catch (e) { log(`R2 upload failed: ${e.message}`, 'ERROR'); errors.push(e); }
  }

  if (errors.length) throw errors[0];
  return 'uploaded';
}

async function runBatch(batchUrl, ctx) {
  if (!/^https:\/\//.test(batchUrl)) throw new Error(`batch_url has to be an https URL, got [${batchUrl}]`);
  const entries = parseBatch((await download(batchUrl)).toString('utf8'));
  log(`batch of ${entries.length} entries from ${batchUrl}${ctx.dryRun ? ' (dry run)' : ''}`);
  const result = { uploaded: [], skipped: [], failed: [] };
  const seen = new Set();
  for (const [i, e] of entries.entries()) {
    const name = `org.lucee:${e.artifactId}:${e.version}`;
    log(`--- [${i + 1}/${entries.length}] ${name}`);
    try {
      if (seen.has(name)) throw new Error(`${name} is listed more than once in the batch`);
      seen.add(name);
      const r = await uploadOne({ ...e, ...ctx });
      result.uploaded.push(name + (r === 'dry-run' ? ' (dry run)' : ''));
    }
    catch (err) {
      if (err instanceof AlreadyExists) { log(`skipped: ${err.message}`, 'WARN'); result.skipped.push(name); }
      else { log(`failed: ${err.message}`, 'ERROR'); result.failed.push(`${name} (line ${e.line}): ${err.message}`); }
    }
  }
  log(`=== batch summary: ${entries.length} entries, ${result.uploaded.length} ${ctx.dryRun ? 'would be uploaded' : 'uploaded'}, ${result.skipped.length} skipped (already exist), ${result.failed.length} failed`);
  result.uploaded.forEach(n => log(`  ${ctx.dryRun ? 'would upload' : 'uploaded'}: ${n}`));
  result.skipped.forEach(n => log(`  skipped: ${n}`));
  result.failed.forEach(n => log(`  failed: ${n}`, 'ERROR'));
  if (result.failed.length) process.exitCode = 1;
}

async function run() {
  const artifactId = (process.env.INPUT_ARTIFACT_ID || '').trim();
  const version = (process.env.INPUT_VERSION || '').trim();
  const jarUrl = (process.env.INPUT_JAR_URL || '').trim();
  const pomUrl = (process.env.INPUT_POM_URL || '').trim();
  const batchUrl = (process.env.INPUT_BATCH_URL || '').trim();
  const dryRun = process.env.INPUT_DRY_RUN === 'true';
  const bucket = process.env.INPUT_S3_BUCKET;
  const region = process.env.INPUT_S3_REGION || 'us-east-1';
  if (!bucket && process.env.INPUT_S3_ACCESS_KEY) throw new Error('INPUT_S3_BUCKET is required with S3 credentials');
  if (batchUrl) {
    if (artifactId || version || jarUrl || pomUrl) throw new Error('use either batch_url or artifact_id, version and jar_url, not both');
    return runBatch(batchUrl, { dryRun, bucket, region });
  }
  await uploadOne({ artifactId, version, jarUrl, pomUrl, dryRun, bucket, region });
}

if (process.argv[1] && basename(process.argv[1]) === 'upload-maven-jar-to-s3.js') run().catch(e => { log(e.message, 'ERROR'); process.exit(1); });
