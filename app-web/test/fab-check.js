// Geometry check: with every list scrolled to its end, the last row must clear
// the bottom nav and the FAB.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const PORT = 8791;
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
        [nm('أحمد فتحي', { note: 'دفعت مقدم' }), nm('منى سعيد', { done: true }), nm('سلمى محمد علي'), nm('نورا سمير'), nm('أمينة رشدي'), nm('هالة كمال'), nm('رانيا عادل'), nm('شيماء فوزي'), nm('إيمان صبري'), nm('عبير مجدي')],
        [nm('محمد خالد'), nm('هدى عبد الرحمن'), nm('نور العزيز')],
        [nm('هشام عبد الله'), nm('زينب حسن')],
        [nm('كريم فؤاد'), nm('سعاد منصور'), nm('وليد سامي', { done: true })],
        [], [], [], [], [], [], [], [], [], []
    ],
    ship: [nm('سمير جابر', { kind: 'ship' }), nm('وليد سامي', { kind: 'return' })],
    log: Array.from({ length: 30 }, (_, i) => ({ a: i % 3 ? 'add' : 'move', n: 'زبونة ' + (i + 1), c: (i % 13) + 1, t: Date.now() - i * 3600 * 1000, d: 'موبايل A1' }))
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome-stable', headless: 'new', args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none'] });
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

    // every interactive element on the page, checked against the FAB and the nav,
    // in the worst position: scrolled all the way down, and at the top.
    const audit = async (label) => {
        const res = [];
        for (const mode of ['top', 'bottom']) {
            await page.evaluate((m) => {
                window.scrollTo(0, m === 'bottom' ? document.documentElement.scrollHeight : 0);
            }, mode);
            await wait(400);
            const g = await page.evaluate(() => {
                const nav = document.querySelector('.nav').getBoundingClientRect();
                // there is no floating button any more: only the nav may overlap content
                const fab = null;
                const hits = [];
                document.querySelectorAll('button, input, textarea, select, a, .numchip').forEach((el) => {
                    if (el.closest('.nav') || el.id === 'fab') return;
                    const r = el.getBoundingClientRect();
                    if (r.width < 4 || r.height < 4) return;
                    if (r.bottom < 0 || r.top > window.innerHeight) return;
                    const overFab = fab && r.right > fab.left && r.left < fab.right && r.bottom > fab.top && r.top < fab.bottom;
                    const overNav = r.bottom > nav.top && r.top < nav.bottom && r.right > nav.left && r.left < nav.right;
                    if (overFab || overNav) {
                        hits.push({
                            tag: el.tagName.toLowerCase(),
                            act: el.getAttribute('data-act') || '',
                            id: el.id || '',
                            text: (el.textContent || el.value || '').trim().slice(0, 22),
                            overFab: !!overFab, overNav: !!overNav,
                            rect: [Math.round(r.top), Math.round(r.bottom)]
                        });
                    }
                });
                return { scrollY: Math.round(window.scrollY), maxScroll: Math.round(document.documentElement.scrollHeight - window.innerHeight), hits };
            });
            res.push({ mode, ...g });
        }
        // rows scrolling under the fixed nav mid-list are normal; at the end of the list nothing may be covered
        const bad = res.filter((r) => r.mode === 'bottom' && r.hits.length);
        console.log((bad.length ? 'FAIL ' : 'ok   ') + label + ' ' + JSON.stringify(res));
        return bad.length;
    };

    let fails = 0;
let pass = 0;
const check = (n, ok, extra) => { if (ok) { pass++; console.log('ok   ' + n + (extra ? ' — ' + extra : '')); } else { fail++; fails++; console.log('FAIL ' + n + (extra ? ' — ' + extra : '')); } };
let fail = 0;
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    const floating = await page.evaluate(() => {
        const bad = [];
        document.querySelectorAll('body *').forEach((el) => {
            const cs = getComputedStyle(el);
            if (cs.position === 'fixed' && !el.closest('.nav') && !el.classList.contains('nav') &&
                !el.classList.contains('sheetwrap') && !el.classList.contains('coach') && !el.closest('.coach')) {
                bad.push(el.tagName + '.' + el.className);
            }
        });
        return bad;
    });
    check('no floating controls over the content', floating.length === 0, floating.join(','));
    const addVisible = await page.evaluate(() => {
        const b = document.querySelector('[data-act="fab-open"]');
        if (!b) return false;
        const r = b.getBoundingClientRect();
        return r.top >= 0 && r.bottom <= 120;
    });
    check('the add button sits in the app bar', addVisible === true, String(addVisible));
    const screens = [
        ['containers', '#/containers'],
        ['container 1', '#/c/1'],
        ['container 2', '#/c/2'],
        ['log', '#/log'],
        ['sync', '#/sync'],
        ['import', '#/import'],
        ['home empty', '#/']
    ];
    for (const [label, hash] of screens) {
        await page.goto(base + hash, { waitUntil: 'load' });
        await wait(500);
        fails += await audit(label);
    }
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    await page.type('#q', 'ا');
    await wait(500);
    fails += await audit('search results');

    await browser.close();
    server.close();
    console.log(fails ? 'FAB CHECK FAILED ' + fails : 'FAB CHECK OK');
    process.exit(fails ? 1 : 0);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
