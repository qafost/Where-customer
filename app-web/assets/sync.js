/* Store sync: one Firestore document per store code, REST only (no SDK).
   Works offline first: local data is the source of truth until a sync lands. */
(function () {
    'use strict';

    // Injected at build time from keys/firebase-api-key.txt (not committed).
    var API_KEY = window.FIREBASE_API_KEY || 'REPLACE_WITH_FIREBASE_API_KEY';
    var PROJECT = 'where-customer';
    var AUTH_KEY = 'cf.auth.v1';
    var SYNC_KEY = 'cf.sync.v1';
    var POLL_MS = 5000;
    var DEBOUNCE_MS = 1200;
    var ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

    var opts = null;
    var meta = null;
    var auth = null;
    var busy = false;
    var debounceTimer = null;
    var poller = null;
    var state = { status: 'off', code: '', error: '', lastSync: 0, firstRun: false };

    function now() { return Date.now(); }

    function readJson(key) {
        try { return JSON.parse(localStorage.getItem(key) || 'null'); } catch (e) { return null; }
    }

    function writeJson(key, value) {
        try { localStorage.setItem(key, JSON.stringify(value)); } catch (e) {}
    }

    function randomCode(length) {
        var out = '';
        for (var i = 0; i < length; i += 1) out += ALPHABET.charAt(Math.floor(Math.random() * ALPHABET.length));
        return out;
    }

    function cleanCode(value) {
        return String(value || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 6);
    }

    function saveMeta() { writeJson(SYNC_KEY, meta); }

    function setState(patch) {
        for (var key in patch) {
            if (Object.prototype.hasOwnProperty.call(patch, key)) state[key] = patch[key];
        }
        if (opts && typeof opts.onState === 'function') opts.onState(state);
    }

    function shortError(text, status) {
        var message = String(text || '');
        if (message.indexOf('does not exist for project') !== -1) return 'nodb';
        try {
            var parsed = JSON.parse(message);
            if (parsed && parsed.error && parsed.error.message) message = parsed.error.message;
        } catch (e) {}
        return 'HTTP ' + status + ': ' + message.slice(0, 140);
    }

    function token() {
        var t = now();
        if (auth && auth.idToken && auth.expiresAt > t + 60000) return Promise.resolve(auth.idToken);
        if (auth && auth.refreshToken) {
            return fetch('https://securetoken.googleapis.com/v1/token?key=' + API_KEY, {
                method: 'POST',
                headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                body: 'grant_type=refresh_token&refresh_token=' + encodeURIComponent(auth.refreshToken)
            }).then(function (r) { return r.json(); }).then(function (d) {
                if (!d.id_token) throw new Error('انتهت الجلسة، جرّب تاني.');
                auth = { idToken: d.id_token, refreshToken: d.refresh_token, expiresAt: now() + (Number(d.expires_in) || 3600) * 1000 };
                writeJson(AUTH_KEY, auth);
                return auth.idToken;
            });
        }
        return fetch('https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=' + API_KEY, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ returnSecureToken: true })
        }).then(function (r) { return r.json(); }).then(function (d) {
            if (!d.idToken) throw new Error('مش قادر أدخل على Firebase.');
            auth = { idToken: d.idToken, refreshToken: d.refreshToken, expiresAt: now() + (Number(d.expiresIn) || 3600) * 1000 };
            writeJson(AUTH_KEY, auth);
            return d.idToken;
        });
    }

    function docUrl(code) {
        return 'https://firestore.googleapis.com/v1/projects/' + PROJECT +
            '/databases/(default)/documents/stores/' + encodeURIComponent(code);
    }

    function parseDoc(doc) {
        var fields = (doc && doc.fields) || {};
        var payload = null;
        if (fields.payload && fields.payload.stringValue) {
            try { payload = JSON.parse(fields.payload.stringValue); } catch (e) { payload = null; }
        }
        return {
            payload: payload,
            rev: Number((fields.rev && fields.rev.integerValue) || 0),
            updatedAt: Number((fields.updatedAt && fields.updatedAt.integerValue) || 0)
        };
    }

    function countNames(payload) {
        if (!payload) return 0;
        // payloads written before 2.6 used "containers" instead of "slots"
        var list = Array.isArray(payload.slots) ? payload.slots : (Array.isArray(payload.containers) ? payload.containers : null);
        if (!list) return 0;
        var n = 0;
        for (var i = 0; i < list.length; i += 1) {
            if (Array.isArray(list[i])) n += list[i].length;
        }
        if (Array.isArray(payload.ship)) n += payload.ship.length;
        return n;
    }

    function pull(tok) {
        return fetch(docUrl(meta.code), { headers: { Authorization: 'Bearer ' + tok } }).then(function (r) {
            if (r.ok) return r.json().then(parseDoc);
            return r.text().then(function (text) {
                var err = shortError(text, r.status);
                if (err === 'nodb') throw new Error('nodb');
                if (r.status === 404) return null;
                throw new Error(err);
            });
        });
    }

    function push(tok, rev) {
        var body = {
            fields: {
                payload: { stringValue: JSON.stringify(opts.getPayload()) },
                rev: { integerValue: String(rev) },
                updatedAt: { integerValue: String(now()) },
                device: { stringValue: meta.device || '' }
            }
        };
        var url = docUrl(meta.code) +
            '?updateMask.fieldPaths=payload&updateMask.fieldPaths=rev&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=device';
        return fetch(url, {
            method: 'PATCH',
            headers: { Authorization: 'Bearer ' + tok, 'Content-Type': 'application/json' },
            body: JSON.stringify(body)
        }).then(function (r) {
            if (r.ok) return r.json();
            return r.text().then(function (text) { throw new Error(shortError(text, r.status)); });
        }).then(function () {
            meta.rev = rev;
            meta.updatedAt = now();
            meta.dirty = false;
            saveMeta();
        });
    }

    function syncNow() {
        if (!opts || !meta || !meta.code || busy) return Promise.resolve();
        if (navigator.onLine === false) {
            setState({ status: 'offline' });
            return Promise.resolve();
        }
        busy = true;
        setState({ status: 'syncing', error: '' });
        return token().then(function (tok) {
            return pull(tok).then(function (remote) {
                if (!remote) {
                    if (state.mode === 'join') throw new Error('الكود ده مفيهوش بيانات. اتأكد من الحروف.');
                    return push(tok, Math.max(1, meta.rev + 1));
                }
                var localNewer = meta.dirty && meta.updatedAt >= remote.updatedAt;
                if (!localNewer && remote.updatedAt > meta.updatedAt) {
                    var localPayload = typeof opts.getPayload === 'function' ? opts.getPayload() : null;
                    if (countNames(remote.payload) === 0 && countNames(localPayload) > 0) {
                        // the cloud copy is empty but this phone has names: the phone wins
                        return push(tok, Math.max(remote.rev, meta.rev) + 1);
                    }
                    if (remote.payload) opts.setPayload(remote.payload);
                    meta.rev = remote.rev;
                    meta.updatedAt = remote.updatedAt;
                    meta.dirty = false;
                    saveMeta();
                    return null;
                }
                if (localNewer || meta.updatedAt > remote.updatedAt) {
                    return push(tok, Math.max(remote.rev, meta.rev) + 1);
                }
                meta.rev = Math.max(meta.rev, remote.rev);
                meta.dirty = false;
                saveMeta();
                return null;
            });
        }).then(function () {
            setState({ status: 'ok', lastSync: now(), error: '' });
        }).catch(function (e) {
            var message = String((e && e.message) || e);
            if (message === 'nodb') setState({ status: 'nodb', error: 'قاعدة البيانات لسه مش متعملة في Firebase.' });
            else setState({ status: 'error', error: message.slice(0, 140) });
        }).then(function () { busy = false; });
    }

    function scheduleSync() {
        if (debounceTimer) clearTimeout(debounceTimer);
        debounceTimer = setTimeout(function () { debounceTimer = null; syncNow(); }, DEBOUNCE_MS);
    }

    function markDirty() {
        if (!meta) return;
        meta.dirty = true;
        meta.updatedAt = now();
        saveMeta();
        scheduleSync();
    }

    function ensureMeta() {
        meta = readJson(SYNC_KEY);
        if (!meta || !meta.code) {
            meta = { code: randomCode(6), rev: 0, updatedAt: 0, dirty: true, device: randomCode(8) };
            saveMeta();
            state.firstRun = true;
        }
        if (!meta.device) {
            meta.device = randomCode(8);
            saveMeta();
        }
        state.code = meta.code;
        return meta;
    }

    function init(options) {
        ensureMeta();
        if (localStorage.getItem('cf.sync.off') === '1') {
            state.status = 'off';
            if (options && typeof options.onState === 'function') options.onState(state);
            return;
        }
        opts = options;
        auth = readJson(AUTH_KEY);
        setState({ code: meta.code });
        if (poller) clearInterval(poller);
        poller = setInterval(function () { syncNow(); }, POLL_MS);
        syncNow();
    }

    function join(rawCode) {
        var code = cleanCode(rawCode);
        if (code.length !== 6) return false;
        meta.code = code;
        meta.rev = 0;
        meta.updatedAt = 0;
        meta.dirty = false;
        state.mode = 'join';
        saveMeta();
        setState({ code: code, status: 'syncing', error: '' });
        syncNow().then(function () {
            if (state.status !== 'ok') {
                state.mode = '';
                return;
            }
            state.mode = '';
            setState({ status: 'ok' });
        });
        return true;
    }

    function adopt(rawCode) {
        var code = cleanCode(rawCode);
        if (code.length !== 6) return false;
        if (meta && meta.code === code) return true;
        meta = { code: code, rev: 0, updatedAt: 0, dirty: false, device: (meta && meta.device) || randomCode(8) };
        saveMeta();
        setState({ code: code, status: 'syncing', error: '' });
        if (opts) syncNow();
        return true;
    }

    function newCode() {
        meta.code = randomCode(6);
        meta.rev = 0;
        meta.updatedAt = 0;
        meta.dirty = true;
        state.mode = 'host';
        saveMeta();
        setState({ code: meta.code, status: 'syncing', error: '' });
        syncNow();
        return meta.code;
    }

    ensureMeta();

    window.StoreSync = {
        init: init,
        markDirty: markDirty,
        syncNow: syncNow,
        join: join,
        adopt: adopt,
        newCode: newCode,
        state: function () { return state; },
        code: function () { return meta ? meta.code : ''; },
        token: token,
        project: PROJECT,
        apiKey: API_KEY
    };
}());
