const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8771;
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png' };

const server = http.createServer((req, res) => {
    const name = req.url === '/' ? 'index.html' : req.url.split('?')[0].slice(1);
    fs.readFile(path.join(ASSETS, name), (err, data) => {
        if (err) { res.writeHead(404); res.end('nf'); return; }
        res.writeHead(200, { 'Content-Type': TYPES[path.extname(name)] || 'application/octet-stream' });
        res.end(data);
    });
});

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const results = [];
const check = (name, ok, extra) => results.push({ name, ok, extra: extra === undefined ? '' : String(extra) });

const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 0,
    slots: [
        ['أحمد فتحي', 'منى سعيد'],
        ['أحمد فتحي', 'محمد خالد', 'هدى عبد الرحمن'],
        ['نور العزيز'],
        [], [], [], [], [], [], [], [], [], [], [], []
    ],
    ship: [
        { n: 'سمير جابر', kind: 'ship', note: '', done: false, added: '2026-12-10' },
        { n: 'كريم فؤاد', kind: 'return', note: '', done: false, added: '2026-12-11' }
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
    const errors = [];
    page.on('pageerror', (e) => errors.push(String(e)));

    await page.evaluateOnNewDocument((d) => {
        localStorage.setItem('cf.sync.off', '1');
        sessionStorage.setItem('cf.nosplash', '1');
        if (!sessionStorage.getItem('seeded')) {
            localStorage.setItem('cf.data.v1', d);
            sessionStorage.setItem('seeded', '1');
        }
    }, JSON.stringify(seed));

    const base = `http://localhost:${PORT}/index.html`;
    const url = base + '#/';
    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());
    const names = async () => page.$$eval('.row .name', (els) => els.map((e) => e.textContent.trim()));
    const clickRow = async (name) => {
        const ok = await page.evaluate((n) => {
            const rows = Array.from(document.querySelectorAll('.item .row'));
            const row = rows.find((r) => (r.querySelector('.name') || {}).textContent.trim() === n);
            if (!row) return false;
            row.click();
            return true;
        }, name);
        await wait(160);
        return ok;
    };
    const typeInto = async (sel, value) => {
        await page.$eval(sel, (el) => { el.value = ''; });
        await page.type(sel, value);
        await wait(120);
    };

    // ---------- 1. opens on search ----------
    await page.goto(url, { waitUntil: 'load' });
    await wait(350);
    check('opens on the search screen', (await page.$('#q')) !== null);
    check('search tab active', (await text('.nav a.is-active')) === 'بحث');

    // ---------- 2. duplicate warning ----------
    await page.type('#q', 'أحمد');
    await wait(250);
    check('finds the duplicated name', (await names()).filter((n) => n === 'أحمد فتحي').length === 2, (await names()).join('|'));
    check('duplicate warning shown', (await page.$('.dupes')) !== null);
    check('warning names both containers', (await text('.dupes-row')).indexOf('كونتينر 1 و كونتينر 2') > -1, await text('.dupes-row'));
    await page.screenshot({ path: path.join(SHOTS, '19-search-duplicate.png') });

    // ---------- 3. quick add in a container ----------
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(300);
    check('quick add box present', (await page.$('#quick-add')) !== null);
    await typeInto('#quick-add', 'سلمى محمد');
    await page.click('[data-act="quick-add"]');
    await wait(250);
    check('quick add added the name', (await names()).indexOf('سلمى محمد') > -1, (await names()).join('|'));
    check('quick add notice', (await text('.notice')).indexOf('اتضاف سلمى محمد') === 0, await text('.notice'));
    check('new name shows today', (await page.$$eval('.item .age', (e) => e.map((x) => x.textContent.trim()))).indexOf('النهارده') > -1);
    await page.screenshot({ path: path.join(SHOTS, '20-container-quickadd.png') });

    // ---------- 4. delivered + note + edit + delete ----------
    check('row opens', await clickRow('سلمى محمد'));
    check('row actions shown', (await page.$('.actions [data-act="toggle-done"]')) !== null);
    await page.screenshot({ path: path.join(SHOTS, '21-name-actions.png') });

    await page.click('.actions [data-act="toggle-done"]');
    await wait(250);
    check('delivered badge shown', (await page.$$eval('.item .badge', (e) => e.map((x) => x.textContent.trim()))).indexOf('اتسلمت') > -1);

    await page.click('.actions [data-act="note-open"]');
    await wait(250);
    check('note panel opens', (await page.$('#note-text')) !== null);
    await page.click('.actions [data-act="note-chip"]');
    await wait(120);
    check('note chip fills the box', (await page.$eval('#note-text', (el) => el.value)) === 'دفعت مقدم');
    await page.screenshot({ path: path.join(SHOTS, '22-note-panel.png') });
    await page.click('.actions [data-act="note-save"]');
    await wait(250);
    check('note saved', (await page.$eval('.item .note', (el) => el.textContent.trim())) === 'دفعت مقدم');

    await page.click('.actions [data-act="edit-open"]');
    await wait(250);
    await page.$eval('#edit-name', (el) => { el.value = ''; });
    await page.type('#edit-name', 'سلمى محمد علي');
    await wait(120);
    await page.click('.actions [data-act="edit-save"]');
    await wait(250);
    check('name edited', (await names()).indexOf('سلمى محمد علي') > -1, (await names()).join('|'));
    check('edit keeps the note', (await page.$eval('.item .note', (el) => el.textContent.trim())) === 'دفعت مقدم');

    await page.click('.actions [data-act="del"]');
    await wait(250);
    check('name deleted', (await names()).indexOf('سلمى محمد علي') === -1, (await names()).join('|'));

    // ---------- 5. limit ----------
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(300);
    check('limit box present', (await page.$('#limit-input')) !== null);
    await typeInto('#limit-input', '1');
    await page.click('[data-act="limit-save"]');
    await wait(250);
    check('over-limit card marked', (await page.$$eval('.ccard.is-over', (e) => e.length)) > 0);
    check('over-limit label', (await text('.ccard-warn')) === 'عدّى الحد');
    await page.screenshot({ path: path.join(SHOTS, '23-limit-alert.png') });

    // ---------- 6. shipping container ----------
    check('ship card in the list', (await page.$('a.ccard-wide')) !== null);
    check('ship counters on card', (await text('.ccard-wide .ccard-count')) === '1 شحن · 1 مرتجع', await text('.ccard-wide .ccard-count'));
    await page.click('a.ccard-wide');
    await wait(350);
    check('ship screen title', (await text('.ctitle')) === 'الشحن والمرتجعات');
    await typeInto('#quick-add', 'هشام عبد الله');
    await page.click('[data-act="add-kind"][data-kind="return"]');
    await wait(150);
    await page.click('[data-act="quick-add"]');
    await wait(250);
    check('ship counters updated', (await text('.ccount')) === '1 شحن · 2 مرتجع', await text('.ccount'));
    check('return tag on the row', (await page.$$eval('.item .tag', (e) => e.map((x) => x.textContent.trim()))).indexOf('مرتجع') > -1);
    await page.screenshot({ path: path.join(SHOTS, '24-ship-container.png') });

    // kind can be changed afterwards
    await clickRow('هشام عبد الله');
    await page.click('.actions [data-act="set-kind"][data-kind="ship"]');
    await wait(250);
    check('kind changed to ship', (await text('.ccount')) === '2 شحن · 1 مرتجع', await text('.ccount'));

    // ---------- 7. search finds shipping names ----------
    await page.goto(url, { waitUntil: 'load' });
    await wait(300);
    await typeInto('#q', 'سمير');
    await wait(250);
    check('search finds a shipping name', (await names()).join('|') === 'سمير جابر', (await names()).join('|'));
    check('result shows the shipping container', (await text('.chip-ship')) === 'الشحن والمرتجعات');
    check('result shows the tag', (await text('.item .tag')) === 'شحن');
    await page.screenshot({ path: path.join(SHOTS, '25-ship-search.png') });

    // ---------- 8. backup round trip ----------
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(300);
    await page.click('[data-act="backup-export"]');
    await wait(250);
    const exported = await page.$eval('#export-box', (el) => el.value);
    let parsed = null;
    try { parsed = JSON.parse(exported); } catch (e) {}
    check('backup is version 3', !!(parsed && parsed.version === 3), parsed && parsed.version);
    check('backup has ship list', !!(parsed && Array.isArray(parsed.ship) && parsed.ship.length === 3), parsed && parsed.ship && parsed.ship.length);
    check('backup keeps the kind', !!(parsed && parsed.ship.some((s) => s && s.kind === 'return')));
    check('backup keeps the date', !!(parsed && parsed.containers[0] && parsed.containers[0][0] && parsed.containers[0][0].added));
    check('backup keeps the limit', !!(parsed && parsed.limit === 1), parsed && parsed.limit);

    await page.click('[data-act="backup-close"]');
    await wait(200);
    await page.click('[data-act="backup-import"]');
    await wait(250);
    await page.$eval('#import-box', (el) => { el.value = ''; });
    await page.type('#import-box', exported);
    await wait(150);
    await page.click('[data-act="restore"]');
    await wait(350);
    check('restore notice mentions both', (await text('.notice')).indexOf('الشحن والمرتجعات') > -1, await text('.notice'));
    check('restore keeps container 1 names', (await page.$$eval('.ccard:not(.ccard-wide) .ccard-count', (e) => e[0].textContent.trim())) === 'اسمين');
    check('restore keeps ship counters', (await text('.ccard-wide .ccard-count')) === '2 شحن · 1 مرتجع', await text('.ccard-wide .ccard-count'));
    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    const bad = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
    process.exit(bad.length === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
