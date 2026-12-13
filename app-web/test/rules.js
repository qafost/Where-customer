// Verifies the deployed Firestore rules against the real project (needs network).
// Checks: document GET by code works, collection LIST is denied, create/update works, delete denied.
const https = require('https');

const KEY = process.env.FIREBASE_API_KEY ||
  require('fs').readFileSync(process.env.FIREBASE_KEY_FILE || '/downloads/keys/firebase-api-key.txt', 'utf8').trim();
const PROJECT = 'where-customer';
const BASE = `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents`;
const results = [];
const check = (name, ok, extra) => results.push({ name, ok, extra: extra === undefined ? '' : String(extra) });

function request(method, url, body, headers) {
    return new Promise((resolve, reject) => {
        const data = body ? JSON.stringify(body) : null;
        const req = https.request(url, { method, headers: Object.assign({ 'Content-Type': 'application/json' }, headers || {}) }, (res) => {
            let text = '';
            res.on('data', (c) => { text += c; });
            res.on('end', () => resolve({ status: res.statusCode, text }));
        });
        req.on('error', reject);
        if (data) req.write(data);
        req.end();
    });
}

(async () => {
    const auth = await request('POST', `https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${KEY}`, { returnSecureToken: true });
    const token = JSON.parse(auth.text || '{}').idToken;
    check('anonymous sign-in', !!token);
    if (!token) return finish();
    const authHeaders = { Authorization: 'Bearer ' + token };

    const docGet = await request('GET', `${BASE}/stores/8FJ5VJ`, null, authHeaders);
    check('single document GET by code works', docGet.status === 200, 'HTTP ' + docGet.status);

    const list = await request('GET', `${BASE}/stores`, null, authHeaders);
    const listBody = list.text.slice(0, 120);
    check('collection LIST is denied', list.status === 403, 'HTTP ' + list.status + ' ' + listBody);

    const probe = `${BASE}/stores/RULESPROBE?updateMask.fieldPaths=payload&updateMask.fieldPaths=rev&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=device`;
    const write = await request('PATCH', probe, {
        fields: {
            payload: { stringValue: '{"app":"container-finder","probe":true,"note":"rules check, safe to ignore"}' },
            rev: { integerValue: '1' },
            updatedAt: { integerValue: String(Date.now()) },
            device: { stringValue: 'rules-test' }
        }
    }, authHeaders);
    check('create/update document works', write.status === 200, 'HTTP ' + write.status);

    const readBack = await request('GET', `${BASE}/stores/RULESPROBE`, null, authHeaders);
    check('probe document reads back', readBack.status === 200 && readBack.text.indexOf('rules check') !== -1, 'HTTP ' + readBack.status);

    const del = await request('DELETE', `${BASE}/stores/RULESPROBE`, null, authHeaders);
    check('delete is denied by the rules', del.status === 403, 'HTTP ' + del.status);

    const query = await request('POST', `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents:runQuery`,
        { structuredQuery: { from: [{ collectionId: 'stores' }], limit: 5 } }, authHeaders);
    check('collection query (runQuery) is denied', query.status === 403, 'HTTP ' + query.status);

    finish();

    function finish() {
        const bad = results.filter((r) => !r.ok);
        console.log(JSON.stringify(results, null, 1));
        console.log(bad.length === 0 ? 'ALL PASS (' + results.length + ')' : 'FAILURES: ' + bad.length);
        process.exit(bad.length === 0 ? 0 : 1);
    }
})().catch((e) => { console.error('ERROR', e); process.exit(1); });
