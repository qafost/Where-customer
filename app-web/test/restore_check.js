const http = require('http'), fs = require('fs'), path = require('path');
const puppeteer = require('puppeteer-core');
const ASSETS = '/downloads/razmera-locator/assets';
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png' };
const server = http.createServer((req, res) => {
    const name = req.url === '/' ? 'index.html' : req.url.split('?')[0].slice(1);
    fs.readFile(path.join(ASSETS, name), (e, d) => {
        if (e) { res.writeHead(404); res.end('nf'); return; }
        res.writeHead(200, { 'Content-Type': TYPES[path.extname(name)] || 'application/octet-stream' }); res.end(d);
    });
});
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
(async () => {
    await new Promise((r) => server.listen(8768, r));
    const b = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome-stable', headless: 'new', args: ['--no-sandbox', '--disable-dev-shm-usage'] });
    const p = await b.newPage();
    await p.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
    const errs = []; p.on('pageerror', (e) => errs.push(String(e)));
    const url = 'http://localhost:8768/index.html';
    await p.goto(url + '#/containers', { waitUntil: 'load' }); await wait(300);
    await p.click('[data-act="backup-import"]'); await wait(150);
    const text = fs.readFileSync('/downloads/razmera-backup-sample64.json', 'utf8');
    await p.$eval('#import-box', (el, v) => { el.value = v; el.dispatchEvent(new Event('input', { bubbles: true })); }, text);
    await wait(150);
    await p.click('[data-act="restore"]'); await wait(400);
    const notice = await p.$eval('.notice', (el) => el.textContent.trim());
    const counts = await p.$$eval('.ccard-count', (els) => els.map((e) => e.textContent.trim()));
    const nums = await p.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    const fact = await p.$eval('#fact', (el) => el.textContent.trim());
    console.log(JSON.stringify({ notice, fact, nums: nums.join(','), c3: counts[2], c4: counts[3], c6: counts[5], c9: counts[8], c1: counts[0], errors: errs }, null, 1));
    await b.close(); server.close();
})().catch((e) => { console.error(e); process.exit(1); });
