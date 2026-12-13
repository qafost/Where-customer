// Voice notes: hold to record, play/pause, delete, metadata in the payload.
const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ASSETS = path.join(__dirname, '..', 'assets');
const SHOTS = '/downloads/apk-shots';
const PORT = 8778;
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

const seed = {
    count: 13,
    numbers: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
    limit: 0,
    slots: [[{ n: 'أحمد فتحي', note: '', done: false, added: '2026-12-11', kind: '' }], [], [], [], [], [], [], [], [], [], [], [], [], [], []],
    ship: []
};

(async () => {
    await new Promise((r) => server.listen(PORT, r));
    const browser = await puppeteer.launch({
        executablePath: '/usr/bin/google-chrome-stable',
        headless: 'new',
        args: [
            '--no-sandbox', '--disable-dev-shm-usage', '--font-render-hinting=none',
            '--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream',
            '--autoplay-policy=no-user-gesture-required'
        ]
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
    const shot = async (file) => {
        await page.evaluate(() => {
            const box = document.querySelector('.voicebox');
            if (box) box.scrollIntoView({ block: 'center' });
        });
        await wait(180);
        await page.screenshot({ path: path.join(SHOTS, file) });
    };
    const pressMic = () => page.evaluate(() => {
        const btn = document.querySelector('[data-act="rec-start"]');
        btn.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
    });
    const releaseMic = () => page.evaluate(() => {
        document.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
    });

    await page.goto(base + '#/c/1', { waitUntil: 'load' });
    await wait(400);
    await page.click('.row');
    await wait(250);
    await page.click('[data-act="note-open"]');
    await wait(300);
    check('mic button next to the note field', (await page.$('[data-act="rec-start"]')) !== null);
    check('voice support detected', await page.evaluate(() => !!(window.VoiceNotes && VoiceNotes.supported())));
    await shot('54-voice-idle.png');

    // ---------- hold to record ----------
    await pressMic();
    await wait(2600);
    check('recording bar shows while pressed', (await page.$('.reclive')) !== null);
    check('timer counts seconds', (await page.$eval('#rectime', (el) => el.textContent.trim())) !== '0:00', await page.$eval('#rectime', (el) => el.textContent.trim()));
    await shot('55-voice-recording.png');
    await releaseMic();
    await wait(1200);
    const rows = await page.$$('.noterow');
    check('releasing saves the clip', rows.length === 1, rows.length);
    check('saved clip shows its length', /^0:0[1-9]$/.test((await page.$eval('.notedur', (el) => el.textContent.trim()))), await page.$eval('.notedur', (el) => el.textContent.trim()));
    await shot('56-voice-saved.png');

    const stored = await page.evaluate(() => {
        const data = JSON.parse(localStorage.getItem('cf.data.v1'));
        return (data.slots[0][0].notes || []).map((n) => n.dur);
    });
    check('clip metadata rides in the payload', stored.length === 1 && stored[0] >= 1, JSON.stringify(stored));

    // ---------- play / pause ----------
    await page.click('[data-act="note-play"]');
    await wait(700);
    check('playing state reaches the button', (await page.$eval('[data-act="note-play"]', (el) => el.textContent.trim())) !== '\u25B6',
        await page.$eval('[data-act="note-play"]', (el) => el.textContent.trim()));
    await page.click('[data-act="note-play"]');
    await wait(500);
    check('second tap stops playback', (await page.evaluate(() => VoiceNotes.playingId())) === '', await page.evaluate(() => VoiceNotes.playingId()));

    // ---------- cancel while recording ----------
    await pressMic();
    await wait(1200);
    await page.click('[data-act="rec-cancel"]');
    await wait(800);
    check('cancel does not save a clip', (await page.$$('.noterow')).length === 1, (await page.$$('.noterow')).length);

    // ---------- a second clip, then delete one ----------
    await pressMic();
    await wait(1500);
    await releaseMic();
    await wait(1200);
    check('a name can hold several clips', (await page.$$('.noterow')).length === 2, (await page.$$('.noterow')).length);
    await page.click('.noterow [data-act="note-del"]');
    await wait(500);
    check('deleting one clip leaves the other', (await page.$$('.noterow')).length === 1, (await page.$$('.noterow')).length);

    check('no page errors', errors.length === 0, JSON.stringify(errors));

    await browser.close();
    server.close();
    const bad = results.filter((r) => !r.ok);
    console.log(JSON.stringify(results, null, 1));
    console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
    process.exit(bad.length === 0 ? 0 : 1);
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
