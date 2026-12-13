const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8775;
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

const name = (n, meta) => Object.assign({ n, note: '', done: false, added: '2026-12-11', kind: '' }, meta || {});
const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 8,
    slots: [
        [name('أحمد فتحي', { note: 'دفعت مقدم', added: '2026-12-09' }), name('منى سعيد', { done: true, added: '2026-12-02' }), name('سلمى محمد علي', { added: '2026-12-12' })],
        [name('أحمد فتحي', { added: '2026-12-11' }), name('محمد خالد'), name('هدى عبد الرحمن', { note: 'محجوز', added: '2026-12-05' })],
        [name('نور العزيز'), name('هشام عبد الله', { done: true })],
        [name('زينب حسن'), name('كريم فؤاد'), name('سعاد منصور')],
        [], [], [], [], [], [], [], [], [], [], []
    ],
    ship: [
        name('سمير جابر', { kind: 'ship', added: '2026-12-08' }),
        name('وليد سامي', { kind: 'return', note: 'مرتجع مقاس', added: '2026-12-10' })
    ]
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable',
        headless: 'new',
        args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none']
    });
    const page = await browser.newPage();
    await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });

    // splash shot first: no no-splash flag, no seeded data
    await page.goto(`http://localhost:${PORT}/index.html#/`, { waitUntil: 'load' });
    await wait(250);
    await page.screenshot({ path: path.join(SHOTS, '30-splash.png') });
    await wait(900);

    await page.evaluateOnNewDocument((d) => {
        sessionStorage.setItem('cf.nosplash', '1');
        if (!sessionStorage.getItem('seeded')) {
            localStorage.setItem('cf.data.v1', d);
            sessionStorage.setItem('seeded', '1');
        }
        window.fetch = function (url) {
            if (url.indexOf('identitytoolkit') !== -1 || url.indexOf('securetoken') !== -1) {
                return Promise.resolve({ ok: true, status: 200, json: function () { return Promise.resolve({ idToken: 't', id_token: 't', refreshToken: 'r', refresh_token: 'r', expiresIn: '3600', expires_in: '3600' }); }, text: function () { return Promise.resolve(''); } });
            }
            return Promise.resolve({
                ok: false, status: 404,
                json: function () { return Promise.resolve({}); },
                text: function () { return Promise.resolve('{"error":{"message":"The database (default) does not exist for project where-customer"}}'); }
            });
        };
    }, JSON.stringify(seed));

    const base = `http://localhost:${PORT}/index.html`;
    const shot = async (hash, file) => {
        await page.goto(base + hash, { waitUntil: 'load' });
        await wait(500);
        await page.screenshot({ path: path.join(SHOTS, file) });
    };

    await page.reload({ waitUntil: 'load' });
    await wait(600);
    await page.screenshot({ path: path.join(SHOTS, '31-search.png') });

    await page.type('#q', 'أحمد');
    await wait(400);
    await page.screenshot({ path: path.join(SHOTS, '32-search-result.png') });

    await shot('#/containers', '33-containers.png');
    await shot('#/c/1', '34-container.png');
    await shot('#/ship', '35-ship.png');
    await shot('#/import', '36-import.png');
    await shot('#/sync', '37-sync.png');

    // expanded row with the actions panel
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(500);
    await page.evaluate(() => {
        const rows = Array.from(document.querySelectorAll('.item .row'));
        const row = rows.find((r) => (r.querySelector('.name') || {}).textContent.trim() === 'أحمد فتحي');
        if (row) row.click();
    });
    await wait(450);
    await page.screenshot({ path: path.join(SHOTS, '38-name-actions.png') });

    await browser.close();
    server.close();
    console.log('shots done');
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
