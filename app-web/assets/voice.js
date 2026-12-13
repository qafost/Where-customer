// Voice notes: record, store and play short audio clips attached to a name.
// Audio bytes live in IndexedDB on the device (localStorage is too small for blobs);
// only the clip's metadata rides in the synced payload.
(function () {
    'use strict';

    var DB_NAME = 'cf.voice.v1';
    var STORE = 'clips';
    var MAX_SECONDS = 60;
    var dbPromise = null;

    function openDb() {
        if (dbPromise) return dbPromise;
        dbPromise = new Promise(function (resolve, reject) {
            if (!window.indexedDB) { reject(new Error('المتصفح مش بيدعم تخزين الصوت.')); return; }
            var req = indexedDB.open(DB_NAME, 1);
            req.onupgradeneeded = function () {
                var db = req.result;
                if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE);
            };
            req.onsuccess = function () { resolve(req.result); };
            req.onerror = function () { reject(req.error || new Error('مش قادر أفتح تخزين الصوت.')); };
        });
        return dbPromise;
    }

    function withStore(mode, fn) {
        return openDb().then(function (db) {
            return new Promise(function (resolve, reject) {
                var tx = db.transaction(STORE, mode);
                var store = tx.objectStore(STORE);
                var out = fn(store);
                tx.oncomplete = function () { resolve(out && out.result !== undefined ? out.result : undefined); };
                tx.onerror = function () { reject(tx.error || new Error('مشكلة في تخزين الصوت.')); };
            });
        });
    }

    function put(id, blob) {
        return withStore('readwrite', function (store) {
            var req = store.put({ blob: blob, at: Date.now() }, id);
            return req;
        });
    }

    function get(id) {
        return openDb().then(function (db) {
            return new Promise(function (resolve, reject) {
                var tx = db.transaction(STORE, 'readonly');
                var req = tx.objectStore(STORE).get(id);
                req.onsuccess = function () { resolve(req.result ? req.result.blob : null); };
                req.onerror = function () { reject(req.error || new Error('مشكلة في تخزين الصوت.')); };
            });
        });
    }

    function del(id) {
        return withStore('readwrite', function (store) {
            var req = store.delete(id);
            return req;
        });
    }

    function newId() {
        return 'v' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
    }

    // ---------- recording ----------
    var rec = { active: false, mr: null, stream: null, chunks: [], startedAt: 0, timer: null, cancelled: false };

    function supported() {
        return !!(window.MediaRecorder && navigator.mediaDevices && navigator.mediaDevices.getUserMedia);
    }

    function pickMime() {
        var options = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg;codecs=opus'];
        for (var i = 0; i < options.length; i += 1) {
            if (window.MediaRecorder && MediaRecorder.isTypeSupported && MediaRecorder.isTypeSupported(options[i])) return options[i];
        }
        return '';
    }

    function start(handlers) {
        var h = handlers || {};
        if (rec.active) return Promise.resolve(false);
        if (!supported()) {
            if (h.onError) h.onError('التسجيل مش متاح على الجهاز ده.');
            return Promise.resolve(false);
        }
        return navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true } })
            .then(function (stream) {
                var mime = pickMime();
                var mr;
                try {
                    mr = mime ? new MediaRecorder(stream, { mimeType: mime, audioBitsPerSecond: 16000 }) : new MediaRecorder(stream);
                } catch (e) {
                    mr = new MediaRecorder(stream);
                }
                rec.active = true;
                rec.cancelled = false;
                rec.mr = mr;
                rec.stream = stream;
                rec.chunks = [];
                rec.startedAt = Date.now();
                mr.ondataavailable = function (e) { if (e.data && e.data.size) rec.chunks.push(e.data); };
                mr.onstop = function () {
                    var seconds = Math.max(1, Math.round((Date.now() - rec.startedAt) / 1000));
                    var cancelled = rec.cancelled;
                    var blob = rec.chunks.length ? new Blob(rec.chunks, { type: rec.chunks[0].type || 'audio/webm' }) : null;
                    cleanup();
                    if (cancelled) { if (h.onCancel) h.onCancel(); return; }
                    if (!blob || blob.size === 0) { if (h.onError) h.onError('مفيش صوت اتسجل. جرّب تاني.'); return; }
                    if (h.onDone) h.onDone(blob, Math.min(MAX_SECONDS, seconds));
                };
                mr.start();
                var tick = 0;
                rec.timer = setInterval(function () {
                    tick += 1;
                    if (tick > MAX_SECONDS) { stop(); return; }
                    if (h.onTick) h.onTick(tick, MAX_SECONDS);
                }, 1000);
                if (h.onStart) h.onStart();
                return true;
            })
            .catch(function () {
                cleanup();
                if (h.onError) h.onError('مش قادر أوصل للمايك. اسمح للتطبيق بالمايك من إعدادات التليفون.');
                return false;
            });
    }

    function cleanup() {
        rec.active = false;
        if (rec.timer) { clearInterval(rec.timer); rec.timer = null; }
        if (rec.stream) {
            try { rec.stream.getTracks().forEach(function (t) { t.stop(); }); } catch (e) {}
        }
        rec.mr = null;
        rec.stream = null;
        rec.chunks = [];
    }

    function stop() {
        if (!rec.active || !rec.mr) return;
        try { rec.mr.stop(); } catch (e) { cleanup(); }
    }

    function cancel() {
        if (!rec.active || !rec.mr) return;
        rec.cancelled = true;
        try { rec.mr.stop(); } catch (e) { cleanup(); }
    }

    // ---------- playback ----------
    var playing = { id: '', el: null, url: '' };

    function stopPlay() {
        if (playing.el) {
            try { playing.el.pause(); } catch (e) {}
        }
        if (playing.url) { try { URL.revokeObjectURL(playing.url); } catch (e) {} }
        playing = { id: '', el: null, url: '' };
    }

    function play(id, handlers) {
        var h = handlers || {};
        if (playing.id === id) { stopPlay(); if (h.onStop) h.onStop(); return Promise.resolve(false); }
        stopPlay();
        return get(id).then(function (blob) {
            if (blob) return blob;
            if (h.onLoading) h.onLoading();
            return download(id);
        }).then(function (blob) {
            if (!blob) { if (h.onError) h.onError('الملف الصوتي مش موجود على التليفون ده.'); return false; }
            var url = URL.createObjectURL(blob);
            var el = new Audio();
            el.src = url;
            playing = { id: id, el: el, url: url };
            el.onended = function () { stopPlay(); if (h.onStop) h.onStop(); };
            el.onerror = function () { stopPlay(); if (h.onError) h.onError('مش قادر أشغل التسجيل.'); };
            el.play().then(function () { if (h.onStart) h.onStart(); }).catch(function () {
                stopPlay();
                if (h.onError) h.onError('مش قادر أشغل التسجيل.');
            });
            return true;
        }).catch(function () {
            if (h.onError) h.onError('مش قادر أفتح التسجيل.');
            return false;
        });
    }

    // ---------- sync: one Firestore document per clip ----------
    var BASE = 'https://firestore.googleapis.com/v1/projects/';

    function docUrl(code, id) {
        var project = (window.StoreSync && window.StoreSync.project) || 'where-customer';
        return BASE + project + '/databases/(default)/documents/stores/' + encodeURIComponent(code) + '/voice/' + encodeURIComponent(id);
    }

    function authHeaders() {
        if (!window.StoreSync || typeof window.StoreSync.token !== 'function') return Promise.reject(new Error('no auth'));
        return window.StoreSync.token().then(function (tok) {
            return { 'Content-Type': 'application/json', Authorization: 'Bearer ' + tok };
        });
    }

    function blobToBase64(blob) {
        return new Promise(function (resolve, reject) {
            var reader = new FileReader();
            reader.onload = function () {
                var s = String(reader.result || '');
                resolve(s.slice(s.indexOf(',') + 1));
            };
            reader.onerror = function () { reject(reader.error || new Error('read failed')); };
            reader.readAsDataURL(blob);
        });
    }

    function base64ToBlob(b64, type) {
        var bin = atob(b64);
        var bytes = new Uint8Array(bin.length);
        for (var i = 0; i < bin.length; i += 1) bytes[i] = bin.charCodeAt(i);
        return new Blob([bytes], { type: type || 'audio/webm' });
    }

    function upload(id, blob, info) {
        var code = window.StoreSync && window.StoreSync.code ? window.StoreSync.code() : '';
        if (!code) return Promise.resolve({ ok: false, reason: 'nocode' });
        return blobToBase64(blob).then(function (b64) {
            return authHeaders().then(function (headers) {
                var body = {
                    fields: {
                        payload: { stringValue: b64 },
                        dur: { integerValue: String(info.dur || 1) },
                        name: { stringValue: String(info.name || '') },
                        at: { stringValue: String(info.at || '') },
                        device: { stringValue: String(info.d || '') },
                        type: { stringValue: blob.type || 'audio/webm' }
                    }
                };
                return fetch(docUrl(code, id), { method: 'PATCH', headers: headers, body: JSON.stringify(body) });
            }).then(function (res) { return { ok: res.ok, status: res.status }; });
        }).catch(function (e) { return { ok: false, reason: String((e && e.message) || e) }; });
    }

    function download(id) {
        var code = window.StoreSync && window.StoreSync.code ? window.StoreSync.code() : '';
        if (!code) return Promise.resolve(null);
        return authHeaders().then(function (headers) {
            return fetch(docUrl(code, id), { method: 'GET', headers: headers });
        }).then(function (res) {
            if (!res.ok) return null;
            return res.json();
        }).then(function (doc) {
            if (!doc || !doc.fields || !doc.fields.payload) return null;
            var blob = base64ToBlob(doc.fields.payload.stringValue, doc.fields.type ? doc.fields.type.stringValue : 'audio/webm');
            return put(id, blob).then(function () { return blob; });
        }).catch(function () { return null; });
    }

    function remove(id) {
        var code = window.StoreSync && window.StoreSync.code ? window.StoreSync.code() : '';
        if (!code) return Promise.resolve(false);
        return authHeaders().then(function (headers) {
            return fetch(docUrl(code, id), { method: 'DELETE', headers: headers });
        }).then(function (res) { return res.ok || res.status === 404; }).catch(function () { return false; });
    }

    window.VoiceNotes = {
        upload: upload,
        download: download,
        remove: remove,
        supported: supported,
        maxSeconds: MAX_SECONDS,
        start: start,
        stop: stop,
        cancel: cancel,
        put: put,
        get: get,
        del: del,
        play: play,
        stopPlay: stopPlay,
        playingId: function () { return playing.id; },
        isRecording: function () { return rec.active; },
        newId: newId
    };
}());
