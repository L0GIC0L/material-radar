// Draws the app's own map styles with MapLibre in a browser, so that they can be looked at without a phone.
//
//   ./gradlew :shared:testDebugUnitTest --tests '*BaseMapTest'  writes the styles to shared/build/map
//   cd scripts/map && npm install
//   node preview.mjs                                            checks every style
//   node preview.mjs '[{"out":"a.png","style":"theme-dark.json","lon":-97.4,"lat":35.2,"zoom":7,"radar":"vivid","marks":true}]'
//
// A job also takes w, h, dpr, alerts, pins (GeoJSON) and wait (ms).
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateStyleMin } from '@maplibre/maplibre-gl-style-spec';

// Unlike import, this also finds a Playwright that is installed for the whole machine.
const { chromium } = createRequire(import.meta.url)('playwright');
const here = path.dirname(fileURLToPath(import.meta.url));
const styles = path.join(here, '../../shared/build/map');

if (!process.argv[2]) {
  let bad = 0;
  for (const file of fs.readdirSync(styles).filter((f) => /-(dark|light)\.json$/.test(f))) {
    const errors = validateStyleMin(JSON.parse(fs.readFileSync(path.join(styles, file))));
    if (errors.length) { bad++; console.log(file, errors.map((e) => e.message).join('\n  ')); }
  }
  console.log(`styles with errors: ${bad}`);
  process.exit(bad ? 1 : 0);
}

const jobs = JSON.parse(process.argv[2]);
const types = { '.mjs': 'text/javascript', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.png': 'image/png' };
const page0 = '<!doctype html><link rel=stylesheet href="/node_modules/maplibre-gl/dist/maplibre-gl.css"><style>body{margin:0}#m{position:absolute;inset:0}</style><div id=m></div>';
const server = http.createServer((request, answer) => {
  const { pathname } = new URL(request.url, 'http://localhost');
  if (pathname === '/') return answer.setHeader('content-type', 'text/html').end(page0);
  const root = pathname.startsWith('/m/') ? styles : path.join(here, 'node_modules');
  const file = path.join(root, pathname.replace(/^\/(m|node_modules)\//, ''));
  if (!file.startsWith(root) || !fs.existsSync(file)) return answer.writeHead(404).end();
  answer.setHeader('content-type', types[path.extname(file)] ?? 'application/octet-stream').end(fs.readFileSync(file));
});
await new Promise((done) => server.listen(0, '127.0.0.1', done));

const browser = await chromium.launch({
  args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'],
  proxy: process.env.HTTPS_PROXY ? { server: process.env.HTTPS_PROXY, bypass: 'localhost,127.0.0.1' } : undefined,
});
await Promise.all(jobs.map(async (job) => {
  const page = await browser.newPage({ viewport: { width: job.w ?? 411, height: job.h ?? 700 }, deviceScaleFactor: job.dpr ?? 2 });
  const errors = new Set();
  page.on('console', (m) => { if (['error', 'warning'].includes(m.type())) errors.add(m.text()); });
  page.on('pageerror', (e) => errors.add(e.message));
  await page.goto(`http://localhost:${server.address().port}/`);
  await page.evaluate(async (j) => {
    const gl = await import('/node_modules/maplibre-gl/dist/maplibre-gl.mjs');
    const { Map } = gl.default?.Map ? gl.default : gl;
    const read = async (name) => (await fetch(`/m/${name}`)).json();
    const style = await read(j.style);
    if (j.marks) style.sources.marks.data = await read('marks.json');
    if (j.pins) style.sources.pins.data = j.pins;
    if (j.alerts) style.layers.find((l) => l.id === 'alerts').layout.visibility = 'visible';
    const map = new Map({ container: 'm', style, center: [j.lon, j.lat], zoom: j.zoom, attributionControl: false, fadeDuration: 0 });
    map.on('styleimagemissing', async ({ id }) => {
      const image = await map.loadImage(`/m/signs/${id.replace('#', '_')}.png`).catch(() => null);
      if (image && !map.hasImage(id)) map.addImage(id, image.data, { pixelRatio: 2 });
    });
    await new Promise((done) => map.once('load', done));
    if (j.radar) {
      const [w, s, e, n] = await read('radar.json');
      map.addSource('radar', { type: 'image', url: `/m/radar-${j.radar}.png`, coordinates: [[w, n], [e, n], [e, s], [w, s]] });
      map.addLayer({ id: 'radar', type: 'raster', source: 'radar', paint: { 'raster-opacity': 0.85, 'raster-fade-duration': 0 } }, 'roads-small');
    }
    await Promise.race([new Promise((done) => map.once('idle', done)), new Promise((done) => setTimeout(done, 20000))]);
  }, job);
  await page.waitForTimeout(job.wait ?? 600);
  await page.screenshot({ path: job.out });
  console.log(job.out, [...errors].slice(0, 5).join(' | ').slice(0, 700));
  await page.close();
}));
await browser.close();
server.close();
