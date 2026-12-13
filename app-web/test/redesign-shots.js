// Screenshots of the merged design across every screen (390x844).
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8783;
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
const nm = (n, meta) => Object.assign({ n, note: '', done: false, added: '2026-12-11', kind: '' }, meta || {});

const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 20,
    slots: [
        [nm('أحمد فتحي', { note: 'دفعت مقدم', added: '2026-12-09' }), nm('منى سعيد', { done: true, added: '2026-12-02' }), nm('سلمى محمد علي', { added: '2026-12-12' })],
        [nm('محمد خالد'), nm('هدى عبد الرحمن', { note: 'محجوز', added: '2026-11-20' }), nm('نور العزيز')],
        [nm('هشام عبد الله'), nm('زينب حسن')],
        [nm('كريم فؤاد'), nm('سعاد منصور'), nm('وليد سامي', { done: true })],
        [], [], [], [], [], [], [], [], [], []
    ],
    ship: [nm('سمير جابر', { kind: 'ship' }), nm('وليد سامي', { kind: 'return' })]
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable',
        headless: 'new',
        args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none',
            '--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', '--autoplay-policy=no-user-gesture-required']
    });
    const page = await browser.newPage();
    await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
    await page.evaluateOnNewDocument((d) => {
        localStorage.setItem('cf.sync.off', '1');
        sessionStorage.setItem('cf.nosplash', '1');
        if (!sessionStorage.getItem('seeded')) {
            localStorage.setItem('cf.data.v1', d);
            localStorage.setItem('cf.prefs.v1', JSON.stringify({ theme: 'light', sort: 'az', staleDays: 30, device: 'موبايل A1' }));
            sessionStorage.setItem('seeded', '1');
        }
    }, JSON.stringify(seed));

    const base = `http://localhost:${PORT}/index.html`;
    const shot = async (file) => {
        await page.evaluate(() => { if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); });
        await wait(220);
        await page.screenshot({ path: path.join(SHOTS, file) });
    };

    // 1. home, empty query
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(450);
    await shot('v3-01-home.png');

    // 2. home with results + suggestions
    await page.type('#q', 'محمد');
    await wait(400);
    await shot('v3-02-home-results.png');

    // 3. no results state
    await page.$eval('#q', (el) => { el.value = ''; });
    await page.type('#q', 'زل');
    await wait(350);
    await shot('v3-03-home-empty-results.png');

    // 4. containers
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-04-containers.png');

    // 4b. last container row scrolled clear of the FAB and the nav
    const geomOf = async (sel) => page.evaluate((s) => {
        const nav = document.querySelector('.nav').getBoundingClientRect();
        const fabEl = null;
        const fab = fabEl && !fabEl.hidden ? fabEl.getBoundingClientRect() : null;
        const rows = document.querySelectorAll(s);
        const last = rows.length ? rows[rows.length - 1].getBoundingClientRect() : null;
        return {
            rows: rows.length, navTop: Math.round(nav.top), navH: Math.round(nav.height),
            fabTop: fab ? Math.round(fab.top) : null,
            lastRowTop: last ? Math.round(last.top) : null,
            lastRowBottom: last ? Math.round(last.bottom) : null,
            underNav: last ? last.bottom > nav.top : null,
            underFab: last && fab ? last.bottom > fab.top : null
        };
    }, sel);
    await page.evaluate(() => {
        const rows = document.querySelectorAll('.ccard');
        if (rows.length) rows[rows.length - 1].scrollIntoView({ block: 'center' });
    });
    await wait(450);
    console.log('containers last-row', JSON.stringify(await geomOf('.ccard')));
    await shot('v3-15-containers-bottom.png');

    // 5. container
    await page.goto(base + '#/c/2', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-05-container.png');

    // 5b. last name row scrolled clear of the FAB
    await page.evaluate(() => {
        const rows = document.querySelectorAll('.item .row, .srow');
        if (rows.length) rows[rows.length - 1].scrollIntoView({ block: 'center' });
    });
    await wait(450);
    console.log('container last-row', JSON.stringify(await geomOf('.item .row, .srow')));
    await shot('v3-16-container-bottom.png');

    // 6. name actions + note panel + voice
    await page.click('.row');
    await wait(250);
    await page.click('[data-act="note-open"]');
    await wait(300);
    await page.evaluate(() => {
        const btn = document.querySelector('[data-act="rec-start"]');
        if (btn) btn.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
    });
    await wait(2300);
    await page.evaluate(() => document.body.dispatchEvent(new PointerEvent('pointerup', { bubbles: true })));
    await wait(1200);
    await page.evaluate(() => {
        const box = document.querySelector('.voicebox');
        if (box) box.scrollIntoView({ block: 'center' });
    });
    await wait(250);
    await shot('v3-06-name-voice.png');

    // 7. multi select
    await page.goto(base + '#/c/2', { waitUntil: 'load' });
    await wait(350);
    await page.click('[data-act="sel-start"]');
    await wait(250);
    await page.click('[data-act="sel-toggle"][data-name="محمد خالد"]');
    await wait(250);
    await shot('v3-07-multi-select.png');

    // 8. number picker
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(350);
    await page.click('[data-act="num-open-new"]');
    await wait(300);
    await page.evaluate(() => {
        const card = document.querySelector('.numcard');
        if (card) card.scrollIntoView({ block: 'center' });
    });
    await wait(250);
    await shot('v3-08-number-picker.png');

    // 9. import
    await page.goto(base + '#/import', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-09-import.png');

    // 10. sync
    await page.goto(base + '#/sync', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-10-sync.png');

    // 11. log
    await page.goto(base + '#/log', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-11-log.png');

    // 11b. quick-add sheet (FAB)
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(350);
    await page.evaluate(() => document.querySelector('[data-act="fab-open"]').click());
    await wait(320);
    await page.type('#fab-text', 'سلمى محمد علي\nهدى عبد الرحمن');
    await wait(320);
    await shot('v3-14-quick-add.png');

    // 11d. coach marks over the real controls
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(350);
    await page.evaluate(() => { localStorage.removeItem('cf.help.v1'); });
    await page.evaluate(() => document.querySelector('[data-act="help-open"]').click());
    await wait(450);
    await shot('v3-18-coach.png');
    await page.evaluate(() => document.querySelector('[data-coach-act="next"]').click());
    await wait(350);
    await shot('v3-19-coach-2.png');
    await page.evaluate(() => document.querySelector('[data-coach-act="skip"]').click());
    await wait(250);

    // 12. dark home + container
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(300);
    await page.click('[data-act="theme"]');
    await wait(200);
    await page.click('[data-act="theme"]');
    await wait(350);
    await page.type('#q', 'أحمد');
    await wait(350);
    await shot('v3-12-dark-home.png');
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    await shot('v3-13-dark-container.png');
    await browser.close();
    server.close();
    console.log('shots ready');
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
