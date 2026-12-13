// Proves the recovery path: an old-format cloud payload joined by code lands in the app.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const PORT = 8792;
// A name you expect to see restored; keep real customer names out of the repo.
const SAMPLE = process.env.RECOVER_SAMPLE || 'زبونة تجريبية';
const KEY = process.env.FIREBASE_API_KEY ||
  require('fs').readFileSync(process.env.FIREBASE_KEY_FILE || '/downloads/keys/firebase-api-key.txt', 'utf8').trim();
const PROJ = 'where-customer';
const TEST_CODE = 'TSTY2K';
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
let pass = 0, fail = 0;
const check = (n, ok, extra) => { if (ok) { pass++; console.log('ok   ' + n + (extra ? ' — ' + extra : '')); } else { fail++; console.log('FAIL ' + n + (extra ? ' — ' + extra : '')); } };

(async () => {
    // 1. copy the real payload into a throwaway document (his stays untouched)
    const payload = fs.readFileSync('/downloads/yn8wfk-payload.json', 'utf8');
    const s = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${KEY}`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ returnSecureToken: true }) });
    const sd = await s.json();
    const body = { fields: { payload: { stringValue: payload }, rev: { integerValue: '1' }, updatedAt: { integerValue: String(Date.now() - 60000) }, device: { stringValue: 'recover-test' } } };
    const w = await fetch(`https://firestore.googleapis.com/v1/projects/${PROJ}/databases/(default)/documents/stores/${TEST_CODE}?updateMask.fieldPaths=payload&updateMask.fieldPaths=rev&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=device`, {
        method: 'PATCH', headers: { Authorization: 'Bearer ' + sd.idToken, 'Content-Type': 'application/json' }, body: JSON.stringify(body)
    });
    check('test document written', w.status === 200, String(w.status));

    // 2. a fresh install joins it and gets the names back
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome-stable', headless: 'new', args: ['--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none'] });
    const page = await browser.newPage();
    await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
    await page.evaluateOnNewDocument(() => { sessionStorage.setItem('cf.nosplash', '1'); localStorage.setItem('cf.help.v1', '1'); });
    await page.goto(`http://localhost:${PORT}/index.html#/`, { waitUntil: 'load' });
    await wait(900);
    await page.evaluate((c) => window.StoreSync.join(c), TEST_CODE);
    let st = await page.evaluate(() => window.StoreSync.state());
    for (let i = 0; i < 15 && st.status !== 'ok'; i += 1) { await wait(1000); st = await page.evaluate(() => window.StoreSync.state()); }
    check('join reports success', st.status === 'ok', JSON.stringify({ status: st.status, error: st.error }));
    const names = await page.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return (raw.slots || []).reduce((n, s) => n + (Array.isArray(s) ? s.length : 0), 0);
    });
    check('all 98 names came back', names === 98, String(names));
    const first = await page.evaluate(async () => {
        location.hash = '#/c/1';
        await new Promise((r) => setTimeout(r, 500));
        return document.body.innerText.indexOf(SAMPLE) > -1;
    });
    check('the names show on the container screen', first === true, String(first));
    const stillThere = await page.evaluate(() => {
        const raw = JSON.parse(localStorage.getItem('cf.data.v1') || '{}');
        return raw.slots[1].length;
    });
    check('container 2 kept its 16 names', stillThere === 16, String(stillThere));
    await browser.close();
    server.close();
    console.log(fail ? 'FAILED ' + fail + ' of ' + (pass + fail) : 'ALL PASS (' + pass + ')');
    process.exit(fail ? 1 : 0);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
