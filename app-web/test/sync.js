const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8773;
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

    await page.evaluateOnNewDocument(() => {
        try { sessionStorage.setItem('cf.nosplash', '1'); localStorage.setItem('cf.help.v1', '1'); } catch (e) {}
        var saved = null;
        try { saved = JSON.parse(sessionStorage.getItem('cf.fake') || 'null'); } catch (e) {}
        window.__fake = saved || { docs: {}, patches: 0, online: true };
        window.__saveFake = function () {
            try { sessionStorage.setItem('cf.fake', JSON.stringify(window.__fake)); } catch (e) {}
        };
        Object.defineProperty(navigator, 'onLine', {
            get: function () { return window.__fake.online; },
            configurable: true
        });
        window.fetch = function (url, options) {
            options = options || {};
            var method = (options.method || 'GET').toUpperCase();
            if (!window.__fake.online) return Promise.reject(new Error('offline'));
            if (url.indexOf('identitytoolkit') !== -1 || url.indexOf('securetoken') !== -1) {
                return Promise.resolve({
                    ok: true, status: 200,
                    json: function () { return Promise.resolve({ idToken: 'tok', id_token: 'tok', refreshToken: 'ref', refresh_token: 'ref', expiresIn: '3600', expires_in: '3600' }); },
                    text: function () { return Promise.resolve(''); }
                });
            }
            var match = url.match(/documents\/stores\/([A-Za-z0-9]+)/);
            var code = match ? decodeURIComponent(match[1]) : '';
            if (method === 'GET') {
                if (window.__fake.docs[code]) {
                    var doc = window.__fake.docs[code];
                    return Promise.resolve({ ok: true, status: 200, json: function () { return Promise.resolve(doc); }, text: function () { return Promise.resolve(''); } });
                }
                return Promise.resolve({
                    ok: false, status: 404,
                    json: function () { return Promise.resolve({}); },
                    text: function () { return Promise.resolve('{"error":{"message":"no document"}}'); }
                });
            }
            if (method === 'PATCH') {
                window.__fake.docs[code] = { fields: JSON.parse(options.body).fields };
                window.__fake.patches += 1;
                window.__saveFake();
                return Promise.resolve({ ok: true, status: 200, json: function () { return Promise.resolve({}); }, text: function () { return Promise.resolve(''); } });
            }
            return Promise.resolve({ ok: false, status: 400, json: function () { return Promise.resolve({}); }, text: function () { return Promise.resolve('bad'); } });
        };
    });

    const base = `http://localhost:${PORT}/index.html`;
    const names = async () => page.$$eval('.row .name', (els) => els.map((e) => e.textContent.trim()));
    const syncState = async () => page.evaluate(() => window.StoreSync.state());
    const fakeDoc = async (code) => page.evaluate((c) => window.__fake.docs[c] || null, code);
    const payloadOf = async (code) => {
        const doc = await fakeDoc(code);
        if (!doc || !doc.fields || !doc.fields.payload) return null;
        try { return JSON.parse(doc.fields.payload.stringValue); } catch (e) { return null; }
    };

    // ---------- 1. first run makes a store code and pushes ----------
    await page.goto(base + '#/sync', { waitUntil: 'load' });
    await wait(900);
    const s1 = await syncState();
    check('store code generated', /^[A-Z0-9]{6}$/.test(s1.code), s1.code);
    check('first sync pushed', (await page.evaluate(() => window.__fake.patches)) >= 1);
    const doc1 = await fakeDoc(s1.code);
    check('document written under stores/{code}', doc1 !== null && !!doc1.fields.payload);
    const payload1 = await payloadOf(s1.code);
    check('payload is the backup shape', !!(payload1 && payload1.version === 3 && Array.isArray(payload1.containers)), JSON.stringify(payload1).slice(0, 60));
    check('status is ok after sync', s1.status === 'ok', s1.status);
    const shown = await page.$eval('.code', (el) => ({ text: el.textContent.trim(), dir: el.getAttribute('dir'), ltr: getComputedStyle(el).direction }));
    check('displayed code matches the stored code', shown.text === s1.code, shown.text + ' vs ' + s1.code);
    check('code renders left to right', shown.dir === 'ltr' && shown.ltr === 'ltr', shown.dir + '/' + shown.ltr);
    const joinDir = await page.$eval('#join-code', (el) => getComputedStyle(el).direction);
    check('join box is left to right', joinDir === 'ltr', joinDir);
    await page.screenshot({ path: path.join(SHOTS, '26-sync-screen.png') });

    // ---------- 2. local change syncs up ----------
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    await page.$eval('#quick-add', (el) => { el.value = ''; });
    await page.type('#quick-add', 'زينب حسن');
    await wait(120);
    await page.click('[data-act="quick-add"]');
    await wait(2200);
    const payload2 = await payloadOf(s1.code);
    const flat2 = JSON.stringify(payload2 && payload2.containers);
    check('new name pushed to the store', flat2.indexOf('زينب حسن') !== -1, flat2.slice(0, 80));

    // ---------- 3. a second device joins with the code ----------
    await page.evaluate(() => { localStorage.removeItem('cf.data.v1'); localStorage.removeItem('cf.sync.v1'); });
    await page.reload({ waitUntil: 'load' });
    await wait(400);
    await page.goto(base + '#/sync', { waitUntil: 'load' });
    await wait(900);
    const s2 = await syncState();
    check('fresh install gets its own code', s2.code !== s1.code, s2.code + ' vs ' + s1.code);
    await page.$eval('#join-code', (el) => { el.value = ''; });
    await page.type('#join-code', s1.code);
    await wait(150);
    await page.click('[data-act="code-join"]');
    await wait(2200);
    const s3 = await syncState();
    check('join switched to the store code', s3.code === s1.code, s3.code);
    await page.goto(base + '#/', { waitUntil: 'load' });
    await wait(400);
    await page.$eval('#q', (el) => { el.value = ''; });
    await page.type('#q', 'زينب');
    await wait(300);
    check('joined device sees the other device names', (await names()).join('|') === 'زينب حسن', (await names()).join('|'));

    // ---------- 4. offline keeps working, then flushes ----------
    await page.evaluate(() => { window.__fake.online = false; });
    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    const patchesBefore = await page.evaluate(() => window.__fake.patches);
    await page.$eval('#quick-add', (el) => { el.value = ''; });
    await page.type('#quick-add', 'وليد سامي');
    await wait(120);
    await page.click('[data-act="quick-add"]');
    await wait(1800);
    check('offline change stays local', (await page.evaluate(() => window.__fake.patches)) === patchesBefore);
    const s4 = await syncState();
    check('status says offline', s4.status === 'offline', s4.status);
    check('name still saved locally', (await names()).indexOf('وليد سامي') > -1, (await names()).join('|'));

    await page.evaluate(() => { window.__fake.online = true; });
    await page.goto(base + '#/sync', { waitUntil: 'load' });
    await wait(500);
    await page.click('[data-act="sync-now"]');
    await wait(1500);
    const payload3 = await payloadOf(s1.code);
    check('offline change flushed when back online', JSON.stringify(payload3 && payload3.containers).indexOf('وليد سامي') !== -1);

    // ---------- 5. remote change comes down ----------
    await page.evaluate((code) => {
        var doc = window.__fake.docs[code];
        var payload = JSON.parse(doc.fields.payload.stringValue);
        payload.containers[2] = [{ name: 'سعاد منصور', added: '2026-12-12' }];
        doc.fields.payload = { stringValue: JSON.stringify(payload) };
        doc.fields.rev = { integerValue: String(Number(doc.fields.rev.integerValue) + 3) };
        doc.fields.updatedAt = { integerValue: String(Date.now() + 5000) };
        window.__saveFake();
    }, s1.code);
    await page.click('[data-act="sync-now"]');
    await wait(1600);
    await page.goto(base + '#/c/3', { waitUntil: 'load' });
    await wait(400);
    check('remote change shows up locally', (await names()).indexOf('سعاد منصور') > -1, (await names()).join('|'));
    const s5 = await syncState();
    check('status ok after remote pull', s5.status === 'ok', s5.status);
    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    const bad = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
    process.exit(bad.length === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
