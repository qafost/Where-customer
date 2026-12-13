const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8766;
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png' };

const server = http.createServer((req, res) => {
    const name = req.url === '/' ? 'index.html' : req.url.split('?')[0].slice(1);
    fs.readFile(path.join(ASSETS, name), (err, data) => {
        if (err) { res.writeHead(404); res.end('nf'); return; }
        res.writeHead(200, { 'Content-Type': TYPES[path.extname(name)] || 'application/octet-stream' });
        res.end(data);
    });
});

const seed = {
    count: 13,
    numbers: [1,2,3,4,5,6,7,8,9,10,11,12,13],
    slots: [
        ['محمد خالد', 'منى سعيد', 'أحمد فتحي', 'هدى عبد الرحمن', 'سيد إبراهيم'],
        [], [], ['نهى مصطفى', 'كريم عبد الله', 'سمر حسن', 'عمرو جابر'],
        [], [], ['إيمان صبري', 'طارق شعبان', 'ياسمين فؤاد'],
        [], [], [], [],
        ['رضا الجندي', 'شيماء علي', 'وليد رمضان', 'دينا سمير'],
        [], [], [], [], [], []
    ]
};

const results = [];
const check = (name, ok, extra) => results.push({ name, ok, extra: extra === undefined ? '' : String(extra) });
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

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

    await page.evaluateOnNewDocument((d) => {
        localStorage.setItem('cf.sync.off', '1');
        sessionStorage.setItem('cf.nosplash', '1');
        if (!sessionStorage.getItem('seeded')) {
            localStorage.setItem('cf.data.v1', d);
            sessionStorage.setItem('seeded', '1');
        }
    }, JSON.stringify(seed));
    const url = `http://localhost:${PORT}/index.html`;
    await page.goto(url, { waitUntil: 'load' });
    await wait(300);

    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());
    const clickAct = async (act) => { await page.click(`[data-act="${act}"]`); await wait(150); };

    // ---- 1. delete a container that has names ----
    await page.goto(url + '#/c/1', { waitUntil: 'load' });
    await wait(250);
    check('container 1 title', (await text('.ctitle')) === 'كونتينر 1', await text('.ctitle'));
    check('delete button present', await page.$('[data-act="del-container"]') !== null);
    await clickAct('del-container');
    const confirm1 = await text('.confirm-text');
    check('first confirmation', confirm1 === 'هتحذف كونتينر 1؟', confirm1);
    await page.screenshot({ path: path.join(SHOTS, '9-del-confirm.png') });

    await clickAct('del-container-yes');
    const confirm2 = await text('.confirm-text');
    check('second confirmation names', confirm2 === 'كونتينر 1 فيه 5 أسماء. لو حذفت الكونتينر هيتشالوا معاه.', confirm2);
    const dangerBtn = await page.$eval('[data-act="del-container-yes"]', (el) => el.textContent.trim());
    check('second button label', dangerBtn === 'احذف الكونتينر و5 أسماء', dangerBtn);
    await page.screenshot({ path: path.join(SHOTS, '10-del-warn.png') });

    await clickAct('del-container-yes');
    await wait(300);
    const notice = await text('.notice');
    check('deleted notice', notice === 'اتحذف كونتينر 1 مع 5 أسماء.', notice);
    const gridNums = await page.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    check('12 containers left', gridNums.length === 12, gridNums.length);
    check('numbers keep 2..13', gridNums.join(',') === '2,3,4,5,6,7,8,9,10,11,12,13', gridNums.join(','));
    const fact = await text('#fact');
    check('header count', fact === '11 اسم في 12 كونتينر', fact);
    await page.screenshot({ path: path.join(SHOTS, '11-del-done.png') });

    // names that were in old container 4 are still reported as container 4
    await page.goto(url + '#/', { waitUntil: 'load' });
    await wait(250);
    await page.type('#q', 'كريم');
    await wait(200);
    const chip = await text('.trail .chip');
    check('search keeps number', chip === 'كونتينر 4', chip);

    // ---- 2. reload: deletion stuck ----
    await page.goto(url + '#/containers', { waitUntil: 'load' });
    await wait(250);
    const afterReload = await page.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    check('deletion persists', afterReload.join(',') === '2,3,4,5,6,7,8,9,10,11,12,13', afterReload.join(','));

    // ---- 3. deleting an empty container asks once ----
    await page.goto(url + '#/c/2', { waitUntil: 'load' });
    await wait(250);
    await clickAct('del-container');
    await clickAct('del-container-yes');
    await wait(250);
    const notice2 = await text('.notice');
    check('empty delete notice', notice2 === 'اتحذف كونتينر 2.', notice2);
    const nums3 = await page.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    check('11 containers after second delete', nums3.length === 11, nums3.length);

    // ---- 4. cancel does nothing ----
    await page.goto(url + '#/c/3', { waitUntil: 'load' });
    await wait(250);
    await clickAct('del-container');
    await clickAct('del-container-no');
    check('cancel hides panel', await page.$('.confirm') === null);
    check('cancel keeps container', (await page.$$eval('.ccard', (e) => e.length)) >= 0 && (await page.$('.ctitle')) !== null);

    // ---- 6. export carries numbers ----
    await page.goto(url + '#/containers', { waitUntil: 'load' });
    await wait(250);
    await clickAct('backup-export');
    const exported = await page.$eval('#export-box', (el) => el.value);
    let parsed = null;
    try { parsed = JSON.parse(exported); } catch (e) {}
    check('export has numbers', !!(parsed && Array.isArray(parsed.numbers)), parsed && parsed.numbers);
    check('export version 3', !!(parsed && parsed.version === 3), parsed && parsed.version);

    // ---- 7. import an old v1 backup (no numbers) still works ----
    const v1 = JSON.stringify({ app: 'container-finder', version: 1, containers: [['هدى'], [], ['أحمد']] });
    await clickAct('backup-close');
    await clickAct('backup-import');
    await page.$eval('#import-box', (el, v) => { el.value = v; el.dispatchEvent(new Event('input', { bubbles: true })); }, v1);
    await wait(150);
    await clickAct('restore');
    await wait(200);
    const restoreNotice = await text('.notice');
    check('v1 import notice', restoreNotice === 'اترجعوا اسمين في 13 كونتينر.', restoreNotice);
    const restoredNums = await page.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    check('v1 import numbers 1..13', restoredNums.join(',') === '1,2,3,4,5,6,7,8,9,10,11,12,13', restoredNums.join(','));

    // ---- 5. last container cannot be deleted (own tab, single-container state) ----
    const page2 = await browser.newPage();
    await page2.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
    page2.on('pageerror', (e) => results.push({ name: 'pageerror', ok: false, extra: String(e) }));
    await page2.evaluateOnNewDocument(() => {
        localStorage.setItem('cf.data.v1', JSON.stringify({ count: 1, numbers: [1], slots: [['سالي منير'], [], [], [], [], [], [], [], [], [], [], [], [], [], [], []] }));
    });
    await page2.goto(url + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    check('no delete button on last container', await page2.$('[data-act="del-container"]') === null);
    const hint = await page2.$eval('.hint', (el) => el.textContent.trim());
    check('last container hint', hint.indexOf('لازم يفضل كونتينر واحد') === 0, hint);
    await page2.screenshot({ path: path.join(SHOTS, '12-del-last.png') });
    await page2.close();

    check('no page errors', results.filter((r) => r.name === 'pageerror').length === 0);

    await browser.close();
    server.close();
    const failed = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(failed.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + failed.length);
    process.exit(failed.length === 0 ? 0 : 1);
})().catch((e) => { console.error(e); process.exit(1); });
