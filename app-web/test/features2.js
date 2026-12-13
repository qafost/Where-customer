// v2.2 features: note search, filters, multi delete/move, log, stale alert, sort,
// suggestions, total counter, delete-delivered, dark mode.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8777;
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
const results = [];
const check = (name, ok, extra) => results.push({ name, ok, extra: extra === undefined ? '' : String(extra) });

const name = (n, meta) => Object.assign({ n, note: '', done: false, added: '2026-12-11', kind: '' }, meta || {});
const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 0,
    slots: [
        [name('أحمد فتحي', { note: 'دفعت مقدم', added: '2026-11-01' }), name('منى سعيد', { added: '2026-11-02' })],
        [name('محمد خالد', { done: true }), name('هدى عبد الرحمن', { note: 'محجوز' })],
        [name('نور العزيز'), name('سلمى محمد')],
        [name('زينب حسن')],
        [], [], [], [], [], [], [], [], [], [], []
    ],
    ship: [name('سمير جابر', { kind: 'ship' })]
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
            localStorage.setItem('cf.prefs.v1', JSON.stringify({ theme: 'auto', sort: 'az', staleDays: 0, device: 'موبايل A1' }));
            sessionStorage.setItem('seeded', '1');
        }
    }, JSON.stringify(seed));

    const base = `http://localhost:${PORT}/index.html`;
    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());
    const names = async () => page.$$eval('.row .name', (els) => els.map((e) => e.textContent.trim()));
    const shot = async (file) => {
        await page.evaluate(() => { if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); });
        await wait(140);
        await page.screenshot({ path: path.join(SHOTS, file) });
    };

    // ---------- 13. total counter on the home screen ----------
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    check('total counter on home', (await page.$$eval('.stat-n', (e) => e.map((x) => x.textContent.trim()))).join('/') === '7/13',
        (await page.$$eval('.stat-n', (e) => e.map((x) => x.textContent.trim()))).join('/'));
    await shot('44-home-counters.png');

    // ---------- 2. search inside notes ----------
    await page.type('#q', 'مقدم');
    await wait(300);
    check('search finds a note', (await names()).join(',') === 'أحمد فتحي', (await names()).join(','));
    check('matched row shows the note', (await text('.row .note')) === 'دفعت مقدم');
    await shot('45-search-in-notes.png');

    // ---------- 12. suggestions while typing ----------
    await page.$eval('#q', (el) => { el.value = ''; });
    await page.type('#q', 'مح');
    await wait(300);
    const suggs = await page.$$eval('.sugg', (e) => e.map((x) => x.textContent.trim()));
    check('suggestions appear while typing', suggs.length > 0, suggs.join(','));
    await shot('46-suggestions.png');
    await page.click('.sugg');
    await wait(250);
    check('tapping a suggestion fills the search', (await page.$eval('#q', (el) => el.value)) === suggs[0], await page.$eval('#q', (el) => el.value));

    // ---------- 3. filter on the search screen ----------
    await page.$eval('#q', (el) => { el.value = ''; });
    await page.type('#q', 'محمد');
    await wait(300);
    check('filter chips on search', (await page.$$('.filters .filterbtn')).length === 3);
    await page.click('[data-act="s-filter"][data-filter="done"]');
    await wait(250);
    check('filter done keeps only delivered', (await names()).join(',') === 'محمد خالد', (await names()).join(','));
    await page.click('[data-act="s-filter"][data-filter="open"]');
    await wait(250);
    check('filter open hides the delivered name', (await names()).indexOf('محمد خالد') === -1, (await names()).join(','));
    await page.click('[data-act="s-filter"][data-filter="all"]');
    await wait(200);

    // ---------- 11. sort order ----------
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(350);
    check('default sort is alphabetical', (await names()).join(',') === 'أحمد فتحي,منى سعيد', (await names()).join(','));
    await page.click('[data-act="sort-cycle"]');
    await wait(250);
    check('sort cycles to newest first', (await text('[data-act="sort-cycle"]')).indexOf('الأحدث') > -1, await text('[data-act="sort-cycle"]'));
    check('newest first puts منى قبل أحمد', (await names()).join(',') === 'منى سعيد,أحمد فتحي', (await names()).join(','));
    await page.click('[data-act="sort-cycle"]');
    await wait(250);
    check('sort cycles to oldest first', (await text('[data-act="sort-cycle"]')).indexOf('الأقدم') > -1);
    await shot('47-container-toolbar.png');

    // ---------- 3b. filter on the container screen ----------
    await page.click('[data-act="c-filter"][data-filter="open"]');
    await wait(250);
    check('container filter open shows both (none delivered)', (await page.$$('.row')).length === 2);
    await page.click('[data-act="c-filter"][data-filter="all"]');
    await wait(200);

    // ---------- 4. multi select + delete ----------
    await page.click('[data-act="sel-start"]');
    await wait(250);
    check('select mode opens with checkboxes', (await page.$$('.selbox')).length === 2);
    await page.click('[data-act="sel-toggle"][data-name="أحمد فتحي"]');
    await wait(200);
    check('row marked selected', (await page.$$('.srow.is-on')).length === 1);
    check('counter says one selected', (await text('.selcount')).indexOf('اسم واحد') > -1, await text('.selcount'));
    await shot('48-multi-select.png');
    await page.click('[data-act="sel-del"]');
    await wait(250);
    check('delete asks with the count', (await text('.confirm-text')).indexOf('اسم واحد') > -1, await text('.confirm-text'));
    await page.click('[data-act="sel-del-yes"]');
    await wait(300);
    check('selected name deleted', (await names()).join(',') === 'منى سعيد', (await names()).join(','));
    check('delete notice', (await text('.notice')).indexOf('اتحذف اسم واحد') > -1, await text('.notice'));

    // ---------- 5. multi select + move ----------
    await page.goto(base + '#/c/3', { waitUntil: 'load' });
    await wait(350);
    await page.click('[data-act="sel-start"]');
    await wait(250);
    await page.click('[data-act="sel-toggle"][data-name="نور العزيز"]');
    await wait(200);
    await page.click('[data-act="sel-move"]');
    await wait(250);
    const moveChips = await page.$$eval('[data-act="sel-move-go"]', (e) => e.map((x) => x.textContent.trim()));
    check('move lists the other containers', moveChips.indexOf('5') > -1, moveChips.join(','));
    await shot('49-multi-move.png');
    const fiveIdx = moveChips.indexOf('5');
    await page.$$eval('[data-act="sel-move-go"]', (els, i) => els[i].click(), fiveIdx);
    await wait(350);
    check('move notice names the container', (await text('.notice')).indexOf('كونتينر 5') > -1, await text('.notice'));
    check('source container keeps the rest', (await names()).join(',') === 'سلمى محمد', (await names()).join(','));
    await page.goto(base + '#/c/5', { waitUntil: 'load' });
    await wait(300);
    check('moved name is in container 5', (await names()).join(',') === 'نور العزيز', (await names()).join(','));

    // ---------- 7. log screen ----------
    await page.goto(base + '#/log', { waitUntil: 'load' });
    await wait(350);
    check('log screen opens', (await page.$('.loglist')) !== null);
    const logActs = await page.$$eval('.logact', (e) => e.map((x) => x.textContent.trim()));
    check('log has move and delete entries', logActs.indexOf('نقل جماعي') > -1 && logActs.indexOf('حذف جماعي') > -1, logActs.join('|'));
    const logMeta = await page.$$eval('.logmeta', (e) => e.map((x) => x.textContent.replace(/\s+/g, ' ').trim()));
    check('log row names the device', logMeta[0].indexOf('موبايل A1') > -1, logMeta[0]);
    await shot('50-log.png');
    await page.$eval('#device-name', (el) => { el.value = ''; });
    await page.type('#device-name', 'موبايل المحل');
    await page.click('[data-act="device-save"]');
    await wait(300);
    check('device name saved', (await text('.notice')).indexOf('موبايل المحل') > -1, await text('.notice'));

    // ---------- 9. stale alert ----------
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(350);
    await page.$eval('#stale-input', (el) => { el.value = ''; });
    await page.type('#stale-input', '3');
    await page.click('[data-act="stale-save"]');
    await wait(300);
    check('stale days saved', (await text('.notice')).indexOf('3 يوم') > -1, await text('.notice'));
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(300);
    const oldBadges = await page.$$eval('.badge-old', (e) => e.map((x) => x.textContent.trim()));
    check('old name gets a stale badge', oldBadges.length > 0, oldBadges.join(','));
    await page.click('[data-act="c-filter"][data-filter="old"]');
    await wait(300);
    check('stale filter shows only old names', (await names()).join(',') === 'منى سعيد', (await names()).join(','));
    await shot('51-stale-filter.png');
    await page.click('[data-act="c-filter"][data-filter="all"]');
    await wait(200);

    // ---------- 14. delete everything delivered ----------
    await page.goto(base + '#/c/2', { waitUntil: 'load' });
    await wait(300);
    check('delivered button shows the count', (await text('[data-act="del-done"]')).indexOf('1') > -1, await text('[data-act="del-done"]'));
    await page.click('[data-act="del-done"]');
    await wait(250);
    check('delivered confirm names the count', (await text('.confirm-text')).indexOf('اسم واحد') > -1, await text('.confirm-text'));
    await page.click('[data-act="del-done-yes"]');
    await wait(300);
    check('delivered name removed', (await names()).indexOf('محمد خالد') === -1, (await names()).join(','));

    // ---------- 15. dark mode ----------
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(300);
    await page.click('[data-act="theme"]');
    await wait(300);
    check('theme switches to dark', (await page.$eval('html', (el) => el.getAttribute('data-theme'))) === 'dark');
    const bg = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
    check('dark page background is pure black', bg === 'rgb(0, 0, 0)', bg);
    await shot('52-dark-home.png');
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(350);
    await shot('53-dark-containers.png');
    await page.click('[data-act="theme"]');
    await wait(250);
    check('theme cycles to light', (await page.$eval('html', (el) => el.getAttribute('data-theme'))) === 'light');
    await page.click('[data-act="theme"]');
    await wait(250);
    check('theme cycles back to auto', (await page.$eval('html', (el) => el.getAttribute('data-theme'))) === 'auto');

    // ---------- log survives reload, numbers untouched ----------
    await page.reload({ waitUntil: 'load' });
    await wait(350);
    check('numbers unchanged after all this', (await page.$$eval('.ccard:not(.ccard-wide) .ccard-num', (e) => e.map((x) => x.textContent.trim()))).join(',') ===
        '1,2,3,4,5,6,7,8,9,10,11,12,13');
    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    const bad = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
    process.exit(bad.length === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
