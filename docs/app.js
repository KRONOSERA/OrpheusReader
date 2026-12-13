'use strict';
const byId = id => document.getElementById(id);
const palette = byId('palette'), mode = byId('mode');
for (const name of Object.keys(themes)) palette.add(new Option(name, name));
palette.value = 'Sakura Night';
function paint() {
  const dark = mode.getAttribute('aria-pressed') === 'true';
  const colors = themes[palette.value][Number(dark)];
  ['--bg','--panel','--ink','--a','--b'].forEach((key,i) => byId('demo').style.setProperty(key, colors[i]));
  mode.textContent = dark ? 'Dark mode' : 'Light mode';
}
palette.onchange = paint;
mode.onclick = () => {
  mode.setAttribute('aria-pressed', String(mode.getAttribute('aria-pressed') !== 'true'));
  paint();
};
paint();
const repo = 'KRONOSERA/OrpheusReader';
const base = 'https://github.com/' + repo + '/releases/';
async function get(path) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 9000);
  try {
    const response = await fetch('https://api.github.com/repos/' + repo + path, {signal:controller.signal, credentials:'omit'});
    if (!response.ok) throw new Error('GitHub request failed');
    return await response.json();
  } finally { clearTimeout(timeout); }
}
const fmt = n => Number.isSafeInteger(n) && n >= 0 ? n.toLocaleString('en-US') : '—';
async function info() {
  const meta = await get('');
  byId('stars').textContent = fmt(meta.stargazers_count);
  byId('forks').textContent = fmt(meta.forks_count);
}
async function releases() {
  let entries = [], page = 1, batch;
  do {
    batch = await get('/releases?per_page=100&page=' + page++);
    entries = entries.concat(batch.filter(r => !r.draft));
  } while (batch.length === 100);
  const apks = r => r.assets.filter(a => /\.apk$/i.test(a.name) && a.state === 'uploaded');
  const total = entries.flatMap(apks).reduce((n,a) => n + a.download_count, 0);
  byId('downloads').textContent = fmt(total);
  const candidates = entries.filter(r => !r.prerelease).sort((a,b) => Date.parse(b.published_at) - Date.parse(a.published_at));
  if (!candidates.length) {
    byId('version').textContent = 'Pending';
    byId('build').textContent = 'No stable APK has been published yet. Check GitHub releases for previews.';
    return;
  }
  const latest = candidates[0];
  byId('version').textContent = latest.tag_name;
  const apk = apks(latest).find(a => /arm64/i.test(a.name) && a.browser_download_url.startsWith(base + 'download/'));
  if (!apk) {
    byId('build').textContent = 'Check the latest release notes for available packages and supported devices.';
    return;
  }
  byId('cta').href = apk.browser_download_url;
  byId('cta').textContent = 'Download APK ↓';
  byId('release').textContent = latest.tag_name + '  ·  Android 8.0+  /  ARM64  /  ' + (apk.size/1048576).toFixed(1) + ' MiB';
  byId('build').textContent = 'Download the ARM64 APK, open it on your phone and follow Android’s installation prompts. Look for Orpheus Manga in your apps.';
  byId('all').href = base + 'tag/' + encodeURIComponent(latest.tag_name);
  byId('all').textContent = 'Release notes ↗';
}
async function refresh() {
  byId('status').textContent = 'Checking GitHub…';
  const outcomes = await Promise.allSettled([info(), releases()]);
  const fails = outcomes.filter(r => r.status === 'rejected').length;
  byId('status').textContent = fails === 0 ? 'GitHub · Downloads count APK files across all public releases.' :
    'Some GitHub statistics are unavailable. A dash means the count is unknown.';
  if (outcomes[1].status === 'rejected') {
    byId('build').textContent = 'Release information is unavailable here. Check GitHub releases for the latest verified package.';
    byId('cta').textContent = 'Check releases ↗';
    byId('cta').href = base;
  }
}
if (location.protocol === 'https:' || location.protocol === 'http:') refresh();
