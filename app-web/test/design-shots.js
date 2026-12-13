// Renders the two design directions for the same real screens (390x844).
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const MOCK = path.join(__dirname, '..', 'design', 'mock.css');
const SHOTS = '/downloads/apk-shots';
const PORT = 8781;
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
    limit: 0,
    slots: [
        [name('أحمد فتحي', { note: 'دفعت مقدم', added: '2026-12-09' }), name('منى سعيد', { done: true, added: '2026-12-02' }), name('سلمى محمد علي', { added: '2026-12-12' })],
        [name('محمد خالد'), name('هدى عبد الرحمن', { note: 'محجوز', added: '2026-12-05' }), name('نور العزيز')],
        [name('هشام عبد الله'), name('زينب حسن')],
        [name('كريم فؤاد'), name('سعاد منصور'), name('وليد سامي', { done: true })],
        [], [], [], [], [], [], [], [], [], []
    ],
    ship: [name('سمير جابر', { kind: 'ship' }), name('وليد سامي', { kind: 'return' })]
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable',
        headless: 'new',
        args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none']
    });
    const css = fs.readFileSync(MOCK, 'utf8');
    const ICONS = {
        'بحث': '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
        'الكونتينرات': '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><rect x="4" y="4" width="7" height="7" rx="2"/><rect x="13" y="4" width="7" height="7" rx="2"/><rect x="4" y="13" width="7" height="7" rx="2"/><rect x="13" y="13" width="7" height="7" rx="2"/></svg>',
        'استيراد': '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v10"/><path d="M8 11l4 4 4-4"/><path d="M5 18h14"/></svg>',
        'المزامنة': '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 12a8 8 0 0 1-13.6 5.7"/><path d="M4 12a8 8 0 0 1 13.6-5.7"/><path d="M17 3v4h-4"/><path d="M7 21v-4h4"/></svg>',
        'السجل': '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M6 7h12"/><path d="M6 12h12"/><path d="M6 17h8"/></svg>'
    };
    const addIcons = async (page, skin) => {
        if (skin !== 'b') return;
        await page.evaluate((icons) => {
            document.querySelectorAll('.nav a').forEach((a) => {
                const label = a.textContent.trim();
                a.innerHTML = (icons[label] || '') + '<span>' + label + '</span>';
            });
        }, ICONS);
    };
    const base = `http://localhost:${PORT}/index.html`;

    for (const skin of ['a', 'b']) {
        const page = await browser.newPage();
        await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
        await page.evaluateOnNewDocument((d, sk) => {
            localStorage.setItem('cf.sync.off', '1');
            sessionStorage.setItem('cf.nosplash', '1');
            if (!sessionStorage.getItem('seeded')) {
                localStorage.setItem('cf.data.v1', d);
                localStorage.setItem('cf.prefs.v1', JSON.stringify({ theme: 'light', sort: 'az', staleDays: 0, device: 'موبايل A1' }));
                sessionStorage.setItem('seeded', '1');
            }
            document.addEventListener('DOMContentLoaded', () => {
                document.documentElement.setAttribute('data-skin', sk);
            });
        }, JSON.stringify(seed), skin);
        await page.goto(base + '#/', { waitUntil: 'load' });
        await page.addStyleTag({ content: css });
        await page.evaluate((sk) => document.documentElement.setAttribute('data-skin', sk), skin);
        await addIcons(page, skin);
        await wait(500);
        await page.evaluate(() => {
            const q = document.getElementById('q');
            if (q) { q.value = 'محمد'; q.dispatchEvent(new Event('input', { bubbles: true })); }
        });
        await wait(400);
        await page.screenshot({ path: path.join(SHOTS, 'design-' + skin + '-home.png') });

        await page.goto(base + '#/c/2', { waitUntil: 'load' });
        await page.addStyleTag({ content: css });
        await page.evaluate((sk) => document.documentElement.setAttribute('data-skin', sk), skin);
        await addIcons(page, skin);
        await wait(500);
        await page.screenshot({ path: path.join(SHOTS, 'design-' + skin + '-container.png') });
        await page.goto(base + '#/containers', { waitUntil: 'load' });
        await page.addStyleTag({ content: css });
        await page.evaluate((sk) => document.documentElement.setAttribute('data-skin', sk), skin);
        await addIcons(page, skin);
        await wait(500);
        await page.screenshot({ path: path.join(SHOTS, 'design-' + skin + '-grid.png') });
        await page.close();
    }

    await browser.close();
    server.close();
    console.log('shots ready');
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
