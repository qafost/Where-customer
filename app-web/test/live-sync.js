// Real Firestore round trip: device A pushes, device B joins the code and gets the names.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const PORT = 8794;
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
const nm = (n, m) => Object.assign({ n, note: '', done: false, added: '2026-12-13', kind: '' }, m || {});
const seedA = {
    count: 13, numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13], limit: 0,
    slots: [[nm('ريهام سيد'), nm('منى سعيد')], [nm('هدى عبد الرحمن')], [], [], [], [], [], [], [], [], [], [], []],
    ship: []
};

let pass = 0, fail = 0;
const check = (n, ok, extra) => { if (ok) { pass++; console.log('ok   ' + n + (extra ? ' — ' + extra : '')); } else { fail++; console.log('FAIL ' + n + (extra ? ' — ' + extra : '')); } };

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome-stable', headless: 'new', args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none'] });
    const base = `http://localhost:${PORT}/index.html`;
    const boot = async (data) => {
        const ctx = await browser.createBrowserContext();
        const page = await ctx.newPage();
        await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
        await page.evaluateOnNewDocument((d) => {
            sessionStorage.setItem('cf.nosplash', '1');
            localStorage.setItem('cf.help.v1', '1');
            if (d) localStorage.setItem('cf.data.v1', d);
        }, data ? JSON.stringify(data) : '');
        await page.goto(base + '#/', { waitUntil: 'load' });
        await wait(1200);
        return page;
    };

    // device A: has names, syncs up
    const a = await boot(seedA);
    const code = await a.evaluate(() => window.StoreSync.code());
    check('device A has a store code', /^[A-Z0-9]{6}$/.test(code), code);
    let st = await a.evaluate(() => window.StoreSync.state());
    for (let i = 0; i < 12 && st.status !== 'ok'; i += 1) { await wait(1000); st = await a.evaluate(() => window.StoreSync.state()); }
    check('device A synced to Firestore', st.status === 'ok', JSON.stringify({ status: st.status, error: st.error }));

    // read the document straight from Firestore to prove it landed
    const tok = await a.evaluate(() => window.StoreSync.token());
    const docRes = await a.evaluate(async ({ t, c }) => {
        const r = await fetch('https://firestore.googleapis.com/v1/projects/where-customer/databases/(default)/documents/stores/' + c, { headers: { Authorization: 'Bearer ' + t } });
        return { status: r.status, body: await r.text() };
    }, { t: tok, c: code });
    const payloadText = docRes.status === 200 ? (JSON.parse(docRes.body).fields.payload.stringValue || '') : '';
    check('the cloud document holds the names', payloadText.indexOf('ريهام سيد') > -1, docRes.status + ' ' + payloadText.slice(0, 80));

    // device B: fresh install, joins the code, pulls the same names
    const b = await boot(null);
    await b.evaluate((c) => window.StoreSync.join(c), code);
    let stB = await b.evaluate(() => window.StoreSync.state());
    for (let i = 0; i < 15 && stB.status !== 'ok'; i += 1) { await wait(1000); stB = await b.evaluate(() => window.StoreSync.state()); }
    check('device B reports a successful sync', stB.status === 'ok', JSON.stringify({ status: stB.status, error: stB.error }));
    const namesB = await b.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return (raw.slots || []).reduce((n, s) => n + (Array.isArray(s) ? s.length : 0), 0);
    });
    check('device B received the names', namesB === 3, String(namesB));
    const showsB = await b.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return raw.slots && raw.slots[0] && raw.slots[0].map((x) => x.n).join(',');
    });
    check('device B has the same names in container 1', showsB === 'ريهام سيد,منى سعيد', showsB);
    await b.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(600);
    const visibleB = await b.evaluate(() => document.body.innerText.indexOf('ريهام سيد') > -1);
    check('device B shows the names on the container screen', visibleB === true, String(visibleB));

    // last-sync line is on the home screen
    await wait(1200);
    const lineA = await a.evaluate(() => { const el = document.querySelector('.syncline'); return el ? el.textContent.trim() : ''; });
    check('the home screen shows the last sync line', lineA.indexOf('آخر مزامنة') === 0, lineA);

    await browser.close();
    server.close();
    console.log(fail ? 'FAILED ' + fail + ' of ' + (pass + fail) : 'ALL PASS (' + pass + ')');
    process.exit(fail ? 1 : 0);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
