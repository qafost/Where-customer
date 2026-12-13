(function () {
    'use strict';

    var SLOT_COUNT = 16;
    var DEFAULT_CONTAINERS = 13;
    var STORE_KEY = 'cf.data.v1';
    var DIACRITICS = /[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]/g;

    var state = loadState();
    var applying = false;
    var ui = {
        query: '', openKey: null, pasting: false, draft: '',
        notice: '', bad: false, mode: 'none', importText: '', confirm: 0, pendingNotice: '',
        listText: '', listTarget: null, listening: false,
        panel: '', panelKey: '', editText: '', noteText: '', addText: '', limitDraft: null, addKind: 'ship', confirmNewCode: false,
        numMode: 'none', numIndex: -1, numValue: '',
        filter: 'all', cfilter: 'all', selectMode: null, selected: {}, moveOpen: false, confirmDone: false, staleDraft: null,
        rec: false, recSecs: 0, sheet: false, sheetNum: 0, sheetText: ''
    };

    restoreBackup();

    sortContainers();

    var PREFS_KEY = 'cf.prefs.v1';
    var prefs = loadPrefs();

    function loadPrefs() {
        var out = { theme: 'auto', sort: 'az', staleDays: 0, device: '', recent: [] };
        try {
            var raw = JSON.parse(localStorage.getItem(PREFS_KEY) || '{}');
            if (raw && typeof raw === 'object') {
                if (raw.theme === 'light' || raw.theme === 'dark' || raw.theme === 'auto') out.theme = raw.theme;
                if (raw.sort === 'new' || raw.sort === 'old' || raw.sort === 'az') out.sort = raw.sort;
                var d = Math.round(Number(raw.staleDays));
                out.staleDays = isFinite(d) && d > 0 && d <= 365 ? d : 0;
                if (typeof raw.device === 'string') out.device = raw.device.slice(0, 24);
                if (Array.isArray(raw.recent)) out.recent = raw.recent.filter(function (x) { return typeof x === 'string' && x; }).slice(0, 5);
            }
        } catch (e) {}
        if (!out.device) out.device = guessDevice();
        return out;
    }

    function savePrefs() {
        try { localStorage.setItem(PREFS_KEY, JSON.stringify(prefs)); } catch (e) {}
    }

    function guessDevice() {
        var ua = navigator.userAgent || '';
        var m = ua.match(/Android[^;)]*;\s*([^;)]+?)(?:\s+Build\/|\))/);
        var model = m ? m[1].replace(/^[a-z]{2}[-_]/i, '').trim() : '';
        if (model && model.length > 1) return model.slice(0, 24);
        return 'موبايل ' + Math.random().toString(36).slice(2, 6).toUpperCase();
    }

    function applyTheme() {
        document.documentElement.setAttribute('data-theme', prefs.theme);
        var btn = document.getElementById('themebtn');
        if (btn) {
            btn.textContent = prefs.theme === 'dark' ? '\u2600' : (prefs.theme === 'light' ? '\u263E' : '\u25D0');
            btn.setAttribute('title', prefs.theme === 'dark' ? 'نهاري' : (prefs.theme === 'light' ? 'ليلي' : 'زي التليفون'));
        }
    }

    function logAdd(action, name, from, to) {
        if (!Array.isArray(state.log)) state.log = [];
        state.log.unshift({
            t: Date.now(), a: action, n: String(name == null ? '' : name).slice(0, 60),
            c: from == null ? null : from, to: to == null ? null : to, d: prefs.device
        });
        if (state.log.length > 200) state.log.length = 200;
    }

    function rangeNumbers(n) {
        var out = [];
        for (var i = 0; i < n; i += 1) out.push(i + 1);
        return out;
    }

    // Keeps the numbers that are already saved and repairs the rest: a duplicate or
    // missing value takes the smallest number nobody is using, so no container is
    // ever renamed by a load.
    function cleanNumbers(raw, n) {
        var out = [];
        var seen = {};
        var usable = Array.isArray(raw) && raw.length >= n;
        for (var i = 0; i < n; i += 1) {
            var v = usable ? Math.round(Number(raw[i])) : NaN;
            if (!isFinite(v) || v < 1 || v > 999 || seen[v]) {
                out.push(0);
            } else {
                seen[v] = true;
                out.push(v);
            }
        }
        for (var j = 0; j < n; j += 1) {
            if (out[j] > 0) continue;
            var free = 1;
            while (seen[free]) free += 1;
            seen[free] = true;
            out[j] = free;
        }
        return out;
    }

    function numAt(index) { return state.numbers[index]; }

    function indexOfNumber(n) {
        for (var i = 0; i < state.count; i += 1) if (state.numbers[i] === n) return i;
        return -1;
    }

    function maxNumber() {
        var m = 0;
        for (var i = 0; i < state.count; i += 1) if (state.numbers[i] > m) m = state.numbers[i];
        return m;
    }

    function digitsOnly(value) {
        return String(value == null ? '' : value)
            .replace(/[\u0660-\u0669]/g, function (d) { return String(d.charCodeAt(0) - 0x0660); })
            .replace(/[\u06F0-\u06F9]/g, function (d) { return String(d.charCodeAt(0) - 0x06F0); })
            .replace(/[^\d]/g, '')
            .slice(0, 3);
    }

    function freeNumbers(want, exceptIndex) {
        var used = {};
        for (var i = 0; i < state.count; i += 1) if (i !== exceptIndex) used[state.numbers[i]] = true;
        var out = [];
        for (var n = 1; n <= 999 && out.length < want; n += 1) if (!used[n]) out.push(n);
        return out;
    }

    function numberCheck(raw, exceptIndex) {
        var digits = digitsOnly(raw);
        if (digits === '') return { num: 0, ok: false, tone: 'empty', text: 'اكتب رقم الكونتينر (من 1 لـ999).' };
        var n = parseInt(digits, 10);
        if (!isFinite(n) || n < 1) return { num: 0, ok: false, tone: 'bad', text: 'أصغر رقم ممكن هو 1.' };
        if (n > 999) return { num: 0, ok: false, tone: 'bad', text: 'أكبر رقم ممكن هو 999.' };
        var at = indexOfNumber(n);
        if (at >= 0 && at !== exceptIndex) {
            var held = state.slots[at].length;
            return {
                num: n, ok: false, tone: 'taken',
                text: 'الرقم ' + n + ' مستخدم في كونتينر موجود' + (held > 0 ? ' فيه ' + countLabel(held) : ' (فاضي)') + '. اختار رقم تاني.'
            };
        }
        if (at >= 0 && at === exceptIndex) return { num: n, ok: false, tone: 'same', text: 'ده نفس رقم الكونتينر الحالي.' };
        return { num: n, ok: true, tone: 'free', text: 'الرقم ' + n + ' فاضي وجاهز.' };
    }

    // Containers are always shown in number order, so a card's place on the grid
    // matches the number on the physical box.
    function sortContainers() {
        var pairs = [];
        for (var i = 0; i < state.count; i += 1) pairs.push({ n: state.numbers[i], s: state.slots[i] });
        pairs.sort(function (a, b) { return a.n - b.n; });
        var slots = emptySlots();
        var numbers = [];
        for (var j = 0; j < pairs.length; j += 1) {
            slots[j] = pairs[j].s;
            numbers.push(pairs[j].n);
        }
        state.slots = slots;
        state.numbers = numbers;
    }

    function emptySlots() {
        var out = [];
        for (var i = 0; i < SLOT_COUNT; i += 1) out.push([]);
        return out;
    }

    function normalizeState(data) {
        if (!data || !Array.isArray(data.slots)) return null;
        var slots = emptySlots();
        for (var i = 0; i < SLOT_COUNT; i += 1) {
            if (Array.isArray(data.slots[i])) slots[i] = cleanEntries(data.slots[i]);
        }
        var count = Math.min(SLOT_COUNT, Math.max(1, Math.round(data.count || DEFAULT_CONTAINERS)));
        return {
            count: count, slots: slots, numbers: cleanNumbers(data.numbers, count),
            limit: cleanLimit(data.limit), ship: cleanShip(data.ship), log: cleanLog(data.log)
        };
    }

    function loadState() {
        try {
            var raw = localStorage.getItem(STORE_KEY);
            if (raw) {
                var clean = normalizeState(JSON.parse(raw));
                if (clean) return clean;
            }
        } catch (e) {}
        return { count: DEFAULT_CONTAINERS, slots: emptySlots(), numbers: rangeNumbers(DEFAULT_CONTAINERS), limit: 0, ship: [], log: [] };
    }

    function storageWorks() {
        try {
            localStorage.setItem('cf.probe', '1');
            localStorage.removeItem('cf.probe');
            return true;
        } catch (e) {
            return false;
        }
    }

    function saveState() {
        try {
            localStorage.setItem(STORE_KEY, JSON.stringify({
                count: state.count, slots: state.slots, numbers: state.numbers,
                limit: state.limit, ship: state.ship, log: state.log || []
            }));
            document.getElementById('warn').hidden = true;
            backupSave();
            if (!applying && window.StoreSync && typeof window.StoreSync.markDirty === 'function') window.StoreSync.markDirty();
            return true;
        } catch (e) {
            document.getElementById('warn').hidden = false;
            return false;
        }
    }

    function normalise(value) {
        return String(value)
            .replace(DIACRITICS, '')
            .replace(/[\u0623\u0625\u0622\u0671]/g, '\u0627')
            .replace(/\u0649/g, '\u064A')
            .replace(/\u0626/g, '\u064A')
            .replace(/\u0624/g, '\u0648')
            .replace(/\u0629/g, '\u0647')
            .toLowerCase()
            .replace(/[^\p{L}\p{N}]+/gu, ' ')
            .trim();
    }

    function squash(value) { return normalise(value).replace(/ /g, ''); }

    function parseNames(text) {
        return String(text)
            .split(/[\n\r,;\u060C\u061B\t]+/)
            .map(function (part) { return part.replace(/^[\s\u2022*-]+/, ''); })
            .map(function (part) { return part.replace(/^[\d\u0660-\u0669]{1,3}\s*[.)\-]\s*/, ''); })
            .map(function (part) { return part.replace(/\s+/g, ' ').trim(); })
            .filter(function (part) { return part.length > 0 && part.length <= 80; });
    }

    function todayISO() {
        var d = new Date();
        var m = d.getMonth() + 1;
        var day = d.getDate();
        return d.getFullYear() + '-' + (m < 10 ? '0' + m : m) + '-' + (day < 10 ? '0' + day : day);
    }

    function makeEntry(name, meta) {
        var e = { n: String(name).replace(/\s+/g, ' ').trim(), note: '', done: false, added: todayISO(), kind: '' };
        if (meta) {
            if (typeof meta.note === 'string') e.note = meta.note.replace(/\s+/g, ' ').trim().slice(0, 120);
            if (meta.done === true) e.done = true;
            if (meta.kind === 'ship' || meta.kind === 'return') e.kind = meta.kind;
            if (typeof meta.added === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(meta.added)) e.added = meta.added;
            if (Array.isArray(meta.notes) && meta.notes.length) e.notes = cleanNotes(meta.notes);
        }
        return e;
    }

    function cleanNotes(raw) {
        if (!Array.isArray(raw)) return [];
        var out = [];
        raw.slice(0, 20).forEach(function (n) {
            if (!n || typeof n !== 'object') return;
            var id = String(n.id || '').slice(0, 40);
            if (!/^[A-Za-z0-9_-]{3,40}$/.test(id)) return;
            var dur = Math.round(Number(n.dur));
            out.push({
                id: id,
                dur: isFinite(dur) && dur > 0 ? Math.min(60, dur) : 1,
                at: String(n.at || '').slice(0, 24),
                d: String(n.d || '').slice(0, 24)
            });
        });
        return out;
    }

    function normEntry(raw) {
        if (typeof raw === 'string') {
            var s = raw.replace(/\s+/g, ' ').trim();
            return s && s.length <= 80 ? makeEntry(s) : null;
        }
        if (raw && typeof raw === 'object') {
            var name = String(raw.name || raw.n || '').replace(/\s+/g, ' ').trim();
            if (!name || name.length > 80) return null;
            return makeEntry(name, { note: raw.note, done: raw.done === true || raw.delivered === true, added: raw.added || raw.date, kind: raw.kind });
        }
        return null;
    }

    function cleanEntries(list) {
        var seen = {};
        var out = [];
        (Array.isArray(list) ? list : []).forEach(function (raw) {
            var e = normEntry(raw);
            if (!e) return;
            var key = squash(e.n);
            if (!key || seen[key]) return;
            seen[key] = true;
            out.push(e);
        });
        return out;
    }

    function cleanShip(list) {
        return cleanEntries(list).map(function (e) {
            if (e.kind !== 'ship' && e.kind !== 'return') e.kind = 'ship';
            return e;
        });
    }

    function cleanLog(raw) {
        if (!Array.isArray(raw)) return [];
        var out = [];
        raw.slice(0, 200).forEach(function (e) {
            if (!e || typeof e !== 'object') return;
            var t = Math.round(Number(e.t));
            if (!isFinite(t) || t <= 0) return;
            out.push({
                t: t, a: String(e.a || '').slice(0, 12), n: String(e.n || '').slice(0, 60),
                c: e.c == null ? null : Math.round(Number(e.c)), to: e.to == null ? null : Math.round(Number(e.to)),
                d: String(e.d || '').slice(0, 24)
            });
        });
        return out;
    }

    function cleanLimit(value) {
        var n = Math.round(Number(value));
        return isFinite(n) && n > 0 && n <= 999 ? n : 0;
    }

    function entryName(entry) {
        if (typeof entry === 'string') return entry;
        return entry && entry.n ? entry.n : '';
    }

    function findEntry(index, name) {
        var list = state.slots[index] || [];
        for (var i = 0; i < list.length; i += 1) {
            if (entryName(list[i]) === name) return list[i];
        }
        return null;
    }

    function ageLabel(iso) {
        if (!iso) return '';
        var parts = String(iso).split('-');
        if (parts.length !== 3) return '';
        var then = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
        if (isNaN(then.getTime())) return '';
        var now = new Date();
        var days = Math.round((new Date(now.getFullYear(), now.getMonth(), now.getDate()) - then) / 86400000);
        if (days <= 0) return 'النهارده';
        if (days === 1) return 'امبارح';
        if (days === 2) return 'من يومين';
        if (days <= 10) return 'من ' + days + ' أيام';
        if (days < 30) return 'من ' + days + ' يوم';
        var months = Math.floor(days / 30);
        if (months === 1) return 'من شهر';
        if (months === 2) return 'من شهرين';
        if (months <= 10) return 'من ' + months + ' شهور';
        var years = Math.floor(months / 12);
        if (years <= 1) return 'من سنة';
        if (years === 2) return 'من سنتين';
        return 'من ' + years + ' سنين';
    }

    function countLabel(count) {
        if (count === 1) return 'اسم واحد';
        if (count === 2) return 'اسمين';
        if (count >= 3 && count <= 10) return count + ' أسماء';
        return count + ' اسم';
    }

    function esc(value) {
        return String(value).replace(/[&<>"']/g, function (c) {
            return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
        });
    }

    function totalNames() {
        var total = 0;
        for (var i = 0; i < state.count; i += 1) total += state.slots[i].length;
        return total;
    }

    function rowKey(index, name) { return index + '|' + name; }

    function keyParts(key) {
        var text = String(key);
        var cut = text.indexOf('|');
        return { index: parseInt(text.slice(0, cut), 10), name: text.slice(cut + 1) };
    }

    function listAt(index) {
        if (index < 0) return state.ship || (state.ship = []);
        return state.slots[index] || [];
    }

    function entryAt(index, name) {
        var list = listAt(index);
        for (var i = 0; i < list.length; i += 1) {
            if (entryName(list[i]) === name) return list[i];
        }
        return null;
    }

    function dropEntry(index, name) {
        var list = listAt(index).filter(function (item) { return entryName(item) !== name; });
        if (index < 0) state.ship = list;
        else state.slots[index] = list;
    }

    function sameName(a, b) { return squash(a) === squash(b); }

    function noticeHtml() {
        return '<p class="notice' + (ui.bad ? ' is-bad' : '') + '" role="status">' + esc(ui.notice) + '</p>';
    }

    function matches() {
        var needle = squash(ui.query);
        if (!needle) return [];
        var out = [];
        for (var i = 0; i < state.count; i += 1) {
            state.slots[i].forEach(function (entry) {
                var name = entryName(entry);
                if (squash(name).indexOf(needle) !== -1 || (entry.note && squash(entry.note).indexOf(needle) !== -1)) {
                    out.push({ name: name, entry: entry, index: i });
                }
            });
        }
        (state.ship || []).forEach(function (entry) {
            var name = entryName(entry);
            if (squash(name).indexOf(needle) !== -1 || (entry.note && squash(entry.note).indexOf(needle) !== -1)) {
                out.push({ name: name, entry: entry, index: -1 });
            }
        });
        out.sort(function (a, b) {
            var as = squash(a.name).indexOf(needle) === 0 ? 0 : 1;
            var bs = squash(b.name).indexOf(needle) === 0 ? 0 : 1;
            if (as !== bs) return as - bs;
            return a.name.localeCompare(b.name, 'ar');
        });
        return out;
    }

    function placeLabel(index) {
        return index < 0 ? 'الشحن والمرتجعات' : 'كونتينر ' + numAt(index);
    }

    function kindLabel(entry) {
        return entry && entry.kind === 'return' ? 'مرتجع' : 'شحن';
    }

    function moveButtons(index, name) {
        var buttons = '';
        for (var i = 0; i < state.count; i += 1) {
            if (i === index) continue;
            buttons += '<button type="button" class="movebtn" data-act="move" data-from="' + index + '" data-to="' + i +
                '" data-name="' + esc(name) + '">' + numAt(i) + '</button>';
        }
        return buttons;
    }

    function fmtDur(secs) {
        var s = Math.max(0, Math.round(secs));
        var m = Math.floor(s / 60);
        var r = s % 60;
        return m + ':' + (r < 10 ? '0' + r : r);
    }

    function voicePanelHtml(entry) {
        var notes = entry.notes || [];
        var html = '<div class="voicebox">';
        if (ui.rec) {
            html += '<div class="reclive"><span class="recdot"></span>' +
                '<span class="rectime" id="rectime">' + fmtDur(ui.recSecs) + '</span>' +
                '<span class="wave"><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i></span>' +
                '<button type="button" class="btn btn-ghost recancel" data-act="rec-cancel">إلغاء</button></div>' +
                '<p class="hint">سيب صباعك يبعت التسجيل. أقصى طول ' + VoiceNotes.maxSeconds + ' ثانية.</p>';
        } else {
            html += '<div class="recrow">' +
                '<button type="button" class="micbtn recbtn" data-act="rec-start" aria-label="سجّل ملاحظة صوتية">' + MIC_SVG + '</button>' +
                '<span class="rechint">' + (VoiceNotes.supported() ? 'اضغط وفضل ضاغط تسجل، وسيب صباعك تبعتها' : 'التسجيل مش متاح على الجهاز ده') + '</span>' +
                '</div>';
        }
        if (notes.length) {
            html += '<div class="notelist">' + notes.map(function (n) {
                return '<div class="noterow"><button type="button" class="playbtn" data-act="note-play" data-id="' + esc(n.id) + '" aria-label="شغّل التسجيل">' +
                    (VoiceNotes.playingId() === n.id ? '\u23F8' : '\u25B6') + '</button>' +
                    '<span class="notedur">' + fmtDur(n.dur) + '</span>' +
                    '<span class="notemeta">' + (n.d ? esc(n.d) : '') + '</span>' +
                    '<button type="button" class="delbtn" data-act="note-del" data-id="' + esc(n.id) + '" aria-label="امسح التسجيل">\u00d7</button></div>';
            }).join('') + '</div>';
        }
        return html + '</div>';
    }

    function actionsHtml(index, entry) {
        var name = entryName(entry);
        var key = rowKey(index, name);
        var editing = ui.panel === 'edit' && ui.panelKey === key;
        var noting = ui.panel === 'note' && ui.panelKey === key;
        var html = '<div class="actions"><div class="actionrow">' +
            '<button type="button" class="btn btn-soft' + (entry.done ? ' is-on' : '') + '" data-act="toggle-done" data-key="' + esc(key) + '">' +
            (entry.done ? 'رجّعها زي الأول' : 'اتسلمت') + '</button>' +
            '<button type="button" class="btn btn-soft" data-act="edit-open" data-key="' + esc(key) + '">تعديل الاسم</button>' +
            '<button type="button" class="btn btn-soft" data-act="note-open" data-key="' + esc(key) + '">ملاحظة</button>' +
            '</div>';
        if (editing) {
            html += '<div class="panel"><label class="pastelabel" for="edit-name">الاسم</label>' +
                '<input id="edit-name" class="select select-text" type="text" dir="auto" autocomplete="off" spellcheck="false" value="' + esc(ui.editText) + '">' +
                '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="edit-save">احفظ الاسم</button>' +
                '<button type="button" class="btn btn-ghost" data-act="panel-cancel">إلغاء</button></div></div>';
        }
        if (noting) {
            html += '<div class="panel"><label class="pastelabel" for="note-text">ملاحظة على الاسم</label>' +
                '<input id="note-text" class="select select-text" type="text" dir="auto" autocomplete="off" placeholder="دفعت مقدم، محجوز، هتيجي بكرة…" value="' + esc(ui.noteText) + '">' +
                '<div class="chips">' +
                ['دفعت مقدم', 'محجوز', 'متبقي عليها'].map(function (c) {
                    return '<button type="button" class="chipbtn" data-act="note-chip" data-chip="' + esc(c) + '">' + esc(c) + '</button>';
                }).join('') + '</div>' +
                '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="note-save">احفظ الملاحظة</button>' +
                '<button type="button" class="btn btn-ghost" data-act="panel-cancel">إلغاء</button></div>' +
                voicePanelHtml(entry) + '</div>';
        }
        if (index < 0) {
            html += '<p class="actions-label">النوع</p><div class="actionrow">' +
                '<button type="button" class="btn btn-soft' + (entry.kind !== 'return' ? ' is-on' : '') + '" data-act="set-kind" data-kind="ship" data-key="' + esc(key) + '">شحن</button>' +
                '<button type="button" class="btn btn-soft' + (entry.kind === 'return' ? ' is-on' : '') + '" data-act="set-kind" data-kind="return" data-key="' + esc(key) + '">مرتجع</button>' +
                '</div>';
        } else {
            html += '<p class="actions-label">تحويل لكونتينر</p><div class="movegrid">' + moveButtons(index, name) + '</div>';
        }
        html += '<div class="actionrow">' +
            '<button type="button" class="btn btn-danger" data-act="del" data-from="' + index + '" data-name="' + esc(name) + '">حذف الاسم</button>' +
            '<button type="button" class="btn btn-ghost" data-act="cancel">إغلاق</button></div></div>';
        return html;
    }

    function voiceResult(text) {
        ui.listening = false;
        var clean = String(text == null ? '' : text).replace(/\s+/g, ' ').trim();
        if (!clean) { voiceFail(''); return; }
        ui.query = clean;
        ui.notice = '';
        ui.bad = false;
        paint();
    }

    function voiceFail(message) {
        ui.listening = false;
        if (message) { ui.notice = message; ui.bad = true; }
        paint();
    }

    function startVoice() {
        ui.notice = '';
        ui.bad = false;
        if (window.AndroidVoice && typeof window.AndroidVoice.startVoiceSearch === 'function') {
            ui.listening = true;
            ui.notice = 'بسمعك… اتكلم دلوقتي.';
            paint();
            try {
                window.AndroidVoice.startVoiceSearch();
            } catch (e) {
                voiceFail('مش قادر أفتح المايك.');
            }
            return;
        }
        var Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
        if (!Recognition) {
            ui.notice = 'البحث بالصوت مش متاح على الجهاز ده. اكتب الاسم في الخانة.';
            ui.bad = true;
            paint();
            return;
        }
        try {
            var rec = new Recognition();
            rec.lang = 'ar-EG';
            rec.interimResults = false;
            rec.maxAlternatives = 1;
            ui.listening = true;
            ui.notice = 'بسمعك… اتكلم دلوقتي.';
            paint();
            rec.onresult = function (event) {
                voiceResult(event.results[0][0].transcript);
            };
            rec.onerror = function () { voiceFail('مش سمعت الاسم. جرّب تاني.'); };
            rec.onend = function () { if (ui.listening) voiceFail(''); };
            rec.start();
        } catch (e) {
            voiceFail('مش قادر أفتح المايك.');
        }
    }

    window.__voiceResult = voiceResult;
    window.__voiceError = voiceFail;

    function daysSince(iso) {
        if (!iso) return 0;
        var then = new Date(iso);
        if (isNaN(then.getTime())) return 0;
        var now = new Date();
        var a = new Date(now.getFullYear(), now.getMonth(), now.getDate());
        var b = new Date(then.getFullYear(), then.getMonth(), then.getDate());
        return Math.max(0, Math.round((a - b) / 86400000));
    }

    function isStale(entry) {
        return prefs.staleDays > 0 && daysSince(entry.added) >= prefs.staleDays;
    }

    function sortLabel() {
        return prefs.sort === 'new' ? 'الأحدث' : (prefs.sort === 'old' ? 'الأقدم' : 'أبجدي');
    }

    function sortEntries(list) {
        var out = list.slice();
        if (prefs.sort === 'new') {
            out.sort(function (a, b) { return String(b.added || '').localeCompare(String(a.added || '')) || entryName(a).localeCompare(entryName(b), 'ar'); });
        } else if (prefs.sort === 'old') {
            out.sort(function (a, b) { return String(a.added || '').localeCompare(String(b.added || '')) || entryName(a).localeCompare(entryName(b), 'ar'); });
        } else {
            out.sort(function (a, b) { return entryName(a).localeCompare(entryName(b), 'ar'); });
        }
        return out;
    }

    function keepEntry(entry, filter) {
        if (filter === 'done') return !!entry.done;
        if (filter === 'open') return !entry.done;
        if (filter === 'old') return isStale(entry);
        return true;
    }

    function filterChipsHtml(act, current) {
        var opts = [['all', 'الكل'], ['open', 'لسه'], ['done', 'اتسلم']];
        if (prefs.staleDays > 0) opts.push(['old', 'قديم']);
        return '<div class="filters">' + opts.map(function (o) {
            return '<button type="button" class="filterbtn' + (current === o[0] ? ' is-on' : '') +
                '" data-act="' + act + '" data-filter="' + o[0] + '">' + o[1] + '</button>';
        }).join('') + '</div>';
    }

    function allNames() {
        var seen = {};
        var out = [];
        for (var i = 0; i < state.count; i += 1) {
            state.slots[i].forEach(function (e) {
                var n = entryName(e), k = squash(n);
                if (k && !seen[k]) { seen[k] = true; out.push(n); }
            });
        }
        (state.ship || []).forEach(function (e) {
            var n = entryName(e), k = squash(n);
            if (k && !seen[k]) { seen[k] = true; out.push(n); }
        });
        out.sort(function (a, b) { return a.localeCompare(b, 'ar'); });
        return out;
    }

    function suggestHtml(act, text, limit) {
        var needle = squash(text);
        if (!needle) return '';
        var hits = [];
        var names = allNames();
        for (var i = 0; i < names.length && hits.length < (limit || 5); i += 1) {
            var k = squash(names[i]);
            if (k === needle || k.indexOf(needle) === -1) continue;
            hits.push(names[i]);
        }
        if (hits.length === 0) return '';
        return '<div class="suggs">' + hits.map(function (n) {
            return '<button type="button" class="sugg" data-act="' + act + '" data-name="' + esc(n) + '">' + esc(n) + '</button>';
        }).join('') + '</div>';
    }

    function actionLabel(a) {
        var map = {
            add: 'إضافة اسم', import: 'استيراد قايمة', edit: 'تعديل اسم', note: 'ملاحظة', done: 'اتسلمت',
            undo: 'رجّعها زي الأول', del: 'حذف اسم', move: 'نقل اسم', num: 'تغيير رقم كونتينر',
            cdel: 'حذف كونتينر', mdel: 'حذف جماعي', mmove: 'نقل جماعي', ddone: 'حذف اللي اتسلم',
            voice: 'تسجيل صوتي', 'voice-local': 'تسجيل صوتي (على التليفون)', 'note-del': 'حذف ملاحظة'
        };
        return map[a] || a;
    }

    function whenLabel(ms) {
        var d = new Date(ms);
        if (isNaN(d.getTime())) return '';
        var hh = String(d.getHours());
        var mm = String(d.getMinutes());
        if (hh.length < 2) hh = '0' + hh;
        if (mm.length < 2) mm = '0' + mm;
        var days = daysSince(d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2));
        var day = days === 0 ? 'النهارده' : (days === 1 ? 'امبارح' : d.getDate() + '/' + (d.getMonth() + 1));
        return day + ' · ' + hh + ':' + mm;
    }

    function avTone(name) {
        var sum = 0;
        for (var i = 0; i < name.length; i += 1) sum += name.charCodeAt(i);
        return sum % 4;
    }

    function sheetHtml() {
        var chips = '';
        for (var i = 0; i < state.count; i += 1) {
            chips += '<button type="button" class="numchip' + (i === ui.sheetNum ? ' is-on' : '') +
                '" data-act="fab-num" data-index="' + i + '">' + numAt(i) + '</button>';
        }
        var pending = parseNames(ui.sheetText).length;
        return '<div class="sheetwrap" data-act="fab-close"><div class="sheet" data-act="sheet-hold">' +
            '<span class="sheetbar"></span>' +
            '<p class="sheettitle">أضف أسماء في كونتينر ' + numAt(ui.sheetNum) + '</p>' +
            '<p class="sheethint">اختار الكونتينر، وبعدين الصق الأسماء سطر سطر.</p>' +
            '<div class="numchips sheetnums">' + chips + '</div>' +
            '<textarea id="fab-text" class="paste" dir="auto" placeholder="محمد خالد&#10;منى سعيد">' + esc(ui.sheetText) + '</textarea>' +
            '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="fab-add"' +
            (pending === 0 ? ' disabled' : '') + '>' +
            (pending === 0 ? 'أضف الأسماء' : 'أضف ' + countLabel(pending)) + '</button>' +
            '<button type="button" class="btn btn-ghost" data-act="fab-close">إلغاء</button></div></div></div>';
    }

    function rowHtml(index, entry, showChip) {
        var name = entryName(entry);
        var key = rowKey(index, name);
        var open = ui.openKey === key;
        var bits = [];
        if (entry.note) bits.push('<span class="note">' + esc(entry.note) + '</span>');
        var age = ageLabel(entry.added);
        if (age) bits.push('<span class="age">' + age + '</span>');
        var chips = '';
        if (index < 0) {
            if (showChip) chips = '<span class="chip chip-ship">' + placeLabel(-1) + '</span>';
        } else if (showChip) {
            chips = '<span class="chip">كونتينر ' + numAt(index) + '</span>';
        } else {
            chips = '<span class="edit">خيارات</span>';
        }
        var html = '<div class="item"><button type="button" class="row" data-act="toggle" data-key="' + esc(key) +
            '" aria-expanded="' + (open ? 'true' : 'false') + '">' +
            '<span class="av t' + avTone(name) + '">' + esc(name.slice(0, 1)) + '</span>' +
            '<span class="rowmain"><span class="nameline"><span class="name">' + esc(name) + '</span>' +
            (index < 0 ? '<span class="tag ' + (entry.kind === 'return' ? 'tag-return' : 'tag-ship') + '">' + kindLabel(entry) + '</span>' : '') +
            (entry.done ? '<span class="badge">اتسلمت</span>' : '') +
            (isStale(entry) ? '<span class="badge badge-old">قديم ' + daysSince(entry.added) + ' يوم</span>' : '') + '</span>' +
            (bits.length ? '<span class="meta">' + bits.join('<span class="dot">·</span>') + '</span>' : '') +
            '</span><span class="trail">' + chips + '</span></button>';
        if (open) html += actionsHtml(index, entry);
        return html + '</div>';
    }

    function dupesHtml(found) {
        var byName = {};
        var order = [];
        found.forEach(function (m) {
            var k = squash(m.name);
            if (!byName[k]) { byName[k] = { name: m.name, places: [] }; order.push(k); }
            var label = placeLabel(m.index);
            if (byName[k].places.indexOf(label) === -1) byName[k].places.push(label);
        });
        var dups = [];
        order.forEach(function (k) { if (byName[k].places.length > 1) dups.push(byName[k]); });
        if (dups.length === 0) return '';
        var head = dups.length === 1 ? 'الاسم ده موجود في أكتر من كونتينر' : dups.length + ' أسماء موجودين في أكتر من كونتينر';
        var rows = dups.slice(0, 4).map(function (d) {
            return '<p class="dupes-row">' + esc(d.name) + ' — ' + esc(d.places.join(' و ')) + '</p>';
        }).join('');
        return '<div class="dupes" role="alert"><p class="dupes-title">' + head + '</p>' + rows +
            '<p class="dupes-hint">بص في الاتنين قبل ما تروح.</p></div>';
    }

    function emptyHtml(title, hint, action) {
        return '<div class="empty"><img class="empty-mark" src="brand-mono.png" alt="">' +
            '<p class="empty-title">' + esc(title) + '</p>' +
            '<p class="empty-hint">' + esc(hint) + '</p>' + (action || '') + '</div>';
    }

    function resultsHtml() {
        if (ui.query.trim() === '') {
            if (totalNames() === 0) {
                return emptyHtml('لسه مفيش أسماء',
                    'ابدأ بالكونتينرات: افتح كونتينر والصق أسماء الزباين اللي جواه مرة واحدة. بعدها اكتب أي جزء من الاسم هنا وهيظهرلك على طول.',
                    '<a class="btn btn-primary" href="#/containers">افتح الكونتينرات</a>');
            }
            return emptyHtml('دوّر على زبونة',
                'اكتب حرفين أو تلاتة من أي مكان في الاسم، أو دوس المايك وقول الاسم.',
                '');
        }
        var all = matches();
        var found = all.filter(function (m) { return keepEntry(m.entry, ui.filter); });
        if (all.length > 0 && found.length === 0) {
            return filterChipsHtml('s-filter', ui.filter) +
                emptyHtml('مفيش نتايج في التصفية دي', 'فيه ' + all.length + ' نتيجة، بس مش مطابقة للتصفية المختارة. دوس «الكل».', '');
        }
        if (found.length === 0) {
            return emptyHtml('مفيش نتايج', 'مفيش زبونة بالاسم ده. جرّب جزء أصغر من الاسم، أو بص في الكونتينرات.', '');
        }
        var label = found.length === 1 ? 'زبونة واحدة' : found.length + ' نتيجة';
        var rows = found.slice(0, 40).map(function (m) { return rowHtml(m.index, m.entry, true); }).join('');
        return filterChipsHtml('s-filter', ui.filter) +
            '<div class="group"><p class="group-label">' + label + '</p>' + dupesHtml(found) + '<div class="list">' + rows + '</div>' +
            (found.length > 40 ? '<p class="hint">فيه نتايج أكتر، كمّل حروف الاسم.</p>' : '') + '</div>';
    }

    var MIC_SVG = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" ' +
        'stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2.5" width="6" height="11" rx="3"/>' +
        '<path d="M5 11a7 7 0 0 0 14 0"/><path d="M12 18v3"/></svg>';

    function statsHtml() {
        return '<div class="stats">' +
            '<div class="stat"><span class="stat-n">' + totalNames() + '</span><span class="stat-l">اسم في المتجر</span></div>' +
            '<div class="stat"><span class="stat-n">' + state.count + '</span><span class="stat-l">كونتينر</span></div>' +
            '</div>';
    }

    function searchHtml() {
        return '<div class="searchrow"><div class="searchwrap">' +
            '<svg class="searchicon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">' +
            '<circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>' +
            '<input class="search" id="q" type="search" autocomplete="off" spellcheck="false" aria-label="اسم الزبونة" placeholder="اسم الزبونة" value="' + esc(ui.query) + '">' +
            (ui.query ? '<button type="button" class="clear" data-act="clear" aria-label="امسح البحث">\u00d7</button>' : '') +
            '</div>' +
            '<button type="button" class="micbtn' + (ui.listening ? ' is-listening' : '') +
            '" data-act="voice" aria-label="بحث بالصوت" aria-pressed="' + (ui.listening ? 'true' : 'false') + '">' +
            MIC_SVG + '</button></div>' +
            statsHtml() +
            syncLineHtml() +
            '<div id="suggs">' + suggestHtml('sugg', ui.query, 6) + '</div>' +
            (ui.query ? '' : quickHtml()) +
            (ui.query ? '' : recentHtml()) +
            (ui.notice ? noticeHtml() : '') +
            codeNoticeHtml() +
            '<div id="results"></div>';
    }

    function syncLineText() {
        var st = (window.StoreSync && StoreSync.state) ? StoreSync.state() : null;
        if (!st) return '';
        if (st.status === 'syncing') return 'بيزامن دلوقتي…';
        if (st.status === 'offline') return 'مفيش نت دلوقتي — الشغل محفوظ على التليفون.';
        if (st.status === 'error') return 'المزامنة وقفت: ' + (st.error || 'جرّب تاني');
        if (st.lastSync) return 'آخر مزامنة: ' + whenLabel(st.lastSync);
        return 'لسه ما اتعملتش مزامنة.';
    }

    function syncLineHtml() {
        var text = syncLineText();
        if (!text) return '';
        return '<p class="syncline" data-act="sync-now">' + esc(text) + '</p>';
    }

    function quickHtml() {
        return '<div class="quickrow">' +
            '<button type="button" class="chip quick" data-act="quick" data-go="#/containers">الكونتينرات</button>' +
            '<button type="button" class="chip quick" data-act="quick" data-go="#/import">استيراد أسماء</button>' +
            '<button type="button" class="chip quick" data-act="sync-now">زامن دلوقتي</button>' +
            '</div>';
    }

    function recentHtml() {
        var list = Array.isArray(prefs.recent) ? prefs.recent : [];
        if (!list.length) return '';
        var chips = list.map(function (q) {
            return '<button type="button" class="chip recent" data-act="recent" data-q="' + esc(q) + '">' + esc(q) + '</button>';
        }).join('');
        return '<div class="group"><p class="group-label">آخر اللي بحثت عنه</p><div class="recents">' + chips + '</div></div>';
    }

    function rememberQuery() {
        var q = String(ui.query || '').trim();
        if (q.length < 2) return;
        var list = Array.isArray(prefs.recent) ? prefs.recent.slice() : [];
        list = list.filter(function (x) { return x !== q; });
        list.unshift(q);
        prefs.recent = list.slice(0, 5);
        savePrefs();
    }

    /* ---------- local backup outside the app's private storage ---------- */
    function backupPayload() {
        return JSON.stringify({
            v: 1,
            savedAt: Date.now(),
            code: (window.StoreSync && StoreSync.code) ? StoreSync.code() : '',
            data: {
                count: state.count, slots: state.slots, numbers: state.numbers,
                limit: state.limit, ship: state.ship, log: state.log || []
            }
        });
    }

    function backupSave() {
        try {
            if (window.AndroidBackup && typeof window.AndroidBackup.save === 'function') {
                window.AndroidBackup.save(backupPayload());
            }
        } catch (e) {}
    }

    function restoreBackup() {
        try {
            if (localStorage.getItem(STORE_KEY)) return false;
            if (!(window.AndroidBackup && typeof window.AndroidBackup.load === 'function')) return false;
            var raw = window.AndroidBackup.load();
            if (!raw) return false;
            var parsed = JSON.parse(raw);
            var data = parsed && parsed.data && Array.isArray(parsed.data.slots) ? parsed.data : (parsed && Array.isArray(parsed.slots) ? parsed : null);
            if (!data) return false;
            state = normalizeState(data);
            localStorage.setItem(STORE_KEY, JSON.stringify({
                count: state.count, slots: state.slots, numbers: state.numbers,
                limit: state.limit, ship: state.ship, log: state.log || []
            }));
            if (parsed.code && window.StoreSync && typeof StoreSync.adopt === 'function') StoreSync.adopt(parsed.code);
            ui.notice = 'رجّعت الأسماء من النسخة الاحتياطية اللي على التليفون.';
            return true;
        } catch (e) { return false; }
    }

    function limitHtml() {
        var value = ui.limitDraft === null ? (state.limit > 0 ? String(state.limit) : '') : ui.limitDraft;
        var staleValue = ui.staleDraft === null ? (prefs.staleDays > 0 ? String(prefs.staleDays) : '') : ui.staleDraft;
        return '<div class="group"><p class="group-label">تنبيهات</p>' +
            '<p class="hint">لو الاسم قعد في الكونتينر أكتر من عدد الأيام اللي تكتبه، هيظهر عليه «قديم» وتلاقيه في تصفية «قديم». سيبه فاضي لو مش عايز التنبيه.</p>' +
            '<div class="limitrow"><input id="stale-input" class="select select-text limitinput" type="number" inputmode="numeric" min="1" max="365" placeholder="مثلاً 30" value="' + esc(staleValue) + '">' +
            '<button type="button" class="btn" data-act="stale-save">احفظ الأيام</button></div>' +
            '<p class="hint">' + (prefs.staleDays > 0 ? 'تنبيه المدة شغال عند ' + prefs.staleDays + ' يوم.' : 'تنبيه المدة مقفول دلوقتي.') + '</p>' +
            '<p class="hint">لو عدد أسماء كونتينر عدّى الرقم اللي تكتبه هنا، هيظهر عليه «عدّى الحد». سيبه فاضي لو مش عايز تنبيه.</p>' +
            '<div class="limitrow"><input id="limit-input" class="select select-text limitinput" type="number" inputmode="numeric" min="1" max="999" placeholder="مثلاً 20" value="' + esc(value) + '">' +
            '<button type="button" class="btn" data-act="limit-save">احفظ</button></div>' +
            '<p class="hint">' + (state.limit > 0 ? 'التنبيه شغال عند ' + state.limit + ' اسم.' : 'التنبيه مقفول دلوقتي.') + '</p>' +
            '</div>';
    }

    function numberPanelHtml(mode, index) {
        var editing = mode === 'edit';
        var current = editing ? numAt(index) : 0;
        var check = numberCheck(ui.numValue, editing ? index : -1);
        var chips = freeNumbers(6, editing ? index : -1);
        var typed = digitsOnly(ui.numValue);
        var chipHtml = chips.map(function (n) {
            return '<button type="button" class="numchip' + (String(n) === typed ? ' is-on' : '') +
                '" data-act="num-pick" data-num="' + n + '">' + n + '</button>';
        }).join('');
        var label = !check.ok
            ? (editing ? 'احفظ الرقم' : 'أضف الكونتينر')
            : (editing ? 'خلّي الرقم ' + check.num : 'أضف كونتينر ' + check.num);
        return '<div class="numcard">' +
            '<p class="numtitle">' + (editing ? 'غيّر رقم كونتينر ' + current : 'رقم الكونتينر الجديد') + '</p>' +
            '<p class="numhint">' + (editing
                ? 'الأسماء اللي جوه الكونتينر هتفضل معاه زي ما هي، والأرقام بتترتب لوحدها.'
                : 'اختار من الأرقام الفاضية، أو اكتب الرقم اللي على الكونتينر. مفيش رقمين بنفس الرقم.') + '</p>' +
            '<input id="num-input" class="numinput" type="text" inputmode="numeric" maxlength="3" dir="ltr" autocomplete="off" spellcheck="false" value="' + esc(typed) + '">' +
            (chipHtml ? '<p class="numchips-label">أرقام فاضية</p><div class="numchips">' + chipHtml + '</div>' : '') +
            '<p class="numstate is-' + check.tone + '">' + esc(check.text) + '</p>' +
            '<div class="actionrow">' +
            '<button type="button" class="btn btn-primary" data-act="' + (editing ? 'num-save-edit' : 'num-add') + '"' +
            (check.ok ? '' : ' disabled') + '>' + esc(label) + '</button>' +
            '<button type="button" class="btn btn-ghost" data-act="num-cancel">إلغاء</button>' +
            '</div></div>';
    }

    function focusNumberBox() {
        var box = document.getElementById('num-input');
        if (box) {
            box.focus();
            try { box.select(); } catch (e) {}
        }
        var card = document.querySelector('.numcard');
        if (card && card.scrollIntoView) card.scrollIntoView({ block: 'center' });
    }

    // Updates the open number panel in place so typing never loses the cursor.
    function refreshNumberPanel() {
        var editing = ui.numMode === 'edit';
        var check = numberCheck(ui.numValue, editing ? ui.numIndex : -1);
        var stateEl = document.querySelector('.numstate');
        if (stateEl) {
            stateEl.className = 'numstate is-' + check.tone;
            stateEl.textContent = check.text;
        }
        var btn = document.querySelector('[data-act="' + (editing ? 'num-save-edit' : 'num-add') + '"]');
        if (btn) {
            btn.disabled = !check.ok;
            btn.textContent = !check.ok
                ? (editing ? 'احفظ الرقم' : 'أضف الكونتينر')
                : (editing ? 'خلّي الرقم ' + check.num : 'أضف كونتينر ' + check.num);
        }
        var typed = digitsOnly(ui.numValue);
        var chips = document.querySelectorAll('.numchip');
        for (var i = 0; i < chips.length; i += 1) {
            chips[i].classList.toggle('is-on', chips[i].getAttribute('data-num') === typed);
        }
    }

    function containersHtml() {
        var cards = '';
        var over = 0;
        for (var i = 0; i < state.count; i += 1) {
            var n = state.slots[i].length;
            var isOver = state.limit > 0 && n > state.limit;
            if (isOver) over += 1;
            cards += '<a class="ccard' + (isOver ? ' is-over' : '') + '" href="#/c/' + numAt(i) + '">' +
                '<span class="av av-num ccard-num">' + numAt(i) + '</span>' +
                '<span class="rowmain"><span class="nameline"><span class="name">كونتينر ' + numAt(i) + '</span>' +
                (isOver ? '<span class="ccard-warn badge badge-old">عدّى الحد</span>' : '') + '</span>' +
                '<span class="ccard-count">' + (n === 0 ? 'فاضي' : countLabel(n)) + '</span></span>' +
                '<span class="trail"><span class="chev">\u203A</span></span></a>';
        }
        var html = (ui.notice ? noticeHtml() : '') +
            '<div class="group"><p class="group-label">' + state.count + ' كونتينر' +
            (over > 0 ? ' · ' + over + ' عدّوا الحد' : '') + '</p><div class="grid">' + cards + '</div>';
        if (state.count < SLOT_COUNT) {
            html += (ui.numMode === 'new')
                ? numberPanelHtml('new', -1)
                : '<button type="button" class="btn btn-ghost" data-act="num-open-new">+ كونتينر جديد</button>';
        }
        var ship = state.ship || [];
        var shipShip = 0;
        var shipReturn = 0;
        ship.forEach(function (e) { if (e.kind === 'return') shipReturn += 1; else shipShip += 1; });
        html += '<a class="ccard ccard-wide" href="#/ship"><span class="av av-ship">\u21C4</span>' +
            '<span class="rowmain"><span class="nameline"><span class="ccard-shiptitle">الشحن والمرتجعات</span></span>' +
            '<span class="ccard-count">' + (ship.length === 0 ? 'فاضي' : shipShip + ' شحن · ' + shipReturn + ' مرتجع') + '</span></span>' +
            '<span class="trail"><span class="chev">\u203A</span></span></a>';
        return html + '</div>' + limitHtml() + backupHtml();
    }

    function selectRowHtml(entry) {
        var name = entryName(entry);
        var on = !!ui.selected[name];
        return '<button type="button" class="item srow' + (on ? ' is-on' : '') + '" data-act="sel-toggle" data-name="' + esc(name) + '">' +
            '<span class="selbox' + (on ? ' is-on' : '') + '" aria-hidden="true">' + (on ? '\u2713' : '') + '</span>' +
            '<span class="av t' + avTone(name) + '">' + esc(name.slice(0, 1)) + '</span>' +
            '<span class="rowmain"><span class="nameline"><span class="name">' + esc(name) + '</span>' +
            (entry.done ? '<span class="badge">اتسلمت</span>' : '') +
            (isStale(entry) ? '<span class="badge badge-old">' + daysSince(entry.added) + ' يوم</span>' : '') + '</span>' +
            (entry.note ? '<span class="meta"><span class="note">' + esc(entry.note) + '</span></span>' : '') +
            '</span></button>';
    }

    function containerHtml(index) {
        var all = sortEntries(state.slots[index]);
        var entries = all.filter(function (e) { return keepEntry(e, ui.cfilter); });
        var delivered = all.filter(function (e) { return e.done; }).length;
        var stale = all.filter(isStale).length;
        var pending = parseNames(ui.draft).length;
        var over = state.limit > 0 && all.length > state.limit;
        var editing = ui.numMode === 'edit' && ui.numIndex === index;
        var selecting = ui.selectMode === index;
        var html = '<div class="chead"><a class="back" href="#/containers" aria-label="كل الكونتينرات">كل الكونتينرات</a>' +
            '<h2 class="ctitle">كونتينر ' + numAt(index) + '</h2>' +
            '<span class="ccount">' + (all.length === 0 ? 'فاضي' : countLabel(all.length)) + '</span>' +
            (editing || selecting ? '' : '<button type="button" class="numedit" data-act="num-open-edit" data-index="' + index + '">تعديل الرقم</button>') +
            '</div>' +
            (ui.notice ? noticeHtml() : '') +
            (over ? '<p class="notice is-bad">الكونتينر ده عدّى الحد (' + state.limit + ' اسم).</p>' : '') +
            (stale > 0 ? '<p class="notice is-bad">' + countLabel(stale) + ' قاعدين في الكونتينر أكتر من ' + prefs.staleDays + ' يوم.</p>' : '') +
            (editing ? numberPanelHtml('edit', index) : '');

        if (selecting) {
            var selCount = Object.keys(ui.selected).length;
            html += '<div class="selbar"><p class="selcount">' + (selCount === 0 ? 'دوس على الأسماء اللي عايزها' : countLabel(selCount) + ' مختارين') + '</p>' +
                '<div class="actionrow">' +
                '<button type="button" class="btn btn-primary" data-act="sel-move"' + (selCount === 0 ? ' disabled' : '') + '>نقل لكونتينر</button>' +
                '<button type="button" class="btn btn-danger-solid" data-act="sel-del"' + (selCount === 0 ? ' disabled' : '') + '>حذف</button>' +
                '<button type="button" class="btn btn-ghost" data-act="sel-cancel">إلغاء</button></div></div>';
            if (ui.confirm === 3) {
                html += '<div class="confirm"><p class="confirm-text">هتحذف ' + countLabel(selCount) + ' من كونتينر ' + numAt(index) + '؟</p>' +
                    '<div class="actionrow"><button type="button" class="btn btn-danger-solid" data-act="sel-del-yes">احذف ' + countLabel(selCount) + '</button>' +
                    '<button type="button" class="btn btn-ghost" data-act="sel-del-no">إلغاء</button></div></div>';
            }
            if (ui.moveOpen) {
                var opts = '';
                for (var mi = 0; mi < state.count; mi += 1) {
                    if (mi === index) continue;
                    opts += '<button type="button" class="numchip" data-act="sel-move-go" data-index="' + mi + '">' + numAt(mi) + '</button>';
                }
                html += '<div class="numcard"><p class="numtitle">ينقلهم فين؟</p>' +
                    '<div class="numchips">' + opts + '</div>' +
                    '<div class="actionrow"><button type="button" class="btn btn-ghost" data-act="sel-move-cancel">إلغاء</button></div></div>';
            }
            html += entries.length
                ? '<div class="list">' + entries.map(selectRowHtml).join('') + '</div>'
                : '<p class="hint">مفيش أسماء في التصفية دي.</p>';
            return html;
        }

        html += '<div class="toolbar">' +
            '<button type="button" class="btn btn-ghost" data-act="sel-start" data-index="' + index + '">تحديد أسماء</button>' +
            '<button type="button" class="btn btn-ghost" data-act="sort-cycle">ترتيب: ' + sortLabel() + '</button>' +
            '</div>' + filterChipsHtml('c-filter', ui.cfilter);
        html += '<div class="quickadd"><input id="quick-add" class="select select-text" type="text" dir="auto" autocomplete="off" spellcheck="false" placeholder="اسم واحد بسرعة" value="' +
            esc(ui.addText) + '">' +
            '<button type="button" class="btn btn-primary" data-act="quick-add"' +
            (pending === 0 ? ' disabled' : '') + '>أضف</button></div>' +
            suggestHtml('sugg-add', ui.addText, 4);
        if (ui.pasting) {
            html += '<div class="pastebox"><label class="pastelabel" for="paste">الصق الأسماء هنا</label>' +
                '<textarea id="paste" class="paste" dir="auto" placeholder="محمد خالد&#10;منى سعيد&#10;أحمد فتحي">' + esc(ui.draft) + '</textarea>' +
                '<p class="hint">كل اسم في سطر، أو مفصولين بفاصلة. الأسماء المتكررة مش هتتضاف مرتين.</p>' +
                '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="add-names"' +
                (pending === 0 ? ' disabled' : '') + '>' +
                (pending === 0 ? 'أضف الأسماء' : 'أضف ' + countLabel(pending)) + '</button>' +
                '<button type="button" class="btn btn-ghost" data-act="paste-cancel">إلغاء</button></div></div>';
        } else {
            html += '<button type="button" class="btn btn-ghost" data-act="paste-open">إضافة أسماء كتير مرة واحدة</button>';
        }
        if (entries.length === 0) {
            if (!ui.pasting) {
                html += all.length === 0
                    ? '<p class="hint">مفيش أسماء في الكونتينر ده لسه. اكتب اسم في الخانة فوق، أو الصق قايمة كاملة.</p>'
                    : '<p class="hint">مفيش أسماء مطابقة للتصفية دي. دوس «الكل».</p>';
            }
        } else {
            html += '<div class="list">' + entries.map(function (entry) { return rowHtml(index, entry, false); }).join('') + '</div>';
        }
        if (delivered > 0) {
            html += ui.confirmDone
                ? '<div class="confirm"><p class="confirm-text">هتحذف ' + countLabel(delivered) + ' اتسلموا من كونتينر ' + numAt(index) + '؟ الباقي مش هيتأثر.</p>' +
                '<div class="actionrow"><button type="button" class="btn btn-danger-solid" data-act="del-done-yes">احذف ' + countLabel(delivered) + '</button>' +
                '<button type="button" class="btn btn-ghost" data-act="del-done-no">إلغاء</button></div></div>'
                : '<div class="actionrow"><button type="button" class="btn btn-danger" data-act="del-done">احذف اللي اتسلم (' + delivered + ')</button></div>';
        }
        return html + deleteHtml(index);
    }

    function syncState() {
        return (window.StoreSync && window.StoreSync.state()) || { status: 'off', code: '', error: '', lastSync: 0, firstRun: false };
    }

    function codeNoticeHtml() {
        var s = syncState();
        if (!s.firstRun || !s.code) return '';
        return '<div class="codetip"><p class="codetip-title">كود المتجر بتاعك: <span class="code-inline" dir="ltr">' + esc(s.code) + '</span></p>' +
            '<p class="codetip-hint">احفظه. أي موبايل تاني يكتبه هيشوف نفس الأسماء. <a href="#/sync">المزامنة</a></p></div>';
    }

    function syncHtml() {
        var s = syncState();
        var code = s.code || '';
        var labels = {
            off: 'المزامنة لسه ما اشتغلتش.',
            syncing: 'بيزامن…',
            ok: 'متزامن مع السيرفر.',
            offline: 'أوفلاين — كل حاجة بتتخزن على التليفون وهتترفع أول ما النت يرجع.',
            error: 'فيه مشكلة في المزامنة.',
            nodb: 'خدمة المزامنة لسه مش متجهزة على السيرفر.'
        };
        var bad = s.status === 'error' || s.status === 'nodb';
        var html = '<div class="group"><p class="group-label">كود المتجر</p>' +
            '<div class="codebox"><span class="code" dir="ltr">' + esc(code) + '</span></div>' +
            '<p class="hint">الكود ده هو مفتاح البيانات. أي موبايل تاني يكتبه هيشوف نفس الأسماء، وأي تعديل من أي موبايل بيوصل للباقي.</p>' +
            '<div class="actionrow"><button type="button" class="btn" data-act="code-copy">انسخ الكود</button>' +
            (ui.confirmNewCode
                ? ''
                : '<button type="button" class="btn btn-ghost" data-act="code-new">اعمل كود جديد</button>') +
            '</div>';
        if (ui.confirmNewCode) {
            html += '<div class="confirm"><p class="confirm-text">لو عملت كود جديد، الموبايلات التانية اللي على الكود القديم مش هتشوف التعديلات الجديدة.</p>' +
                '<div class="actionrow"><button type="button" class="btn btn-danger-solid" data-act="code-new-yes">اعمل كود جديد</button>' +
                '<button type="button" class="btn btn-ghost" data-act="code-new-no">إلغاء</button></div></div>';
        }
        html += '</div>' +
            '<div class="group"><p class="group-label">اربط بموبايل تاني</p>' +
            '<p class="hint">اكتب كود المتجر اللي على الموبايل التاني، وهتلاقي نفس الأسماء هنا.</p>' +
            '<div class="quickadd"><input id="join-code" class="select select-text codeinput" type="text" dir="ltr" autocomplete="off" spellcheck="false" maxlength="6" placeholder="ABC123" value="' + esc(ui.joinCode || '') + '">' +
            '<button type="button" class="btn btn-primary" data-act="code-join">اربط</button></div></div>' +
            '<div class="group"><p class="group-label">الحالة</p>' +
            '<p class="notice' + (bad ? ' is-bad' : '') + '">' + esc(labels[s.status] || labels.off) + '</p>' +
            (s.error ? '<p class="hint">' + esc(s.error) + '</p>' : '') +
            (s.lastSync ? '<p class="hint">آخر مزامنة: ' + esc(timeAgo(s.lastSync)) + '</p>' : '') +
            '<button type="button" class="btn" data-act="sync-now">زامن دلوقتي</button></div>' +
            '<p class="hint">لو النت قطع، التطبيق بيفضل شغال عادي: كل حاجة بتتخزن على التليفون، وأول ما النت يرجع بتترفع لوحدها.</p>';
        return html;
    }

    function shipHtml() {
        var allShip = sortEntries(state.ship || []);
        var entries = allShip.filter(function (e) { return keepEntry(e, ui.cfilter); });
        var shipShip = 0;
        var shipReturn = 0;
        entries.forEach(function (e) { if (e.kind === 'return') shipReturn += 1; else shipShip += 1; });
        var pending = parseNames(ui.addText).length;
        var html = '<a class="back" href="#/containers">كل الكونتينرات</a>' +
            '<div class="chead"><h2 class="ctitle">الشحن والمرتجعات</h2>' +
            '<span class="ccount">' + (entries.length === 0 ? 'فاضي' : shipShip + ' شحن · ' + shipReturn + ' مرتجع') + '</span></div>' +
            (ui.notice ? noticeHtml() : '') +
            '<div class="toolbar"><button type="button" class="btn btn-ghost" data-act="sort-cycle">ترتيب: ' + sortLabel() + '</button></div>' +
            filterChipsHtml('c-filter', ui.cfilter) +
            '<div class="quickadd quickadd-ship">' +
            '<input id="quick-add" class="select select-text" type="text" dir="auto" autocomplete="off" spellcheck="false" placeholder="اسم واحد بسرعة" value="' + esc(ui.addText) + '">' +
            '<div class="actionrow">' +
            '<button type="button" class="btn btn-soft' + (ui.addKind === 'ship' ? ' is-on' : '') + '" data-act="add-kind" data-kind="ship">شحن</button>' +
            '<button type="button" class="btn btn-soft' + (ui.addKind === 'return' ? ' is-on' : '') + '" data-act="add-kind" data-kind="return">مرتجع</button>' +
            '<button type="button" class="btn btn-primary" data-act="quick-add"' + (pending === 0 ? ' disabled' : '') + '>أضف</button>' +
            '</div></div>';
        if (entries.length === 0) {
            html += '<p class="hint">' + (allShip.length === 0
                ? 'مفيش أسماء هنا لسه. اكتب الاسم، اختار شحن ولا مرتجع، ودوس أضف.'
                : 'مفيش أسماء مطابقة للتصفية دي. دوس «الكل».') + '</p>';
        } else {
            html += '<div class="list">' + entries.map(function (entry) { return rowHtml(-1, entry, false); }).join('') + '</div>';
        }
        return html;
    }

    function deleteHtml(index) {
        var n = state.slots[index].length;
        if (state.count <= 1) {
            return '<p class="hint">لازم يفضل كونتينر واحد على الأقل، فمش هينفع تحذف الكونتينر ده.</p>';
        }
        if (ui.confirm === 0) {
            return '<div class="actionrow"><button type="button" class="btn btn-danger" data-act="del-container">حذف الكونتينر</button></div>';
        }
        if (ui.confirm === 1) {
            return '<div class="confirm"><p class="confirm-text">هتحذف كونتينر ' + numAt(index) + '؟</p>' +
                '<div class="actionrow"><button type="button" class="btn btn-danger-solid" data-act="del-container-yes">احذف</button>' +
                '<button type="button" class="btn btn-ghost" data-act="del-container-no">إلغاء</button></div></div>';
        }
        return '<div class="confirm"><p class="confirm-text">كونتينر ' + numAt(index) + ' فيه ' + countLabel(n) +
            '. لو حذفت الكونتينر هيتشالوا معاه.</p>' +
            '<div class="actionrow"><button type="button" class="btn btn-danger-solid" data-act="del-container-yes">احذف الكونتينر و' +
            countLabel(n) + '</button>' +
            '<button type="button" class="btn btn-ghost" data-act="del-container-no">إلغاء</button></div></div>';
    }

    function deleteContainer(index) {
        var removed = state.slots[index].length;
        var number = numAt(index);
        state.slots.splice(index, 1);
        state.slots.push([]);
        state.numbers.splice(index, 1);
        state.count -= 1;
        ui.confirm = 0;
        ui.openKey = null;
        ui.pasting = false;
        ui.draft = '';
        saveState();
        logAdd('cdel', removed > 0 ? 'مع ' + countLabel(removed) : '', number);
        ui.notice = removed > 0
            ? 'اتحذف كونتينر ' + number + ' مع ' + countLabel(removed) + '.'
            : 'اتحذف كونتينر ' + number + '.';
        ui.pendingNotice = ui.notice;
        if (location.hash === '#/containers') paint();
        else location.hash = '#/containers';
    }

    function importTargetNumber() {
        if (ui.listTarget !== null && indexOfNumber(ui.listTarget) >= 0) return ui.listTarget;
        return state.numbers[0];
    }

    function importHtml() {
        var target = importTargetNumber();
        var options = '';
        for (var i = 0; i < state.count; i += 1) {
            var n = numAt(i);
            var c = state.slots[i].length;
            options += '<option value="' + n + '"' + (n === target ? ' selected' : '') + '>كونتينر ' + n +
                ' · ' + (c === 0 ? 'فاضي' : countLabel(c)) + '</option>';
        }
        var typed = parseNames(ui.listText).length;
        var pending = planImport(indexOfNumber(target), ui.listText).fresh.length;
        return '<div class="group"><p class="group-label">استيراد قايمة</p>' +
            (ui.notice ? noticeHtml() : '') +
            '<p class="hint">الصق القايمة هنا، كل اسم في سطر. اختار الكونتينر، ودوس استورد. الأسماء اللي موجودة قبل كده في نفس الكونتينر مش هتتكرر.</p>' +
            '<label class="pastelabel" for="import-names">الأسماء</label>' +
            '<textarea id="import-names" class="paste" dir="auto" placeholder="محمد خالد&#10;منى سعيد&#10;أحمد فتحي">' + esc(ui.listText) + '</textarea>' +
            '<label class="pastelabel" for="import-target">الكونتينر</label>' +
            '<select id="import-target" class="select">' + options + '</select>' +
            '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="do-import"' +
            (typed === 0 ? ' disabled' : '') + '>' +
            (pending === 0 ? 'استورد' : 'استورد ' + countLabel(pending)) + '</button></div>' +
            '</div>';
    }

    function planImport(index, text) {
        var seen = {};
        state.slots[index].forEach(function (item) { seen[squash(entryName(item))] = true; });
        var fresh = [];
        var skipped = 0;
        parseNames(text).forEach(function (name) {
            var key = squash(name);
            if (!key) return;
            if (seen[key]) { skipped += 1; return; }
            seen[key] = true;
            fresh.push(name);
        });
        return { fresh: fresh, skipped: skipped };
    }

    function importList(index, text) {
        var plan = planImport(index, text);
        if (plan.fresh.length > 0) {
            state.slots[index] = state.slots[index].concat(plan.fresh.map(function (name) { return makeEntry(name); }));
        }
        return { added: plan.fresh.length, skipped: plan.skipped };
    }

    function exportEntry(entry) {
        var meta = { name: entryName(entry) };
        var plain = true;
        if (entry.note) { meta.note = entry.note; plain = false; }
        if (entry.done) { meta.done = true; plain = false; }
        if (entry.kind === 'ship' || entry.kind === 'return') { meta.kind = entry.kind; plain = false; }
        if (entry.added) meta.added = entry.added;
        if (entry.notes && entry.notes.length) { meta.notes = cleanNotes(entry.notes); plain = false; }
        return plain && !entry.added ? meta.name : meta;
    }

    function backupObject() {
        var containers = [];
        var numbers = [];
        for (var i = 0; i < state.count; i += 1) {
            containers.push(state.slots[i].map(exportEntry));
            numbers.push(numAt(i));
        }
        return {
            app: 'container-finder',
            version: 3,
            numbers: numbers,
            containers: containers,
            ship: (state.ship || []).map(exportEntry),
            limit: state.limit || 0,
            log: state.log || []
        };
    }

    function backupText() { return JSON.stringify(backupObject(), null, 1); }

    function logHtml() {
        var log = state.log || [];
        var rows = log.slice(0, 100).map(function (e) {
            var where = '';
            if (e.a === 'move' || e.a === 'mmove') {
                where = (e.c != null ? 'من كونتينر ' + e.c : '') + (e.to != null ? ' إلى كونتينر ' + e.to : '');
            } else if (e.c != null) {
                where = 'كونتينر ' + e.c;
            }
            return '<div class="logrow"><div class="logmain"><span class="logact">' + esc(actionLabel(e.a)) + '</span>' +
                (e.n ? '<span class="lname">' + esc(e.n) + '</span>' : '') + '</div>' +
                '<div class="logmeta"><span>' + esc(where) + '</span>' +
                (where ? '<span class="dot">·</span>' : '') +
                '<span>' + esc(whenLabel(e.t)) + '</span><span class="dot">·</span><span>' + esc(e.d || '') + '</span></div></div>';
        }).join('');
        return '<div class="group"><p class="group-label">اسم الموبايل ده</p>' +
            '<p class="hint">الاسم ده بيظهر جنب كل عملية في السجل، عشان تعرف مين عملها من الموبايلات اللي على نفس الكود.</p>' +
            '<div class="quickadd"><input id="device-name" class="select select-text" type="text" dir="auto" maxlength="24" value="' + esc(prefs.device) + '">' +
            '<button type="button" class="btn" data-act="device-save">احفظ</button></div></div>' +
            (ui.notice ? noticeHtml() : '') +
            '<div class="group"><p class="group-label">آخر العمليات</p>' +
            (rows ? '<div class="loglist">' + rows + '</div>' : '<p class="hint">مفيش عمليات لسه. أي إضافة أو تعديل أو نقل هيتسجل هنا.</p>') +
            (log.length > 0 ? '<div class="actionrow"><button type="button" class="btn btn-ghost" data-act="log-clear">امسح السجل</button></div>' : '') +
            '</div>';
    }

    function backupHtml() {
        var html = '<div class="group"><p class="group-label">نسخة احتياطية</p>';
        if (ui.mode === 'none') {
            html += '<div class="actionrow"><button type="button" class="btn" data-act="backup-export">طلّع نسخة</button>' +
                '<button type="button" class="btn btn-ghost" data-act="backup-import">رجّع نسخة</button></div>';
        } else if (ui.mode === 'export') {
            html += '<p class="hint">دي نسخة من كل الأسماء. انسخها واحفظها في ملاحظة عندك، أو ابعتها لنفسك على واتساب.</p>' +
                '<textarea class="paste paste-copy" id="export-box" readonly dir="ltr">' + esc(backupText()) + '</textarea>' +
                '<div class="actionrow"><button type="button" class="btn" data-act="copy">انسخ النص</button>' +
                '<button type="button" class="btn btn-ghost" data-act="backup-close">إغلاق</button></div>';
        } else {
            html += '<p class="hint">الصق هنا نص النسخة اللي طلّعته، وهيترجع كل الأسماء زي ما كانت. النسخة بتحل مكان اللي موجود دلوقتي.</p>' +
                '<textarea class="paste" id="import-box" dir="ltr" placeholder="{&quot;app&quot;:&quot;container-finder&quot;, &quot;version&quot;:1, &quot;containers&quot;:[[…]]}">' +
                esc(ui.importText) + '</textarea>' +
                '<div class="actionrow"><button type="button" class="btn btn-primary" data-act="restore"' +
                (ui.importText.trim() === '' ? ' disabled' : '') + '>رجّع الأسماء</button>' +
                '<button type="button" class="btn btn-ghost" data-act="backup-cancel">إلغاء</button></div>';
        }
        return html + '</div>';
    }

    function readBackup(input) {
        var data;
        if (typeof input === 'string') {
            try { data = JSON.parse(input); } catch (e) { return null; }
        } else {
            data = input;
        }
        var list = Array.isArray(data) ? data : (data && data.containers);
        if (!Array.isArray(list) || list.length === 0) return null;
        var slots = [];
        for (var i = 0; i < Math.min(SLOT_COUNT, list.length); i += 1) {
            slots.push(cleanEntries(list[i]));
        }
        var ship = cleanShip(data && data.ship);
        var usable = slots.some(function (s) { return s.length > 0; }) || ship.length > 0;
        if (!usable) return null;
        return {
            count: Math.max(1, slots.length),
            slots: slots,
            numbers: cleanNumbers(data && data.numbers, slots.length),
            ship: ship,
            limit: cleanLimit(data && data.limit),
            log: cleanLog(data && data.log)
        };
    }

    function applyBackup(parsed) {
        var nextCount = Math.max(DEFAULT_CONTAINERS, parsed.count);
        var slots = emptySlots();
        var total = 0;
        for (var i = 0; i < SLOT_COUNT; i += 1) {
            var clean = parsed.slots[i] || [];
            slots[i] = clean;
            if (i < nextCount) total += clean.length;
        }
        var numbers = parsed.numbers.slice();
        var top = numbers.length ? Math.max.apply(null, numbers) : 0;
        while (numbers.length < nextCount) { top += 1; numbers.push(top); }
        applying = true;
        state.slots = slots;
        state.numbers = numbers.slice(0, nextCount);
        state.count = Math.min(SLOT_COUNT, Math.max(1, nextCount));
        state.ship = parsed.ship || [];
        state.limit = parsed.limit || 0;
        state.log = parsed.log || [];
        sortContainers();
        saveState();
        applying = false;
        return total;
    }

    function cleanJoinCode(value) {
        return String(value || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 6);
    }

    function timeAgo(ms) {
        var diff = Math.max(0, Math.round((Date.now() - Number(ms || 0)) / 1000));
        if (diff < 10) return 'دلوقتي';
        if (diff < 60) return 'من ' + diff + ' ثانية';
        var mins = Math.round(diff / 60);
        if (mins < 60) return 'من ' + mins + ' دقيقة';
        var hours = Math.round(mins / 60);
        if (hours < 24) return 'من ' + hours + ' ساعة';
        return 'من ' + Math.round(hours / 24) + ' يوم';
    }

    function route() {
        var hash = location.hash || '#/';
        if (hash.indexOf('#/c/') === 0) {
            var n = parseInt(hash.slice(4), 10);
            var idx = indexOfNumber(n);
            if (idx >= 0) return { screen: 'container', index: idx };
            return { screen: 'containers' };
        }
        if (hash === '#/containers') return { screen: 'containers' };
        if (hash === '#/import') return { screen: 'import' };
        if (hash === '#/ship') return { screen: 'ship' };
        if (hash === '#/sync') return { screen: 'sync' };
        if (hash === '#/log') return { screen: 'log' };
        return { screen: 'search' };
    }


    var NAV_ICONS = {
        search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>',
        containers: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><rect x="4" y="4" width="7" height="7" rx="2"/><rect x="13" y="4" width="7" height="7" rx="2"/><rect x="4" y="13" width="7" height="7" rx="2"/><rect x="13" y="13" width="7" height="7" rx="2"/></svg>',
        import: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v10"/><path d="M8 11l4 4 4-4"/><path d="M5 18h14"/></svg>',
        sync: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 12a8 8 0 0 1-13.6 5.7"/><path d="M4 12a8 8 0 0 1 13.6-5.7"/><path d="M17 3v4h-4"/><path d="M7 21v-4h4"/></svg>',
        log: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M6 7h12"/><path d="M6 12h12"/><path d="M6 17h8"/></svg>'
    };

    function paintNavIcons() {
        var links = document.querySelectorAll('.nav a');
        for (var i = 0; i < links.length; i += 1) {
            if (links[i].getAttribute('data-icon-done') === '1') continue;
            var key = links[i].getAttribute('data-nav');
            var label = links[i].textContent.trim();
            links[i].innerHTML = (NAV_ICONS[key] || '') + '<span>' + esc(label) + '</span>';
            links[i].setAttribute('data-icon-done', '1');
        }
    }

    function paintResults() {
        var box = document.getElementById('results');
        if (box) box.innerHTML = resultsHtml();
    }

    function startCoach() {
        if (!window.Coach) return;
        window.Coach.start(function () {
            try { localStorage.setItem('cf.help.v1', '1'); } catch (e) {}
        });
    }

    function paint() {
        var r = route();
        ui.screenNow = r.screen;
        var links = document.querySelectorAll('.nav a, .tabs a');
        for (var i = 0; i < links.length; i += 1) {
            var nav = links[i].getAttribute('data-nav');
            var active = (r.screen === 'search' && nav === 'search') ||
                ((r.screen === 'containers' || r.screen === 'container' || r.screen === 'ship') && nav === 'containers') ||
                (r.screen === 'import' && (nav === 'import' || nav === 'containers')) ||
                (r.screen === 'sync' && nav === 'sync') ||
                (r.screen === 'log' && nav === 'log');
            links[i].classList.toggle('is-active', active);
        }
        var total = totalNames();
        var fact = document.getElementById('fact');
        fact.textContent = countLabel(total) + ' في ' + state.count + ' كونتينر';
        fact.className = 'fact' + (total > 0 ? ' is-known' : '');
        var screen = document.getElementById('screen');
        if (r.screen === 'containers') screen.innerHTML = containersHtml();
        else if (r.screen === 'container') screen.innerHTML = containerHtml(r.index);
        else if (r.screen === 'ship') screen.innerHTML = shipHtml();
        else if (r.screen === 'sync') screen.innerHTML = syncHtml();
        else if (r.screen === 'log') screen.innerHTML = logHtml();
        else if (r.screen === 'import') screen.innerHTML = importHtml();
        else screen.innerHTML = searchHtml();
        if (r.screen === 'search') {
            paintResults();
            var box = document.getElementById('q');
            if (box && !ui.sheet && document.activeElement !== box) {
                try { box.focus({ preventScroll: true }); } catch (e) { box.focus(); }
            }
        }
        var addBtn = document.getElementById('addbtn');
        if (addBtn) {
            var addScreen = (r.screen === 'search' || r.screen === 'containers' || r.screen === 'container' || r.screen === 'ship');
            var panelOpen = !!(ui.sheet || ui.openKey || ui.confirm || ui.selectMode || ui.moveOpen ||
                (ui.numMode && ui.numMode !== 'none'));
            addBtn.hidden = !addScreen || panelOpen;
        }
        var sheetBox = document.getElementById('sheet');
        if (sheetBox) sheetBox.innerHTML = ui.sheet ? sheetHtml() : '';
        if (ui.sheet) document.body.classList.add('is-sheet');
        else document.body.classList.remove('is-sheet');
        slideIn();
        upgradeMd3(document);
    }

    /* Turn the plain <button>s the templates emit into real Material 3 web
       components, keeping every data-* attribute the app delegates on. */
    function upgradeMd3(root) {
        if (!window.customElements || !customElements.get('md-filled-button')) return;
        var list = (root || document).querySelectorAll('button.btn, button.chip, button.filterbtn, button.numchip, button.hdbtn');
        for (var i = 0; i < list.length; i += 1) {
            var el = list[i];
            var tag;
            if (el.classList.contains('hdbtn')) tag = 'md-icon-button';
            else if (el.classList.contains('btn-primary')) tag = 'md-filled-button';
            else if (el.classList.contains('btn-soft')) tag = 'md-filled-tonal-button';
            else if (el.classList.contains('btn-ghost')) tag = 'md-text-button';
            else if (el.classList.contains('chip') || el.classList.contains('filterbtn') || el.classList.contains('numchip')) tag = 'md-filter-chip';
            else tag = 'md-outlined-button';
            var md = document.createElement(tag);
            for (var a = 0; a < el.attributes.length; a += 1) {
                var at = el.attributes[a];
                if (at.name === 'class') continue;
                md.setAttribute(at.name, at.value);
            }
            if (tag === 'md-filter-chip' && el.classList.contains('is-on')) md.setAttribute('selected', '');
            md.className = 'md3 ' + String(el.className || '').replace(/\bis-on\b/g, '').trim();
            md.innerHTML = el.innerHTML;
            el.parentNode.replaceChild(md, el);
        }
    }

    /* ---------- horizontal paging between the main tabs ---------- */
    var TABS = ['search', 'containers', 'sync', 'log'];
    var TAB_HASH = { search: '#/', containers: '#/containers', sync: '#/sync', log: '#/log' };
    var swipe = { on: false, x: 0, y: 0, dx: 0, edge: 0, axis: '' };

    function tabIndex(screen) {
        if (screen === 'container' || screen === 'ship' || screen === 'import') return -1;
        return TABS.indexOf(screen);
    }

    function swipeBlocked() {
        return !!(ui.sheet || ui.openKey || ui.selectMode || ui.moveOpen || (ui.numMode && ui.numMode !== 'none'));
    }

    function screenEl() { return document.getElementById('screen'); }

    // the new screen slides in from the side the finger came from
    function slideIn() {
        var el = screenEl();
        if (!el) return;
        if (!ui.swipeIn) {
            el.style.transition = '';
            el.style.transform = '';
            el.style.opacity = '';
            return;
        }
        var dir = ui.swipeIn;
        ui.swipeIn = 0;
        window.scrollTo(0, 0);
        el.style.transition = 'none';
        el.style.transform = 'translateX(' + (dir > 0 ? '-100%' : '100%') + ')';
        el.style.opacity = '0.55';
        requestAnimationFrame(function () {
            el.style.transition = 'transform 240ms cubic-bezier(.2,.7,.25,1), opacity 200ms ease';
            el.style.transform = 'translateX(0)';
            el.style.opacity = '1';
        });
    }

    document.addEventListener('touchstart', function (event) {
        if (event.touches.length !== 1 || swipeBlocked()) return;
        var t = event.target;
        if (t && t.closest && t.closest('input, textarea, select, .sheet, .sheetwrap, .panel, .voicebox, .numcard')) return;
        swipe.on = true;
        swipe.axis = '';
        swipe.dx = 0;
        swipe.x = event.touches[0].clientX;
        swipe.y = event.touches[0].clientY;
        swipe.edge = event.touches[0].clientX;
    }, { passive: true });

    document.addEventListener('touchmove', function (event) {
        if (!swipe.on || event.touches.length !== 1) return;
        var dx = event.touches[0].clientX - swipe.x;
        var dy = event.touches[0].clientY - swipe.y;
        if (!swipe.axis) {
            if (Math.abs(dx) < 12 && Math.abs(dy) < 12) return;
            swipe.axis = Math.abs(dx) > Math.abs(dy) * 1.4 ? 'x' : 'y';
            if (swipe.axis === 'y') { swipe.on = false; return; }
        }
        if (swipe.axis !== 'x') return;
        event.preventDefault();
        swipe.dx = dx;
        var el = screenEl();
        if (!el) return;
        var paged = tabIndex(ui.screenNow) >= 0;
        el.style.transition = 'none';
        el.style.transform = 'translateX(' + (dx * (paged ? 0.45 : 0.2)) + 'px)';
        if (paged) el.style.opacity = String(Math.max(0.55, 1 - Math.abs(dx) / 640));
    }, { passive: false });

    document.addEventListener('touchend', function () {
        if (!swipe.on) return;
        swipe.on = false;
        var el = screenEl();
        var dx = swipe.dx;
        var axis = swipe.axis;
        var edge = swipe.edge;
        swipe.dx = 0;
        if (axis !== 'x' || !el) return;
        var cur = tabIndex(ui.screenNow);
        var dir = 0;
        var target = '';
        if (cur >= 0 && Math.abs(dx) > 64) {
            var next = cur + (dx > 0 ? 1 : -1);
            if (next >= 0 && next < TABS.length) { dir = dx > 0 ? 1 : -1; target = TAB_HASH[TABS[next]]; }
        } else if (cur < 0) {
            var fromRight = edge > window.innerWidth - 32 && dx < -70;
            var fromLeft = edge < 32 && dx > 70;
            if (fromRight || fromLeft) { dir = fromRight ? -1 : 1; target = '#/containers'; }
        }
        if (!dir) {
            el.style.transition = 'transform 180ms ease, opacity 180ms ease';
            el.style.transform = 'translateX(0)';
            el.style.opacity = '1';
            return;
        }
        ui.swipeIn = dir;
        el.style.transition = 'transform 140ms ease, opacity 140ms ease';
        el.style.transform = 'translateX(' + (dir > 0 ? 45 : -45) + '%)';
        el.style.opacity = '0.4';
        setTimeout(function () { location.hash = target; }, 130);
    });

    function moveName(from, name, to) {
        var entry = entryAt(from, name);
        if (!entry) return;
        var target = state.slots[to];
        var exists = target.some(function (item) { return sameName(entryName(item), name); });
        if (!exists) target.push(entry);
        dropEntry(from, name);
    }

    function addNames(index, text) {
        var current = state.slots[index];
        var seen = {};
        current.forEach(function (item) { seen[squash(entryName(item))] = true; });
        var fresh = [];
        parseNames(text).forEach(function (name) {
            var key = squash(name);
            if (!key || seen[key]) return;
            seen[key] = true;
            fresh.push(makeEntry(name));
        });
        if (fresh.length > 0) state.slots[index] = current.concat(fresh);
        return fresh.length;
    }

    function quickAdd(screen) {
        var names = parseNames(ui.addText);
        if (names.length === 0) return 0;
        var name = names[0];
        var isShip = screen.screen === 'ship';
        var list = isShip ? listAt(-1) : listAt(screen.index);
        var exists = list.some(function (item) { return sameName(entryName(item), name); });
        if (exists) {
            ui.notice = '«' + name + '» موجود ' + (isShip ? 'في الشحن والمرتجعات' : 'في كونتينر ' + numAt(screen.index)) + ' بالفعل.';
            ui.bad = true;
            return 0;
        }
        var entry = makeEntry(name);
        if (isShip) entry.kind = ui.addKind === 'return' ? 'return' : 'ship';
        list.push(entry);
        ui.addText = '';
        saveState();
        var where = isShip ? 'في الشحن والمرتجعات' : 'في كونتينر ' + numAt(screen.index);
        var others = [];
        for (var i = 0; i < state.count; i += 1) {
            if (!isShip && i === screen.index) continue;
            if (state.slots[i].some(function (item) { return sameName(entryName(item), name); })) others.push(numAt(i));
        }
        if (!isShip && listAt(-1).some(function (item) { return sameName(entryName(item), name); })) others.push('الشحن');
        logAdd('add', name, isShip ? null : numAt(screen.index));
        ui.notice = 'اتضاف ' + name + ' ' + where + '.' +
            (others.length ? ' وخد بالك: الاسم ده موجود كمان في ' + others.join(' و ') + '.' : '');
        ui.bad = false;
        return 1;
    }

    function startRecording() {
        if (ui.rec) return;
        if (!window.VoiceNotes || !VoiceNotes.supported()) {
            ui.notice = 'التسجيل مش متاح على الجهاز ده.';
            ui.bad = true;
            paint();
            return;
        }
        ui.rec = true;
        ui.recSecs = 0;
        ui.recStopWanted = false;
        paint();
        VoiceNotes.start({
            onStart: function () {
                if (ui.recStopWanted) { VoiceNotes.cancel(); ui.recStopWanted = false; }
            },
            onTick: function (secs) {
                ui.recSecs = secs;
                var t = document.getElementById('rectime');
                if (t) t.textContent = fmtDur(secs);
            },
            onDone: function (blob, secs) { saveRecording(blob, secs); },
            onCancel: function () { ui.rec = false; ui.recSecs = 0; paint(); },
            onError: function (msg) {
                ui.rec = false;
                ui.recSecs = 0;
                ui.notice = msg;
                ui.bad = true;
                paint();
            }
        });
    }

    function stopRecording() {
        if (!ui.rec) return;
        if (!VoiceNotes.isRecording()) { ui.recStopWanted = true; return; }
        VoiceNotes.stop();
    }

    function saveRecording(blob, secs) {
        var key = keyParts(ui.panelKey);
        var entry = entryAt(key.index, key.name);
        ui.rec = false;
        ui.recSecs = 0;
        if (!entry) { paint(); return; }
        if (!Array.isArray(entry.notes)) entry.notes = [];
        var id = VoiceNotes.newId();
        var meta = { id: id, dur: secs, at: new Date().toISOString().slice(0, 19), d: prefs.device };
        entry.notes.push(meta);
        logAdd('voice', key.name, key.index >= 0 ? numAt(key.index) : null);
        ui.notice = 'اتسجلت ملاحظة صوتية (' + fmtDur(secs) + ').';
        ui.bad = false;
        saveState();
        paint();
        VoiceNotes.put(id, blob).then(function () {
            return VoiceNotes.upload(id, blob, { dur: secs, name: key.name, at: meta.at, d: prefs.device });
        }).then(function (res) {
            if (res && res.ok) return;
            // stays on this phone until the server accepts it; retried on the next sync attempt
            logAdd('voice-local', key.name, key.index >= 0 ? numAt(key.index) : null);
        }).catch(function () {});
    }

    document.addEventListener('pointerdown', function (event) {
        var el = event.target.closest ? event.target.closest('[data-act="rec-start"]') : null;
        if (!el) return;
        event.preventDefault();
        startRecording();
    });
    document.addEventListener('pointerup', function () { if (ui.rec) stopRecording(); });
    document.addEventListener('pointercancel', function () {
        if (!ui.rec) return;
        VoiceNotes.cancel();
        ui.rec = false;
        ui.recSecs = 0;
        paint();
    });

    document.addEventListener('click', function (event) {
        var el = event.target.closest ? event.target.closest('[data-act]') : null;
        if (!el) return;
        var act = el.getAttribute('data-act');
        var r = route();
        if (act === 'toggle') {
            rememberQuery();
            var key = el.getAttribute('data-key');
            ui.openKey = ui.openKey === key ? null : key;
            paint();
        } else if (act === 'cancel') {
            ui.openKey = null;
            paint();
        } else if (act === 'move') {
            var from = parseInt(el.getAttribute('data-from'), 10);
            var to = parseInt(el.getAttribute('data-to'), 10);
            moveName(from, el.getAttribute('data-name'), to);
            logAdd('move', el.getAttribute('data-name'), from >= 0 ? numAt(from) : null, numAt(to));
            ui.openKey = null;
            ui.notice = 'اتنقلت لكونتينر ' + numAt(to);
            ui.bad = false;
            saveState();
            paint();
        } else if (act === 'del') {
            var delFrom = parseInt(el.getAttribute('data-from'), 10);
            var delName = el.getAttribute('data-name');
            dropEntry(delFrom, delName);
            logAdd('del', delName, delFrom >= 0 ? numAt(delFrom) : null);
            ui.openKey = null;
            ui.notice = 'اتشال من ' + placeLabel(delFrom);
            ui.bad = false;
            saveState();
            paint();
        } else if (act === 'toggle-done') {
            var doneKey = keyParts(el.getAttribute('data-key'));
            var doneEntry = entryAt(doneKey.index, doneKey.name);
            if (doneEntry) {
                doneEntry.done = !doneEntry.done;
                logAdd(doneEntry.done ? 'done' : 'undo', doneKey.name, doneKey.index >= 0 ? numAt(doneKey.index) : null);
                ui.notice = doneEntry.done ? '«' + doneKey.name + '» اتسجلت اتسلمت.' : '«' + doneKey.name + '» رجعت زي الأول.';
                ui.bad = false;
                saveState();
            }
            paint();
        } else if (act === 'set-kind') {
            var kindKey = keyParts(el.getAttribute('data-key'));
            var kindEntry = entryAt(kindKey.index, kindKey.name);
            if (kindEntry) {
                kindEntry.kind = el.getAttribute('data-kind') === 'return' ? 'return' : 'ship';
                ui.notice = '«' + kindKey.name + '» بقت ' + kindLabel(kindEntry) + '.';
                ui.bad = false;
                saveState();
            }
            paint();
        } else if (act === 'edit-open') {
            var editKey = keyParts(el.getAttribute('data-key'));
            ui.panel = 'edit';
            ui.panelKey = el.getAttribute('data-key');
            ui.editText = editKey.name;
            ui.notice = '';
            paint();
            var editInput = document.getElementById('edit-name');
            if (editInput) {
                editInput.focus();
                try { editInput.setSelectionRange(editInput.value.length, editInput.value.length); } catch (err) {}
            }
        } else if (act === 'note-open') {
            var noteKey = keyParts(el.getAttribute('data-key'));
            var noteEntry = entryAt(noteKey.index, noteKey.name);
            ui.panel = 'note';
            ui.panelKey = el.getAttribute('data-key');
            ui.noteText = noteEntry && noteEntry.note ? noteEntry.note : '';
            ui.notice = '';
            paint();
            var noteInput = document.getElementById('note-text');
            if (noteInput) noteInput.focus();
        } else if (act === 'panel-cancel') {
            ui.panel = '';
            ui.panelKey = '';
            paint();
        } else if (act === 'note-chip') {
            ui.noteText = el.getAttribute('data-chip') || '';
            var chipInput = document.getElementById('note-text');
            if (chipInput) chipInput.value = ui.noteText;
        } else if (act === 'note-save') {
            var saveNoteKey = keyParts(ui.panelKey);
            var saveNoteEntry = entryAt(saveNoteKey.index, saveNoteKey.name);
            if (saveNoteEntry) {
                saveNoteEntry.note = String(ui.noteText || '').replace(/\s+/g, ' ').trim().slice(0, 120);
                logAdd('note', saveNoteKey.name + (saveNoteEntry.note ? ': ' + saveNoteEntry.note : ''), saveNoteKey.index >= 0 ? numAt(saveNoteKey.index) : null);
                ui.notice = saveNoteEntry.note ? 'اتحفظت الملاحظة.' : 'اتشالت الملاحظة.';
                ui.bad = false;
                saveState();
            }
            ui.panel = '';
            ui.panelKey = '';
            paint();
        } else if (act === 'rec-cancel') {
            VoiceNotes.cancel();
            ui.rec = false;
            ui.recSecs = 0;
            ui.notice = '';
            paint();
        } else if (act === 'note-play') {
            var playId = el.getAttribute('data-id');
            VoiceNotes.play(playId, {
                onStop: function () { paint(); },
                onError: function (msg) { ui.notice = msg; ui.bad = true; paint(); }
            }).then(function () { paint(); });
        } else if (act === 'note-del') {
            var delNoteId = el.getAttribute('data-id');
            var dk = keyParts(ui.panelKey);
            var de = entryAt(dk.index, dk.name);
            if (de && Array.isArray(de.notes)) {
                de.notes = de.notes.filter(function (n) { return n.id !== delNoteId; });
            }
            VoiceNotes.del(delNoteId);
            VoiceNotes.remove(delNoteId);
            ui.notice = 'التسجيل اتمسح.';
            ui.bad = false;
            saveState();
            paint();
        } else if (act === 'help-open') {
            startCoach();
        } else if (act === 'quick') {
            location.hash = event.target.getAttribute('data-go') || '#/';
        } else if (act === 'recent') {
            ui.query = event.target.getAttribute('data-q') || '';
            paint();
            var recentBox = document.getElementById('q');
            if (recentBox) { recentBox.focus(); recentBox.setSelectionRange(recentBox.value.length, recentBox.value.length); }
        } else if (act === 'sync-now') {
            if (window.StoreSync && typeof StoreSync.syncNow === 'function') StoreSync.syncNow();
            else paint();
        } else if (act === 'fab-open') {
            ui.sheet = true;
            ui.sheetText = '';
            if (r.screen === 'container') ui.sheetNum = r.index;
            if (!(ui.sheetNum >= 0 && ui.sheetNum < state.count)) ui.sheetNum = 0;
            paint();
            var fabBox = document.getElementById('fab-text');
            if (fabBox) fabBox.focus();
        } else if (act === 'sheet-hold') {
            // taps inside the sheet must not close it
        } else if (act === 'fab-close') {
            ui.sheet = false;
            ui.sheetText = '';
            paint();
        } else if (act === 'fab-num') {
            ui.sheetNum = parseInt(el.getAttribute('data-index'), 10) || 0;
            paint();
            var numBox = document.getElementById('fab-text');
            if (numBox) numBox.focus();
        } else if (act === 'fab-add') {
            var sheetAdded = addNames(ui.sheetNum, ui.sheetText);
            if (sheetAdded > 0) logAdd('add', countLabel(sheetAdded), numAt(ui.sheetNum));
            ui.notice = sheetAdded === 0
                ? 'مفيش أسماء جديدة تتضاف.'
                : 'اتضاف ' + countLabel(sheetAdded) + ' في كونتينر ' + numAt(ui.sheetNum) + '.';
            ui.bad = false;
            ui.sheet = false;
            ui.sheetText = '';
            saveState();
            paint();
        } else if (act === 'theme') {
            prefs.theme = prefs.theme === 'auto' ? 'dark' : (prefs.theme === 'dark' ? 'light' : 'auto');
            savePrefs();
            applyTheme();
            ui.notice = 'الوضع: ' + (prefs.theme === 'dark' ? 'ليلي' : (prefs.theme === 'light' ? 'نهاري' : 'زي التليفون'));
            ui.bad = false;
            paint();
        } else if (act === 'sort-cycle') {
            prefs.sort = prefs.sort === 'az' ? 'new' : (prefs.sort === 'new' ? 'old' : 'az');
            savePrefs();
            ui.notice = 'الترتيب: ' + sortLabel();
            ui.bad = false;
            paint();
        } else if (act === 's-filter') {
            ui.filter = el.getAttribute('data-filter') || 'all';
            paint();
        } else if (act === 'c-filter') {
            ui.cfilter = el.getAttribute('data-filter') || 'all';
            paint();
        } else if (act === 'sugg') {
            ui.query = el.getAttribute('data-name') || '';
            ui.notice = '';
            paint();
        } else if (act === 'sugg-add') {
            ui.addText = el.getAttribute('data-name') || '';
            paint();
        } else if (act === 'sel-start') {
            ui.selectMode = parseInt(el.getAttribute('data-index'), 10);
            ui.selected = {};
            ui.moveOpen = false;
            ui.confirm = 0;
            ui.notice = '';
            paint();
        } else if (act === 'sel-toggle') {
            var selName = el.getAttribute('data-name');
            if (ui.selected[selName]) delete ui.selected[selName];
            else ui.selected[selName] = true;
            paint();
        } else if (act === 'sel-cancel') {
            ui.selectMode = null;
            ui.selected = {};
            ui.moveOpen = false;
            ui.confirm = 0;
            paint();
        } else if (act === 'sel-move') {
            ui.moveOpen = true;
            ui.confirm = 0;
            paint();
        } else if (act === 'sel-move-cancel') {
            ui.moveOpen = false;
            paint();
        } else if (act === 'sel-move-go') {
            var toIdx = parseInt(el.getAttribute('data-index'), 10);
            var fromIdx = ui.selectMode;
            var picked = Object.keys(ui.selected);
            var movedCount = 0;
            picked.forEach(function (n) {
                moveName(fromIdx, n, toIdx);
                if (listAt(toIdx).some(function (x) { return entryName(x) === n; })) movedCount += 1;
            });
            logAdd('mmove', countLabel(movedCount), numAt(fromIdx), numAt(toIdx));
            ui.notice = 'اتنقل ' + countLabel(movedCount) + ' لكونتينر ' + numAt(toIdx) + '.';
            ui.bad = false;
            ui.selectMode = null;
            ui.selected = {};
            ui.moveOpen = false;
            saveState();
            paint();
        } else if (act === 'sel-del') {
            ui.confirm = 3;
            ui.moveOpen = false;
            paint();
        } else if (act === 'sel-del-no') {
            ui.confirm = 0;
            paint();
        } else if (act === 'sel-del-yes') {
            var delIdx = ui.selectMode;
            var delNames = Object.keys(ui.selected);
            var removedCount = 0;
            delNames.forEach(function (n) {
                if (entryAt(delIdx, n)) { dropEntry(delIdx, n); removedCount += 1; }
            });
            logAdd('mdel', countLabel(removedCount), numAt(delIdx));
            ui.notice = 'اتحذف ' + countLabel(removedCount) + ' من كونتينر ' + numAt(delIdx) + '.';
            ui.bad = false;
            ui.selectMode = null;
            ui.selected = {};
            ui.confirm = 0;
            saveState();
            paint();
        } else if (act === 'del-done') {
            ui.confirmDone = true;
            paint();
        } else if (act === 'del-done-no') {
            ui.confirmDone = false;
            paint();
        } else if (act === 'del-done-yes') {
            var doneIdx = r.index;
            if (doneIdx >= 0 && doneIdx < state.count) {
                var before = state.slots[doneIdx].length;
                state.slots[doneIdx] = state.slots[doneIdx].filter(function (e) { return !e.done; });
                var gone = before - state.slots[doneIdx].length;
                logAdd('ddone', countLabel(gone), numAt(doneIdx));
                ui.notice = 'اتحذف ' + countLabel(gone) + ' اتسلموا من كونتينر ' + numAt(doneIdx) + '.';
                ui.bad = false;
                ui.confirmDone = false;
                saveState();
            }
            paint();
        } else if (act === 'device-save') {
            var devBox = document.getElementById('device-name');
            var devName = devBox ? String(devBox.value || '').replace(/\s+/g, ' ').trim().slice(0, 24) : '';
            if (devName) {
                prefs.device = devName;
                savePrefs();
                ui.notice = 'اسم الموبايل بقى: ' + devName;
                ui.bad = false;
            } else {
                ui.notice = 'اكتب اسم للموبايل الأول.';
                ui.bad = true;
            }
            paint();
        } else if (act === 'log-clear') {
            state.log = [];
            saveState();
            ui.notice = 'اتمسح السجل.';
            ui.bad = false;
            paint();
        } else if (act === 'stale-save') {
            var staleBox = document.getElementById('stale-input');
            var staleVal = staleBox ? Math.round(Number(String(staleBox.value || '').replace(/[^\d]/g, ''))) : 0;
            if (!isFinite(staleVal) || staleVal <= 0) {
                prefs.staleDays = 0;
                ui.notice = 'تنبيه المدة اتقفل.';
            } else if (staleVal > 365) {
                ui.notice = 'خليها 365 يوم أو أقل.';
                ui.bad = true;
                paint();
                return;
            } else {
                prefs.staleDays = staleVal;
                ui.notice = 'تنبيه المدة بقى عند ' + staleVal + ' يوم.';
            }
            ui.staleDraft = null;
            savePrefs();
            ui.bad = false;
            paint();
        } else if (act === 'edit-save') {
            var saveKey = keyParts(ui.panelKey);
            var saveEntry = entryAt(saveKey.index, saveKey.name);
            var newName = String(ui.editText || '').replace(/\s+/g, ' ').trim();
            var clash = saveEntry ? listAt(saveKey.index).some(function (item) {
                return item !== saveEntry && sameName(entryName(item), newName);
            }) : false;
            if (!saveEntry) {
                ui.panel = '';
                ui.panelKey = '';
                paint();
            } else if (!newName || newName.length > 80) {
                ui.notice = 'اكتب الاسم الأول (أقل من 80 حرف).';
                ui.bad = true;
                paint();
            } else if (clash) {
                ui.notice = '«' + newName + '» موجود في نفس المكان بالفعل.';
                ui.bad = true;
                paint();
            } else {
                saveEntry.n = newName;
                logAdd('edit', saveKey.name + ' ← ' + newName, saveKey.index >= 0 ? numAt(saveKey.index) : null);
                ui.notice = 'اتحفظ الاسم.';
                ui.bad = false;
                saveState();
                ui.panel = '';
                ui.panelKey = '';
                ui.openKey = rowKey(saveKey.index, newName);
                paint();
            }
        } else if (act === 'quick-add') {
            quickAdd(r);
            ui.panel = '';
            ui.panelKey = '';
            paint();
            var addInput = document.getElementById('quick-add');
            if (addInput) addInput.focus();
        } else if (act === 'add-kind') {
            ui.addKind = el.getAttribute('data-kind') === 'return' ? 'return' : 'ship';
            paint();
        } else if (act === 'limit-save') {
            var limitValue = cleanLimit(ui.limitDraft === null ? '' : ui.limitDraft);
            state.limit = limitValue;
            ui.limitDraft = null;
            saveState();
            ui.notice = limitValue > 0 ? 'التنبيه بقى عند ' + limitValue + ' اسم.' : 'التنبيه اتقفل.';
            ui.bad = false;
            paint();
        } else if (act === 'paste-open') {
            ui.pasting = true;
            ui.notice = '';
            paint();
            var box = document.getElementById('paste');
            if (box) box.focus();
        } else if (act === 'paste-cancel') {
            ui.pasting = false;
            ui.draft = '';
            paint();
        } else if (act === 'add-names') {
            var added = addNames(r.index, ui.draft);
            if (added > 0) logAdd('add', countLabel(added), numAt(r.index));
            ui.draft = '';
            ui.pasting = false;
            ui.notice = added === 0 ? 'مفيش أسماء جديدة تتضاف.' : 'اتضاف ' + countLabel(added) + '.';
            ui.bad = false;
            saveState();
            paint();
        } else if (act === 'del-container') {
            ui.confirm = 1;
            ui.notice = '';
            paint();
        } else if (act === 'del-container-no') {
            ui.confirm = 0;
            paint();
        } else if (act === 'del-container-yes') {
            if (ui.confirm === 1 && state.slots[r.index].length > 0) {
                ui.confirm = 2;
                paint();
            } else {
                deleteContainer(r.index);
            }
        } else if (act === 'num-open-new') {
            if (state.count >= SLOT_COUNT) return;
            var firstFree = freeNumbers(1)[0] || (maxNumber() + 1);
            ui.numMode = 'new';
            ui.numIndex = -1;
            ui.numValue = String(firstFree);
            ui.notice = '';
            paint();
            focusNumberBox();
        } else if (act === 'num-open-edit') {
            var editIndex = parseInt(el.getAttribute('data-index'), 10);
            if (!isFinite(editIndex) || editIndex < 0 || editIndex >= state.count) return;
            ui.numMode = 'edit';
            ui.numIndex = editIndex;
            ui.numValue = String(numAt(editIndex));
            ui.notice = '';
            paint();
            focusNumberBox();
        } else if (act === 'num-pick') {
            ui.numValue = digitsOnly(el.getAttribute('data-num'));
            paint();
            focusNumberBox();
        } else if (act === 'num-cancel') {
            ui.numMode = 'none';
            ui.numIndex = -1;
            ui.numValue = '';
            paint();
        } else if (act === 'num-add') {
            var addCheck = numberCheck(ui.numValue, -1);
            if (!addCheck.ok || state.count >= SLOT_COUNT) return;
            state.numbers.push(addCheck.num);
            state.slots[state.count] = [];
            state.count += 1;
            sortContainers();
            ui.numMode = 'none';
            ui.numIndex = -1;
            ui.numValue = '';
            logAdd('num', 'كونتينر جديد', null, addCheck.num);
            ui.notice = 'اتضاف كونتينر ' + addCheck.num + '.';
            ui.bad = false;
            saveState();
            paint();
        } else if (act === 'num-save-edit') {
            var saveCheck = numberCheck(ui.numValue, ui.numIndex);
            if (!saveCheck.ok) return;
            var wasNum = numAt(ui.numIndex);
            state.numbers[ui.numIndex] = saveCheck.num;
            sortContainers();
            ui.numMode = 'none';
            ui.numIndex = -1;
            ui.numValue = '';
            logAdd('num', 'من ' + wasNum + ' لـ ' + saveCheck.num, wasNum, saveCheck.num);
            ui.pendingNotice = 'رقم الكونتينر اتغيّر من ' + wasNum + ' لـ ' + saveCheck.num + '. الأسماء زي ما هي.';
            ui.bad = false;
            saveState();
            if (location.hash === '#/c/' + saveCheck.num) paint();
            else location.hash = '#/c/' + saveCheck.num;
        } else if (act === 'do-import') {
            var target = importTargetNumber();
            var idx = indexOfNumber(target);
            if (idx < 0) { return; }
            var res = importList(idx, ui.listText);
            if (res.added > 0) logAdd('import', countLabel(res.added), target);
            ui.listText = '';
            if (res.added > 0) {
                ui.notice = 'اتضاف ' + countLabel(res.added) + ' في كونتينر ' + target + '.' +
                    (res.skipped > 0 ? ' الباقي (' + res.skipped + ') كانوا موجودين أصلاً.' : '');
                ui.bad = false;
            } else if (res.skipped > 0) {
                ui.notice = 'مفيش أسماء جديدة. كلهم موجودين في كونتينر ' + target + ' بالفعل.';
                ui.bad = false;
            } else {
                ui.notice = 'اكتب أو الصق الأسماء الأول.';
                ui.bad = true;
            }
            saveState();
            paint();
        } else if (act === 'code-copy') {
            var codeText = (window.StoreSync && window.StoreSync.code()) || '';
            var copied = false;
            try {
                var ta2 = document.createElement('textarea');
                ta2.value = codeText;
                ta2.style.position = 'fixed';
                ta2.style.top = '-1000px';
                document.body.appendChild(ta2);
                ta2.select();
                copied = document.execCommand('copy');
                document.body.removeChild(ta2);
            } catch (e) { copied = false; }
            ui.notice = copied ? 'اتنسخ الكود.' : 'الكود: ' + codeText;
            ui.bad = false;
            paint();
        } else if (act === 'code-new') {
            ui.confirmNewCode = true;
            ui.notice = '';
            paint();
        } else if (act === 'code-new-no') {
            ui.confirmNewCode = false;
            paint();
        } else if (act === 'code-new-yes') {
            ui.confirmNewCode = false;
            var fresh = window.StoreSync ? window.StoreSync.newCode() : '';
            ui.notice = fresh ? 'الكود الجديد: ' + fresh : 'مش قادر أعمل كود جديد.';
            ui.bad = false;
            paint();
        } else if (act === 'code-join') {
            var joinValue = cleanJoinCode(ui.joinCode || '');
            if (joinValue.length !== 6) {
                ui.notice = 'الكود لازم 6 حروف أو أرقام.';
                ui.bad = true;
                paint();
            } else {
                ui.notice = 'بيدور على بيانات الكود ده…';
                ui.bad = false;
                paint();
                if (window.StoreSync) window.StoreSync.join(joinValue);
            }
        } else if (act === 'sync-now') {
            ui.notice = '';
            if (window.StoreSync) window.StoreSync.syncNow();
            paint();
        } else if (act === 'voice') {
            startVoice();
        } else if (act === 'clear') {
            ui.query = '';
            ui.notice = '';
            paint();
            var input = document.getElementById('q');
            if (input) input.focus();
        } else if (act === 'backup-export') {
            ui.mode = 'export';
            ui.notice = '';
            paint();
        } else if (act === 'backup-import') {
            ui.mode = 'import';
            ui.notice = '';
            ui.importText = '';
            paint();
        } else if (act === 'backup-close' || act === 'backup-cancel') {
            ui.mode = 'none';
            ui.importText = '';
            ui.notice = '';
            paint();
        } else if (act === 'copy') {
            var text = backupText();
            var ok = false;
            try {
                var ta = document.createElement('textarea');
                ta.value = text;
                ta.style.position = 'fixed';
                ta.style.top = '-1000px';
                document.body.appendChild(ta);
                ta.select();
                ok = document.execCommand('copy');
                document.body.removeChild(ta);
            } catch (e) { ok = false; }
            ui.notice = ok ? 'اتنسخ النص. الصقه في ملاحظة عندك أو على واتساب.' : 'مش قادر أنسخ لوحده. حدد النص من المربع وانسخه بإيدك.';
            ui.bad = !ok;
            paint();
        } else if (act === 'restore') {
            var parsed = readBackup(ui.importText);
            if (!parsed) {
                ui.notice = 'النص ده مش نسخة صالحة. اتأكد إنك لصقت النسخة كلها من أول قوس لآخر قوس.';
                ui.bad = true;
                paint();
                return;
            }
            var total = applyBackup(parsed);
            ui.mode = 'none';
            ui.importText = '';
            ui.notice = 'اترجعوا ' + countLabel(total) + ' في ' + state.count + ' كونتينر' +
                (state.ship.length ? ' و' + countLabel(state.ship.length) + ' في الشحن والمرتجعات' : '') + '.';
            ui.bad = false;
            paint();
        }
    });

    document.addEventListener('change', function (event) {
        var t = event.target;
        if (t && t.id === 'import-target') {
            ui.listTarget = parseInt(t.value, 10);
            ui.notice = '';
            paint();
        }
    });

    document.addEventListener('input', function (event) {
        var t = event.target;
        if (t.id === 'q') {
            ui.query = t.value;
            if (ui.notice) {
                ui.notice = '';
                var stale = document.querySelector('.notice');
                if (stale && stale.parentNode) stale.parentNode.removeChild(stale);
            }
            paintResults();
            var sg = document.getElementById('suggs');
            if (sg) sg.innerHTML = suggestHtml('sugg', ui.query, 6);
            var wrap = t.parentNode;
            var clearBtn = wrap.querySelector('.clear');
            if (ui.query && !clearBtn) {
                var b = document.createElement('button');
                b.type = 'button';
                b.className = 'clear';
                b.setAttribute('data-act', 'clear');
                b.setAttribute('aria-label', 'امسح البحث');
                b.textContent = '\u00d7';
                wrap.appendChild(b);
            } else if (!ui.query && clearBtn) {
                clearBtn.parentNode.removeChild(clearBtn);
            }
        } else if (t.id === 'fab-text') {
            ui.sheetText = t.value;
            var sheetPending = parseNames(ui.sheetText).length;
            var sheetBtn = document.querySelector('[data-act="fab-add"]');
            if (sheetBtn) {
                sheetBtn.disabled = sheetPending === 0;
                sheetBtn.textContent = sheetPending === 0 ? 'أضف الأسماء' : 'أضف ' + countLabel(sheetPending);
            }
        } else if (t.id === 'paste') {
            ui.draft = t.value;
            var pending = parseNames(ui.draft).length;
            var addBtn = document.querySelector('[data-act="add-names"]');
            if (addBtn) {
                addBtn.disabled = pending === 0;
                addBtn.textContent = pending === 0 ? 'أضف الأسماء' : 'أضف ' + countLabel(pending);
            }
        } else if (t.id === 'import-names') {
            ui.listText = t.value;
            var go = document.querySelector('[data-act="do-import"]');
            if (go) {
                var idx0 = indexOfNumber(importTargetNumber());
                var n = idx0 >= 0 ? planImport(idx0, ui.listText).fresh.length : 0;
                var typedNow = parseNames(ui.listText).length;
                go.disabled = typedNow === 0;
                go.textContent = n === 0 ? 'استورد' : 'استورد ' + countLabel(n);
            }
        } else if (t.id === 'import-box') {
            ui.importText = t.value;
            var restoreBtn = document.querySelector('[data-act="restore"]');
            if (restoreBtn) restoreBtn.disabled = ui.importText.trim() === '';
        } else if (t.id === 'quick-add') {
            ui.addText = t.value;
            var addBtn = document.querySelector('[data-act="quick-add"]');
            if (addBtn) addBtn.disabled = parseNames(ui.addText).length === 0;
        } else if (t.id === 'limit-input') {
            ui.limitDraft = t.value;
        } else if (t.id === 'edit-name') {
            ui.editText = t.value;
        } else if (t.id === 'note-text') {
            ui.noteText = t.value;
        } else if (t.id === 'join-code') {
            ui.joinCode = t.value;
        } else if (t.id === 'stale-input') {
            ui.staleDraft = t.value;
        } else if (t.id === 'num-input') {
            var clean = digitsOnly(t.value);
            if (clean !== t.value) t.value = clean;
            ui.numValue = clean;
            refreshNumberPanel();
        }
    });

    document.addEventListener('keydown', function (event) {
        if (event.key !== 'Enter') return;
        var t = event.target;
        if (!t || !t.id) return;
        var act = null;
        if (t.id === 'quick-add') act = 'quick-add';
        else if (t.id === 'edit-name') act = 'edit-save';
        else if (t.id === 'note-text') act = 'note-save';
        else if (t.id === 'num-input') act = ui.numMode === 'edit' ? 'num-save-edit' : 'num-add';
        if (!act) return;
        event.preventDefault();
        var btn = document.querySelector('[data-act="' + act + '"]');
        if (btn) btn.click();
    });

    // The FAB floats over the content, so step it out of the way while the page moves:
    // nothing under it is covered mid-scroll, and it comes back when the page settles.
    var fabAwayTimer = 0;
    window.addEventListener('scroll', function () {
        var fab = document.getElementById('fab');
        if (!fab || fab.hidden) return;
        fab.classList.add('is-away');
        clearTimeout(fabAwayTimer);
        fabAwayTimer = setTimeout(function () { fab.classList.remove('is-away'); }, 420);
    }, { passive: true });

    window.addEventListener('hashchange', function () {
        ui.openKey = null;
        ui.pasting = false;
        ui.draft = '';
        ui.mode = 'none';
        ui.confirm = 0;
        ui.numMode = 'none';
        ui.numIndex = -1;
        ui.numValue = '';
        ui.selectMode = null;
        ui.selected = {};
        ui.moveOpen = false;
        ui.confirmDone = false;
        ui.sheet = false;
        ui.sheetText = '';
        if (ui.rec) { VoiceNotes.cancel(); ui.rec = false; ui.recSecs = 0; }
        ui.notice = ui.pendingNotice || '';
        ui.pendingNotice = '';
        var beforeTab = tabIndex(ui.screenNow);
        var nextTab = tabIndex(route().screen);
        if (!ui.swipeIn && beforeTab >= 0 && nextTab >= 0 && beforeTab !== nextTab) {
            ui.swipeIn = nextTab > beforeTab ? 1 : -1;
        }
        paint();
        window.scrollTo(0, 0);
    });

    if (!storageWorks()) {
        document.getElementById('warn').hidden = false;
    }

    if (window.StoreSync) {
        window.StoreSync.init({
            getPayload: function () { return backupObject(); },
            setPayload: function (payload) {
                var parsed = readBackup(payload);
                if (!parsed) return;
                applyBackup(parsed);
                paint();
            },
            onState: function () {
                // keep the "آخر مزامنة" line live without rebuilding the search box
                var line = document.querySelector('.syncline');
                if (line) line.textContent = syncLineText();
                if (route().screen === 'sync') paint();
            }
        });
    }

    applyTheme();
    paintNavIcons();
    paint();
    // first launch (no saved data yet): walk the user through the real controls once
    try {
        if (!localStorage.getItem('cf.help.v1') && !localStorage.getItem('cf.data.v1')) {
            setTimeout(startCoach, 700);
        }
    } catch (e) {}

    var splash = document.getElementById('splash');
    if (splash && sessionStorage.getItem('cf.nosplash') === '1') {
        splash.parentNode.removeChild(splash);
    } else if (splash) {
        setTimeout(function () {
            splash.classList.add('is-gone');
            setTimeout(function () { if (splash.parentNode) splash.parentNode.removeChild(splash); }, 400);
        }, 620);
    }
}());
