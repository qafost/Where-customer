// Swipe navigation: horizontal paging between the main tabs, edge-swipe back
// from a container, vertical scroll unaffected, and nothing moving inside a sheet.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const PORT = 8797;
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
const nm = (n, m) => Object.assign({ n, note: '', done: false, added: '2026-12-11', kind: '' }, m || {});
const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 20,
    slots: [
        [nm('أحمد فتحي'), nm('منى سعيد', { done: true }), nm('سلمى محمد علي'), nm('نورا سمير'), nm('أمينة رشدي')],
        [nm('محمد خالد'), nm('هدى عبد الرحمن')],
        [nm('هشام عبد الله')],
        [], [], [], [], [], [], [], [], [], []
    ],
    ship: [nm('سمير جابر', { kind: 'ship' })],
    log: Array.from({ length: 12 }, (_, i) => ({ a: 'add', n: 'زبونة ' + (i + 1), c: 1, t: Date.now() - i * 3600000, d: 'موبايل A1' }))
};

let pass = 0, fail = 0;
const check = (name, ok, extra) => {
    if (ok) { pass += 1; console.log('ok   ' + name + (extra ? ' — ' + extra : '')); }
    else { fail += 1; console.log('FAIL ' + name + (extra ? ' — ' + extra : '')); }
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable', headless: 'new',
        args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none']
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
    const cdp = await page.target().createCDPSession();
    const drag = async (x0, y0, x1, y1, steps = 12, holdMs = 12) => {
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: x0, y: y0 }] });
        for (let i = 1; i <= steps; i += 1) {
            await cdp.send('Input.dispatchTouchEvent', {
                type: 'touchMove',
                touchPoints: [{ x: x0 + (x1 - x0) * (i / steps), y: y0 + (y1 - y0) * (i / steps) }]
            });
            await wait(holdMs);
        }
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    };
    const hash = () => page.evaluate(() => location.hash);
    const base = `http://localhost:${PORT}/index.html`;

    // 1. home -> swipe right -> containers
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(500);
    check('home is the start', (await hash()) === '#/', await hash());
    await drag(90, 420, 320, 424);
    await wait(420);
    check('swipe right goes to the containers tab', (await hash()) === '#/containers', await hash());
    const activeAfter = await page.evaluate(() => document.querySelector('.nav a.is-active').textContent.trim());
    check('the bottom nav follows the swipe', activeAfter === 'الكونتينرات', activeAfter);

    // 2. swipe left goes back to search
    await drag(330, 430, 80, 434);
    await wait(420);
    check('swipe left goes back to search', (await hash()) === '#/', await hash());

    // 3. vertical drag scrolls, never changes tab
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(400);
    const beforeY = await page.evaluate(() => window.scrollY);
    await drag(195, 600, 199, 240, 10, 16);
    await wait(400);
    const afterY = await page.evaluate(() => window.scrollY);
    check('a vertical drag scrolls the list', afterY > beforeY + 40, beforeY + ' -> ' + afterY);
    check('a vertical drag never changes the tab', (await hash()) === '#/containers', await hash());

    // 4. edge swipe back from a container
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    await drag(384, 420, 120, 424);
    await wait(450);
    check('edge swipe from the right edge returns to the containers list', (await hash()) === '#/containers', await hash());

    // 5. swiping inside the quick-add sheet must not navigate or close it
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(400);
    await page.click('[data-act="fab-open"]');
    await wait(350);
    await drag(200, 700, 350, 704);
    await wait(350);
    check('swiping inside the sheet does not navigate', (await hash()) === '#/containers', await hash());
    const sheetOpen = await page.evaluate(() => !!document.querySelector('.sheet') && document.body.classList.contains('is-sheet'));
    check('the quick-add sheet stays open', sheetOpen === true, String(sheetOpen));
    await page.click('[data-act="fab-close"]');
    await wait(300);

    // 6. a short drag springs back instead of switching
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    await drag(150, 420, 200, 424, 6);
    await wait(400);
    check('a short drag springs back', (await hash()) === '#/', await hash());
    const restored = await page.evaluate(() => getComputedStyle(document.getElementById('screen')).transform);
    check('the screen is back in place', restored === 'none' || restored === 'matrix(1, 0, 0, 1, 0, 0)', restored);

    // 6b. two swipes from containers reach sync then log (nav order)
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(400);
    await drag(80, 430, 330, 434, 14);
    await wait(420);
    check('swipe from containers goes to sync', (await hash()) === '#/sync', await hash());
    await drag(80, 430, 330, 434, 14);
    await wait(420);
    check('the next swipe goes to the log', (await hash()) === '#/log', await hash());

    // 6c. the coach marks walk the real controls
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    await page.click('[data-act="help-open"]');
    await wait(450);
    const coachTip = await page.evaluate(() => {
        const t = document.querySelector('.coach-tip');
        const hole = document.querySelector('.coach-hole');
        return t ? { title: t.querySelector('.coach-title').textContent.trim(), hole: !!hole && hole.style.display !== 'none' } : null;
    });
    check('the coach opens on a real control', !!coachTip && coachTip.hole === true, JSON.stringify(coachTip));
    check('the first step explains the search box', coachTip && coachTip.title === 'البحث', coachTip && coachTip.title);
    await page.click('[data-coach-act="next"]');
    await wait(300);
    const second = await page.evaluate(() => document.querySelector('.coach-title').textContent.trim());
    check('next moves to the following control', second === 'المايك', second);
    await page.click('[data-coach-act="skip"]');
    await wait(300);
    check('the coach closes', (await page.evaluate(() => !document.querySelector('.coach'))) === true);

    // 7. tapping a tab still works and animates
    await page.click('.nav a[data-nav="log"]');
    await wait(60);
    const midTransform = await page.evaluate(() => getComputedStyle(document.getElementById('screen')).transform);
    await wait(400);
    check('tapping a nav item changes the screen', (await hash()) === '#/log', await hash());
    check('tapping a nav item slides the page in', midTransform !== 'none' && midTransform !== 'matrix(1, 0, 0, 1, 0, 0)', midTransform);
    const logVisible = await page.evaluate(() => !!document.querySelector('.logrow'));
    check('the log screen rendered', logVisible === true, String(logVisible));

    await browser.close();
    server.close();
    console.log(fail ? 'FAILED ' + fail + ' of ' + (pass + fail) : 'ALL PASS (' + pass + ')');
    process.exit(fail ? 1 : 0);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
