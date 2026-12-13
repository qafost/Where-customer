const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8769;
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
        ['أحمد فتحي', 'محمد خالد', 'منى سعيد', 'هدى عبد الرحمن'],
        [], [], ['نوره عبد الخالق', 'نور العزيز'], [], [], [], [], [], [], [], [], [], [], []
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
        // stand-in for the Android bridge the APK injects
        window.__voiceCalls = 0;
        window.AndroidVoice = { startVoiceSearch: function () { window.__voiceCalls += 1; } };
    }, JSON.stringify(seed));

    const url = `http://localhost:${PORT}/index.html`;
    const text = async (sel) => page.$eval(sel, (el) => el.textContent.trim());
    const names = async () => page.$$eval('.row .name', (els) => els.map((e) => e.textContent.trim()));

    await page.goto(url + '#/', { waitUntil: 'load' });
    await wait(350);

    check('mic button present', await page.$('[data-act="voice"]') !== null);
    check('mic has label', (await page.$eval('[data-act="voice"]', (el) => el.getAttribute('aria-label'))) === 'بحث بالصوت');
    await page.screenshot({ path: path.join(SHOTS, '15-search-mic.png') });

    // tapping the mic calls the native bridge
    await page.click('[data-act="voice"]');
    await wait(250);
    check('bridge called', (await page.evaluate(() => window.__voiceCalls)) === 1);
    const listeningNotice = await text('.notice');
    check('listening notice', listeningNotice === 'بسمعك… اتكلم دلوقتي.', listeningNotice);
    check('mic shows listening', await page.$eval('[data-act="voice"]', (el) => el.classList.contains('is-listening')));
    await page.screenshot({ path: path.join(SHOTS, '16-search-listening.png') });

    // the recogniser answers -> query + results
    await page.evaluate(() => window.__voiceResult('أحمد فتحي'));
    await wait(300);
    const q = await page.$eval('#q', (el) => el.value);
    check('voice fills the box', q === 'أحمد فتحي', q);
    check('voice finds the name', (await names()).join('|') === 'أحمد فتحي', (await names()).join('|'));
    check('voice clears listening', await page.$('[data-act="voice"].is-listening') === null);
    await page.screenshot({ path: path.join(SHOTS, '17-search-voice-result.png') });

    // a cancelled / empty recognition changes nothing
    await page.evaluate(() => window.__voiceError(''));
    await wait(200);
    check('cancel keeps query', (await page.$eval('#q', (el) => el.value)) === 'أحمد فتحي');
    await page.evaluate(() => window.__voiceError('المايك مش مسموح للتطبيق.'));
    await wait(200);
    check('permission error shows', (await text('.notice')).indexOf('المايك مش مسموح') === 0);

    // ---- partial search ----
    const search = async (q) => {
        await page.goto(url + '#/', { waitUntil: 'load' });
        await wait(200);
        await page.$eval('#q', (el) => { el.value = ''; el.dispatchEvent(new Event('input', { bubbles: true })); });
        await wait(120);
        await page.type('#q', q);
        await wait(200);
        return names();
    };

    const sameSet = (a, b) => a.slice().sort().join('|') === b.slice().sort().join('|');
    let got = await search('حم');
    check('two letters anywhere (حم)', sameSet(got, ['أحمد فتحي', 'محمد خالد', 'هدى عبد الرحمن']), got.join('|'));
    await page.screenshot({ path: path.join(SHOTS, '18-search-partial.png') });

    got = await search('مد');
    check('middle letters (مد)', sameSet(got, ['أحمد فتحي', 'محمد خالد']), got.join('|'));

    got = await search('احمد');
    check('hamza ignored (احمد = أحمد)', got.join('|') === 'أحمد فتحي', got.join('|'));

    got = await search('أحـمـد');
    check('diacritics ignored', got.join('|') === 'أحمد فتحي', got.join('|'));

    got = await search('  محمد    خالد  ');
    check('extra spaces ignored', got.join('|') === 'محمد خالد', got.join('|'));

    got = await search('نور');
    check('matches several names', sameSet(got, ['نوره عبد الخالق', 'نور العزيز']), got.join('|'));

    got = await search('ى');
    check('single letter works', got.length >= 1, got.join('|'));

    check('no page errors', results.filter((r) => r.name === 'pageerror').length === 0);

    await browser.close();
    server.close();
    const failed = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(failed.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + failed.length);
    process.exit(failed.length === 0 ? 0 : 1);
})().catch((e) => { console.error(e); process.exit(1); });
