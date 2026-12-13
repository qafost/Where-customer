// The copy that lives outside app storage: restore on a fresh install, save on every change.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const PORT = 8793;
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png', '.woff2': 'font/woff2' };
const server = http.createServer((req, res) => {
    const name = req.url === '/' ? 'index.html' : req.url.split('?')[0].slice(1);
    fs.readFile(path.join(ASSETS, name), (err, data) => {
        if (err) { res.writeHead(404); res.end('nf'); return; }
        res.writeHead(200, { 'Content-Type': TYPES[path.extname(name)] || 'application/octet-stream' });
        res.end(data);
    });
});
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const nm = (n, m) => Object.assign({ n, note: '', done: false, added: '2026-12-13', kind: '' }, m || {});

const saved = {
    v: 1,
    savedAt: 1765600000000,
    code: 'ABC234',
    data: {
        count: 13,
        numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
        limit: 0,
        slots: [[nm('ريهام سيد'), nm('منى سعيد')], [nm('هدى عبد الرحمن')], [], [], [], [], [], [], [], [], [], [], []],
        ship: []
    }
};

let pass = 0, fail = 0;
const check = (n, ok, extra) => { if (ok) { pass++; console.log('ok   ' + n + (extra ? ' — ' + extra : '')); } else { fail++; console.log('FAIL ' + n + (extra ? ' — ' + extra : '')); } };

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome-stable', headless: 'new', args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none'] });
    const base = `http://localhost:${PORT}/index.html`;
    const errors = [];
    const open = async (withSeed) => {
        const ctx = await browser.createBrowserContext();
        const page = await ctx.newPage();
        page.on('pageerror', (e) => errors.push(String(e)));
        await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
        await page.evaluateOnNewDocument((payload) => {
            sessionStorage.setItem('cf.nosplash', '1');
            localStorage.setItem('cf.help.v1', '1');
            localStorage.setItem('cf.sync.off', '1'); // keep the network out of this test
            localStorage.setItem('cf.test.seed', payload || '');
            window.AndroidBackup = {
                save: function (json) { localStorage.setItem('cf.test.saved', json); },
                load: function () { return localStorage.getItem('cf.test.seed') || ''; },
                location: function () { return 'Download/Razmera/razmera-locator-backup.json'; }
            };
        }, withSeed ? JSON.stringify(saved) : '');
        await page.goto(base + '#/', { waitUntil: 'load' });
        await wait(900);
        return page;
    };

    // 1. fresh install with an outside copy: the names come back by themselves
    const fresh = await open(true);
    const restored = await fresh.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return (raw.slots || []).reduce((n, s) => n + (Array.isArray(s) ? s.length : 0), 0);
    });
    check('a fresh install restores the names from the outside copy', restored === 3, String(restored));
    const code = await fresh.evaluate(() => window.StoreSync.code());
    check('the store code comes back too', code === 'ABC234', code);
    const notice = await fresh.evaluate(() => { const el = document.querySelector('.notice'); return el ? el.textContent : ''; });
    check('the app says where the names came from', notice.indexOf('النسخة الاحتياطية') > -1, notice.slice(0, 60));
    const restoredShown = await fresh.evaluate(async () => { location.hash = '#/c/1'; await new Promise((r) => setTimeout(r, 400)); return document.body.innerText.indexOf('ريهام سيد') > -1; });
    check('the restored names show on the container screen', restoredShown === true, String(restoredShown));

    // 2. every change writes the outside copy, with the code inside
    await fresh.evaluate(async () => {
        location.hash = '#/c/2';
        await new Promise((r) => setTimeout(r, 350));
        const input = document.getElementById('quick-add');
        if (input) { input.value = 'سلمى محمد'; input.dispatchEvent(new Event('input', { bubbles: true })); }
        const add = document.querySelector('[data-act="quick-add"]');
        if (add) add.click();
    });
    await wait(700);
    const written = await fresh.evaluate(() => localStorage.getItem('cf.test.saved') || '');
    let parsed = null;
    try { parsed = JSON.parse(written); } catch (e) { parsed = null; }
    check('the outside copy is rewritten after a change', !!parsed && Array.isArray(parsed.data.slots), written ? 'bytes ' + written.length : 'nothing written');
    const names = parsed ? parsed.data.slots.reduce((n, s) => n + (Array.isArray(s) ? s.length : 0), 0) : 0;
    check('the outside copy carries every name', names >= 3, String(names));
    check('the outside copy carries the store code', !!parsed && parsed.code === 'ABC234', parsed && parsed.code);

    // 3. with no outside copy and no data, the app starts empty (no false restore)
    const empty = await open(false);
    const emptyNames = await empty.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return (raw.slots || []).reduce((n, s) => n + (Array.isArray(s) ? s.length : 0), 0);
    });
    check('no backup means an empty start, not a crash', emptyNames === 0, String(emptyNames));
    check('no page errors', errors.length === 0, errors.join(' | '));

    await browser.close();
    server.close();
    console.log(fail ? 'FAILED ' + fail + ' of ' + (pass + fail) : 'ALL PASS (' + pass + ')');
    process.exit(fail ? 1 : 0);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
