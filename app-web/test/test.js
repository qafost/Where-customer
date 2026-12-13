const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8765;
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8' };

const server = http.createServer((req, res) => {
    const name = req.url === '/' ? 'index.html' : req.url.split('?')[0].slice(1);
    const file = path.join(ASSETS, name);
    fs.readFile(file, (err, data) => {
        if (err) { res.writeHead(404); res.end('nf'); return; }
        res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream' });
        res.end(data);
    });
});

const seed = {
    count: 13,
    slots: [
        ['محمد خالد', 'منى سعيد', 'أحمد فتحي', 'هدى عبد الرحمن', 'سيد إبراهيم'],
        [], [], ['نهى مصطفى', 'كريم عبد الله', 'سمر حسن', 'عمرو جابر'],
        [], [], ['إيمان صبري', 'طارق شعبان', 'ياسمين فؤاد'],
        [], [], [], [],
        ['رضا الجندي', 'شيماء علي', 'وليد رمضان', 'دينا سمير'],
        [], []
    ]
};

const results = [];
function check(name, ok, extra) { results.push({ name, ok, extra: extra || '' }); }

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable',
        headless: 'new',
        args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none']
    });
    const page = await browser.newPage();
    await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
    page.on('pageerror', (e) => results.push({ name: 'pageerror', ok: false, extra: String(e) }));

    await page.evaluateOnNewDocument((data) => {
        localStorage.setItem('cf.sync.off', '1');
        sessionStorage.setItem('cf.nosplash', '1');
        if (!sessionStorage.getItem('seeded')) {
            localStorage.setItem('cf.data.v1', data);
            sessionStorage.setItem('seeded', '1');
        }
    }, JSON.stringify(seed));

    const url = `http://localhost:${PORT}/index.html`;
    await page.goto(url, { waitUntil: 'load' });
    await new Promise((r) => setTimeout(r, 400));

    const fact0 = await page.$eval('#fact', (el) => el.textContent.trim());
    check('home fact', fact0 === '16 اسم في 13 كونتينر', fact0);
    await page.screenshot({ path: path.join(SHOTS, '1-home.png') });

    await page.type('#q', 'محم');
    await new Promise((r) => setTimeout(r, 300));
    const rows = await page.$$eval('.list .row .name', (els) => els.map((e) => e.textContent.trim()));
    check('search محم', rows.length === 1 && rows[0] === 'محمد خالد', JSON.stringify(rows));
    const chip = await page.$eval('.list .chip', (el) => el.textContent.trim());
    check('chip', chip === 'كونتينر 1', chip);
    await page.screenshot({ path: path.join(SHOTS, '2-search.png') });

    await page.click('.list .row');
    await new Promise((r) => setTimeout(r, 250));
    const moveBtns = await page.$$eval('.movebtn', (els) => els.length);
    check('move buttons', moveBtns === 12, String(moveBtns));
    await page.screenshot({ path: path.join(SHOTS, '3-move.png') });

    const seventh = await page.$$eval('.movebtn', (els) => els.findIndex((e) => e.textContent.trim() === '7'));
    await (await page.$$('.movebtn'))[seventh].click();
    await new Promise((r) => setTimeout(r, 250));
    const notice = await page.$eval('.notice', (el) => el.textContent.trim());
    check('move notice', notice === 'اتنقلت لكونتينر 7', notice);
    const fact1 = await page.$eval('#fact', (el) => el.textContent.trim());
    check('total after move', fact1 === '16 اسم في 13 كونتينر', fact1);

    await page.goto(url + '#/containers', { waitUntil: 'load' });
    await new Promise((r) => setTimeout(r, 300));
    const c1 = await page.$eval('.ccard .ccard-count', (el) => el.textContent.trim());
    check('container 1 count after move', c1 === '4 أسماء', c1);
    await page.screenshot({ path: path.join(SHOTS, '4-containers.png') });

    await page.goto(url + '#/c/7', { waitUntil: 'load' });
    await new Promise((r) => setTimeout(r, 300));
    const names7 = await page.$$eval('.list .row .name', (els) => els.map((e) => e.textContent.trim()));
    check('container 7 has moved name', names7.indexOf('محمد خالد') !== -1, JSON.stringify(names7));
    await page.screenshot({ path: path.join(SHOTS, '5-container.png') });

    await page.click('[data-act="paste-open"]');
    await new Promise((r) => setTimeout(r, 250));
    await page.type('#paste', 'سلمى عادل\nحسام الدين\nمروة نبيل');
    await new Promise((r) => setTimeout(r, 250));
    const addLabel = await page.$eval('[data-act="add-names"]', (el) => el.textContent.trim());
    check('paste button label', addLabel === 'أضف 3 أسماء', addLabel);
    await page.screenshot({ path: path.join(SHOTS, '6-paste.png') });
    await page.click('[data-act="add-names"]');
    await new Promise((r) => setTimeout(r, 300));
    const notice2 = await page.$eval('.notice', (el) => el.textContent.trim());
    check('add notice', notice2 === 'اتضاف 3 أسماء.', notice2);

    // persistence across reload
    await page.reload({ waitUntil: 'load' });
    await new Promise((r) => setTimeout(r, 400));
    const fact2 = await page.$eval('#fact', (el) => el.textContent.trim());
    check('persists after reload', fact2 === '19 اسم في 13 كونتينر', fact2);

    await page.goto(url + '#/containers', { waitUntil: 'load' });
    await new Promise((r) => setTimeout(r, 300));
    await page.click('[data-act="backup-export"]');
    await new Promise((r) => setTimeout(r, 250));
    const exported = await page.$eval('#export-box', (el) => el.value);
    let parsed = null;
    try { parsed = JSON.parse(exported); } catch (e) {}
    check('export JSON valid', !!parsed && parsed.containers.length === 13 && parsed.containers[6].length === 7, JSON.stringify(parsed && parsed.containers.map(c=>c.length)));
    await page.screenshot({ path: path.join(SHOTS, '7-export.png') });

    await page.click('[data-act="backup-close"]');
    await new Promise((r) => setTimeout(r, 200));
    await page.click('[data-act="backup-import"]');
    await new Promise((r) => setTimeout(r, 200));
    const badJson = '{"app":"container-finder","version":1,"containers":[["سلمى عادل"],["حسام الدين","مروة نبيل"]]}';
    await page.type('#import-box', badJson);
    await new Promise((r) => setTimeout(r, 200));
    await page.screenshot({ path: path.join(SHOTS, '8-import.png') });
    await page.click('[data-act="restore"]');
    await new Promise((r) => setTimeout(r, 300));
    const notice3 = await page.$eval('.notice', (el) => el.textContent.trim());
    check('restore notice', notice3 === 'اترجعوا 3 أسماء في 13 كونتينر.', notice3);
    const cards = await page.$$eval('.ccard:not(.ccard-wide)', (els) => els.length);
    check('kept 13 containers', cards === 13, String(cards));

    // invalid json path
    await page.click('[data-act="backup-import"]');
    await new Promise((r) => setTimeout(r, 200));
    await page.type('#import-box', 'not json');
    await page.click('[data-act="restore"]');
    await new Promise((r) => setTimeout(r, 250));
    const badNotice = await page.$eval('.notice', (el) => el.textContent.trim());
    check('invalid backup message', badNotice.indexOf('مش نسخة صالحة') !== -1, badNotice);

    // no console errors
    const errors = results.filter((r) => r.name === 'pageerror');
    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    console.log(JSON.stringify(results, null, 1));
    process.exit(results.every((r) => r.ok) ? 0 : 1);
})().catch((e) => { console.error('FAILED', e); process.exit(2); });
