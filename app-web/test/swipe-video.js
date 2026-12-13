// Records a short frame sequence of the swipe navigation + the black & white skin.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const OUT = '/downloads/apk-shots/swipe-frames';
const PORT = 8796;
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
        [nm('أحمد فتحي'), nm('منى سعيد', { done: true }), nm('سلمى محمد علي')],
        [nm('محمد خالد'), nm('هدى عبد الرحمن'), nm('نور العزيز')],
        [nm('هشام عبد الله'), nm('زينب حسن')],
        [nm('كريم فؤاد'), nm('سعاد منصور')],
        [], [], [], [], [], [], [], [], []
    ],
    ship: [nm('سمير جابر', { kind: 'ship' })],
    log: Array.from({ length: 8 }, (_, i) => ({ a: i % 2 ? 'add' : 'move', n: 'زبونة ' + (i + 1), c: (i % 13) + 1, to: i % 2 ? null : 2, t: Date.now() - i * 5400000, d: 'موبايل A1' }))
};

(async () => {
    fs.rmSync(OUT, { recursive: true, force: true });
    fs.mkdirSync(OUT, { recursive: true });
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

    let n = 0;
    const frame = async (times = 1) => {
        for (let i = 0; i < times; i += 1) {
            n += 1;
            await page.screenshot({ path: path.join(OUT, 'f-' + String(n).padStart(3, '0') + '.png') });
        }
    };
    const cdp = await page.target().createCDPSession();
    const drag = async (x0, y0, x1, y1, steps, frames) => {
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: x0, y: y0 }] });
        for (let i = 1; i <= steps; i += 1) {
            await cdp.send('Input.dispatchTouchEvent', {
                type: 'touchMove',
                touchPoints: [{ x: x0 + (x1 - x0) * (i / steps), y: y0 + (y1 - y0) * (i / steps) }]
            });
            if (frames && i % Math.ceil(steps / frames) === 0) await frame();
        }
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    };

    const base = `http://localhost:${PORT}/index.html`;
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(600);
    await frame(4);

    await page.type('#q', 'محمد');
    await wait(500);
    await frame(3);

    // swipe right -> containers, captured mid-drag
    await drag(80, 430, 330, 436, 18, 6);
    await wait(120);
    await frame(2);
    await wait(320);
    await frame(3);

    // open a container, then swipe back from the right edge
    await page.evaluate(() => document.querySelectorAll('.ccard')[1].click());
    await wait(500);
    await frame(3);
    await drag(384, 430, 120, 436, 16, 5);
    await wait(120);
    await frame(2);
    await wait(320);
    await frame(2);

    // swipe on to the sync screen
    await drag(80, 430, 330, 436, 16, 5);
    await wait(420);
    await frame(3);

    // coach marks from the header
    await page.evaluate(() => document.querySelector('[data-act="help-open"]').click());
    await wait(600);
    await frame(3);
    await page.evaluate(() => document.querySelector('[data-coach-act="next"]').click());
    await wait(500);
    await frame(2);
    await page.evaluate(() => document.querySelector('[data-coach-act="skip"]').click());
    await wait(400);
    await frame(2);

    // dark mode: the theme button cycles, so click until the page is dark
    for (let i = 0; i < 3; i += 1) {
        if ((await page.evaluate(() => document.documentElement.getAttribute('data-theme'))) === 'dark') break;
        await page.evaluate(() => document.querySelector('[data-act="theme"]').click());
        await wait(420);
    }
    await frame(3);
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(500);
    await frame(4);

    await browser.close();
    server.close();
    console.log('frames: ' + n);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
