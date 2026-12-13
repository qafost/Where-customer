const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8767;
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
        ['محمد خالد'], [], ['سمر جمال'], ['محمود خالد شعبان'], [], [], [], [], [], [], [], [], [], [], [], []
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
    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());

    await page.goto(url + '#/import', { waitUntil: 'load' });
    await wait(350);

    // nav has three tabs and import is active
    const navs = await page.$$eval('.nav a', (els) => els.map((e) => e.textContent.trim()));
    check('five nav tabs', navs.join('|') === 'بحث|الكونتينرات|استيراد|المزامنة|السجل', navs.join('|'));
    check('import tab active', await page.$eval('[data-nav="import"]', (el) => el.classList.contains('is-active')));
    check('import button disabled when empty', await page.$eval('[data-act="do-import"]', (el) => el.disabled));

    // container picker lists every container number, in order
    const opts = await page.$$eval('#import-target option', (els) => els.map((e) => e.value));
    check('picker lists 13 numbers', opts.join(',') === '1,2,3,4,5,6,7,8,9,10,11,12,13', opts.join(','));
    const opt0 = await page.$$eval('#import-target option', (els) => els[0].textContent.trim());
    check('picker shows count', opt0 === 'كونتينر 1 · اسم واحد', opt0);

    // paste a list into container 4 (which already has one name)
    const list = 'محمود خالد شعبان\nريهام رفاعي\nمنه البراشي\nأسماء رأفت\nأم عدي\nمنه\nريهام رفاعي\n\n';
    await page.type('#import-names', list);
    await wait(200);
    await page.select('#import-target', '4');
    await wait(200);
    const btn = await page.$eval('[data-act="do-import"]', (el) => el.textContent.trim());
    check('button counts new names only', btn === 'استورد 5 أسماء', btn);
    await page.screenshot({ path: path.join(SHOTS, '13-import-screen.png') });

    await page.click('[data-act="do-import"]');
    await wait(300);
    const notice = await text('.notice');
    check('import notice', notice === 'اتضاف 5 أسماء في كونتينر 4. الباقي (2) كانوا موجودين أصلاً.', notice);
    check('textarea cleared', (await page.$eval('#import-names', (el) => el.value)) === '');
    await page.screenshot({ path: path.join(SHOTS, '14-import-done.png') });

    // numbers unchanged, container 4 now has 7 names
    await page.goto(url + '#/containers', { waitUntil: 'load' });
    await wait(250);
    const nums = await page.$$eval('.ccard-num', (els) => els.map((e) => e.textContent.trim()));
    check('numbering unchanged', nums.join(',') === '1,2,3,4,5,6,7,8,9,10,11,12,13', nums.join(','));
    const count4 = await page.$$eval('.ccard-count', (els) => els[3].textContent.trim());
    check('container 4 has 6 names', count4 === '6 أسماء', count4);

    // reload keeps it
    await page.reload({ waitUntil: 'load' });
    await wait(250);
    const count4b = await page.$$eval('.ccard-count', (els) => els[3].textContent.trim());
    check('import persists', count4b === '6 أسماء', count4b);

    // re-import the same list: everything is a duplicate
    await page.goto(url + '#/import', { waitUntil: 'load' });
    await wait(250);
    await page.type('#import-names', list);
    await page.select('#import-target', '4');
    await wait(150);
    await page.click('[data-act="do-import"]');
    await wait(250);
    const notice2 = await text('.notice');
    check('all duplicates message', notice2 === 'مفيش أسماء جديدة. كلهم موجودين في كونتينر 4 بالفعل.', notice2);

    // import into an empty container
    await page.type('#import-names', 'هدى عبد الرحمن\nسيد إبراهيم\n');
    await page.select('#import-target', '13');
    await wait(150);
    await page.click('[data-act="do-import"]');
    await wait(250);
    const notice3 = await text('.notice');
    check('empty container import', notice3 === 'اتضاف اسمين في كونتينر 13.', notice3);

    // search finds an imported name and reports the right container
    await page.goto(url + '#/', { waitUntil: 'load' });
    await wait(250);
    await page.type('#q', 'ريهام');
    await wait(200);
    const chip = await text('.trail .chip');
    check('search finds imported name', chip === 'كونتينر 4', chip);

    check('no page errors', results.filter((r) => r.name === 'pageerror').length === 0);

    await browser.close();
    server.close();
    const failed = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(failed.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + failed.length);
    process.exit(failed.length === 0 ? 0 : 1);
})().catch((e) => { console.error(e); process.exit(1); });
