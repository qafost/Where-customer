// Container numbers: picking the number when adding, editing it later, no duplicates,
// a deleted number becomes available again, and the ship container stays unnumbered.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8776;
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
        [name('أحمد فتحي'), name('منى سعيد')],
        [name('محمد خالد')],
        [name('نور العزيز'), name('هشام عبد الله')],
        [name('زينب حسن')],
        [], [], [], [], [], [], [], [], [], [], []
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
    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());
    const cards = async () => page.$$eval('.ccard:not(.ccard-wide) .ccard-num', (els) => els.map((e) => e.textContent.trim()));
    const names = async () => page.$$eval('.row .name', (els) => els.map((e) => e.textContent.trim()));
    const panelValue = async () => page.$eval('#num-input', (el) => el.value);
    const shot = async (file) => {
        await page.evaluate(() => { if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); });
        await wait(140);
        await page.screenshot({ path: path.join(SHOTS, file) });
    };
    const typeNum = async (value) => {
        await page.$eval('#num-input', (el) => { el.value = ''; });
        await page.type('#num-input', value);
        await wait(140);
    };

    // ---------- 1. the add button opens a picker, not a silent 14 ----------
    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(350);
    check('starts with 13 containers', (await cards()).join(',') === '1,2,3,4,5,6,7,8,9,10,11,12,13', (await cards()).join(','));
    check('new container button present', (await page.$('[data-act="num-open-new"]')) !== null);
    await page.click('[data-act="num-open-new"]');
    await wait(250);
    check('picker opens', (await page.$('#num-input')) !== null);
    check('picker suggests the first free number', (await panelValue()) === '14', await panelValue());
    check('free number chips offered', (await page.$$eval('.numchip', (e) => e.map((x) => x.textContent.trim()))).join(',') === '14,15,16,17,18,19',
        (await page.$$eval('.numchip', (e) => e.map((x) => x.textContent.trim()))).join(','));
    check('free state message', (await text('.numstate')).indexOf('الرقم 14 فاضي') > -1, await text('.numstate'));
    await shot('39-new-container-picker.png');

    // ---------- 2. a used number is refused and says where it is ----------
    await typeNum('1');
    check('used number message names the container', (await text('.numstate')).indexOf('الرقم 1 مستخدم') > -1, await text('.numstate'));
    check('add button disabled while the number is taken', await page.$eval('[data-act="num-add"]', (el) => el.disabled));
    await shot('40-number-taken.png');
    check('no container was added yet', (await cards()).length === 13, (await cards()).length);

    // ---------- 3. adding 14 works and the grid stays in number order ----------
    await typeNum('14');
    check('add button enabled on a free number', !(await page.$eval('[data-act="num-add"]', (el) => el.disabled)));
    check('button names the number', (await text('[data-act="num-add"]')).indexOf('14') > -1, await text('[data-act="num-add"]'));
    await page.click('[data-act="num-add"]');
    await wait(300);
    check('container 14 added', (await cards()).join(',') === '1,2,3,4,5,6,7,8,9,10,11,12,13,14', (await cards()).join(','));
    check('add notice', (await text('.notice')).indexOf('اتضاف كونتينر 14') > -1, await text('.notice'));
    check('picker closed', (await page.$('#num-input')) === null);

    // ---------- 4. Arabic-Indic digits are understood ----------
    await page.click('[data-act="num-open-new"]');
    await wait(250);
    await typeNum('\u0662\u0661');
    check('arabic-indic digits normalise to 21', (await panelValue()) === '21', await panelValue());
    check('21 is free', (await text('.numstate')).indexOf('الرقم 21 فاضي') > -1, await text('.numstate'));
    await page.click('[data-act="num-cancel"]');
    await wait(200);

    // ---------- 5. editing an existing container number keeps its names ----------
    await page.goto(base + '#/c/3', { waitUntil: 'load' });
    await wait(300);
    check('container 3 opens with its names', (await names()).join(',') === 'نور العزيز,هشام عبد الله', (await names()).join(','));
    check('edit number button on the container screen', (await page.$('[data-act="num-open-edit"]')) !== null);
    await page.click('[data-act="num-open-edit"]');
    await wait(250);
    check('edit picker prefilled with the current number', (await panelValue()) === '3', await panelValue());
    check('edit picker says it is the current number', (await text('.numstate')).indexOf('نفس رقم الكونتينر') > -1, await text('.numstate'));
    await shot('41-edit-container-number.png');

    await typeNum('2');
    check('edit refuses a number used elsewhere', (await text('.numstate')).indexOf('الرقم 2 مستخدم') > -1, await text('.numstate'));
    check('save disabled on a used number', await page.$eval('[data-act="num-save-edit"]', (el) => el.disabled));

    await typeNum('20');
    check('save enabled on a free number', !(await page.$eval('[data-act="num-save-edit"]', (el) => el.disabled)));
    await page.click('[data-act="num-save-edit"]');
    await wait(400);
    check('screen follows the new number', page.url().indexOf('#/c/20') > -1, page.url());
    check('title shows the new number', (await text('.ctitle')).indexOf('20') > -1, await text('.ctitle'));
    check('names stayed with the container', (await names()).join(',') === 'نور العزيز,هشام عبد الله', (await names()).join(','));
    check('change notice', (await text('.notice')).indexOf('من 3 لـ 20') > -1, await text('.notice'));
    await shot('42-number-changed.png');

    await page.goto(base + '#/containers', { waitUntil: 'load' });
    await wait(300);
    check('grid re-sorted after the edit', (await cards()).join(',') === '1,2,4,5,6,7,8,9,10,11,12,13,14,20', (await cards()).join(','));

    // ---------- 6. deleting 1 frees the number again ----------
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(300);
    await page.click('[data-act="del-container"]');
    await wait(200);
    await page.click('[data-act="del-container-yes"]');
    await wait(200);
    await page.click('[data-act="del-container-yes"]');
    await wait(400);
    check('container 1 deleted', (await cards()).join(',') === '2,4,5,6,7,8,9,10,11,12,13,14,20', (await cards()).join(','));
    await page.click('[data-act="num-open-new"]');
    await wait(250);
    check('picker offers 1 again', (await panelValue()) === '1', await panelValue());
    check('1 chip offered', (await page.$$eval('.numchip', (e) => e.map((x) => x.textContent.trim())))[0] === '1',
        (await page.$$eval('.numchip', (e) => e.map((x) => x.textContent.trim()))).join(','));
    await shot('43-number-freed.png');
    await page.click('[data-act="num-add"]');
    await wait(300);
    check('container 1 is back', (await cards()).join(',') === '1,2,4,5,6,7,8,9,10,11,12,13,14,20', (await cards()).join(','));
    check('new container 1 starts empty', (await page.$$eval('.ccard:not(.ccard-wide) .ccard-count', (e) => e[0].textContent.trim())) === 'فاضي');

    // ---------- 7. the ship container is outside the numbering ----------
    check('ship card still there', (await text('.ccard-wide .ccard-shiptitle')) === 'الشحن والمرتجعات');
    check('ship counters untouched', (await text('.ccard-wide .ccard-count')) === '1 شحن · 1 مرتجع', await text('.ccard-wide .ccard-count'));
    check('ship card has no number', (await page.$eval('.ccard-wide', (el) => el.querySelector('.ccard-num'))) === null);

    // ---------- 8. numbers survive a reload ----------
    await page.reload({ waitUntil: 'load' });
    await wait(400);
    check('numbers persist after reload', (await cards()).join(',') === '1,2,4,5,6,7,8,9,10,11,12,13,14,20', (await cards()).join(','));

    // ---------- 9. a backup keeps the edited numbers ----------
    await page.click('[data-act="backup-export"]');
    await wait(300);
    const exported = await page.$eval('#export-box', (el) => el.value);
    const parsed = JSON.parse(exported);
    check('backup carries the edited numbers', parsed.numbers.join(',') === '1,2,4,5,6,7,8,9,10,11,12,13,14,20', parsed.numbers.join(','));
    check('backup has no ship number', parsed.ship.length === 2);

    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    const bad = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
    process.exit(bad.length === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
