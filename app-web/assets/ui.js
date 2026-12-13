/* Motion + coach marks.
   Ripple and state layers give the buttons a Material-style press, and the
   coach marks walk the user through the real controls once (spotlight on the
   element itself, one tooltip at a time). */
(function () {
    'use strict';

    var PRESSABLE = '.btn, .nav a, .row, .srow, .ccard, .fab, .chip, .filterbtn, ' +
        '.numchip, .hdbtn, .sugg, .playbtn, .micbtn, .logrow';

    /* ---------- ripple ---------- */
    function ripple(event) {
        var host = event.target && event.target.closest ? event.target.closest(PRESSABLE) : null;
        if (!host) return;
        var rect = host.getBoundingClientRect();
        if (!rect.width || !rect.height) return;
        var size = Math.max(rect.width, rect.height) * 1.1;
        var x = (event.clientX || rect.left + rect.width / 2) - rect.left - size / 2;
        var y = (event.clientY || rect.top + rect.height / 2) - rect.top - size / 2;
        var ink = document.createElement('span');
        ink.className = 'ripple';
        ink.style.cssText = 'width:' + size + 'px;height:' + size + 'px;left:' + x + 'px;top:' + y + 'px';
        host.appendChild(ink);
        setTimeout(function () { if (ink.parentNode) ink.parentNode.removeChild(ink); }, 560);
    }
    document.addEventListener('pointerdown', ripple, { passive: true });

    /* ---------- coach marks ---------- */
    var STEPS = [
        { sel: '.search', title: 'البحث', text: 'اكتب أول حرفين من اسم الزبونة وهتلاقيها على طول.' },
        { sel: '.micbtn', title: 'المايك', text: 'أو دوس هنا واتكلم بدل ما تكتب.' },
        { sel: '.stats', title: 'عدّاد المتجر', text: 'كام اسم وكام كونتينر عندك دلوقتي.' },
        { sel: '.nav a[data-nav="containers"]', title: 'الكونتينرات', text: 'تدوس على أي كونتينر تشوف الأسماء اللي جواه.' },
        { sel: '.nav a[data-nav="log"]', title: 'السجل', text: 'كل إضافة أو نقل أو حذف بيتسجّل هنا.' },
        { sel: '.nav a[data-nav="sync"]', title: 'المزامنة', text: 'كود المتجر بيربط موبايل تاني، فتشوف نفس الأسماء.' },
        { sel: '.nav a[data-nav="import"]', title: 'استيراد', text: 'تلزق أسماء كتير مرة واحدة وتحطها في كونتينر.' },
        { sel: '#addbtn', title: 'إضافة سريعة', text: 'زرار + تختار بيه الكونتينر وتلزق الأسماء.' },
        { sel: null, title: 'السحب', text: 'اسحب يمين أو شمال بين الصفحات، ومن حرف الشاشة ترجع للستة.' }
    ];

    var index = 0;
    var box = null;
    var tip = null;
    var hole = null;
    var onDone = null;

    function build() {
        if (box) return;
        box = document.createElement('div');
        box.className = 'coach';
        box.setAttribute('data-coach', '1');
        hole = document.createElement('div');
        hole.className = 'coach-hole';
        tip = document.createElement('div');
        tip.className = 'coach-tip';
        box.appendChild(hole);
        box.appendChild(tip);
        document.body.appendChild(box);
        box.addEventListener('click', function (event) {
            var act = event.target.getAttribute && event.target.getAttribute('data-coach-act');
            if (act === 'next') { index += 1; show(); }
            else if (act === 'skip') { stop(); }
        });
    }

    function place() {
        var step = STEPS[index];
        var target = step.sel ? document.querySelector(step.sel) : null;
        if (step.sel && !target) { index += 1; return show(); }
        if (target) {
            var r = target.getBoundingClientRect();
            if (r.bottom < 0 || r.top > window.innerHeight) {
                target.scrollIntoView({ block: 'center' });
                r = target.getBoundingClientRect();
            }
            var pad = 6;
            hole.style.display = 'block';
            hole.style.left = (r.left - pad) + 'px';
            hole.style.top = (r.top - pad) + 'px';
            hole.style.width = (r.width + pad * 2) + 'px';
            hole.style.height = (r.height + pad * 2) + 'px';
            var below = r.top < window.innerHeight / 2;
            tip.style.left = Math.max(12, Math.min(window.innerWidth - 12 - 280, r.left)) + 'px';
            tip.style.top = below ? (r.bottom + 14) + 'px' : Math.max(12, r.top - 14) + 'px';
            tip.style.transform = below ? 'none' : 'translateY(-100%)';
        } else {
            hole.style.display = 'none';
            tip.style.left = '50%';
            tip.style.top = '50%';
            tip.style.transform = 'translate(-50%, -50%)';
        }
        var last = index === STEPS.length - 1;
        tip.innerHTML = '<p class="coach-title">' + step.title + '</p>' +
            '<p class="coach-text">' + step.text + '</p>' +
            '<div class="coach-actions">' +
            '<span class="coach-count">' + (index + 1) + ' / ' + STEPS.length + '</span>' +
            '<button type="button" class="coach-skip" data-coach-act="skip">تخطي</button>' +
            '<button type="button" class="btn btn-primary coach-next" data-coach-act="next">' +
            (last ? 'تم' : 'التالي') + '</button></div>';
    }

    function show() {
        if (!box) return;
        if (index >= STEPS.length) { stop(); return; }
        place();
    }

    function start(done) {
        onDone = done || null;
        build();
        index = 0;
        document.body.classList.add('is-coach');
        show();
    }

    function stop() {
        if (box && box.parentNode) box.parentNode.removeChild(box);
        box = tip = hole = null;
        document.body.classList.remove('is-coach');
        if (onDone) { var fn = onDone; onDone = null; fn(); }
    }

    window.Coach = {
        start: start,
        stop: stop,
        isOpen: function () { return !!box; }
    };
}());
