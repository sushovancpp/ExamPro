// Temporary "new exam" announcement.
// To remove: delete the exams/announcement folder and its <script> line in index.html.
(function () {
  const ANNOUNCE_ID = 'wbp_constable_v1'; // Change this ID to show a future announcement
  const KEY = `exampro_announce_${ANNOUNCE_ID}`;
  const SLIDES = ['Slide1.jpg', 'Slide2.jpg', 'Slide3.jpg', 'Slide4.jpg']; // Case-sensitive
  const base = document.currentScript ? document.currentScript.src.replace(/[^/]*$/, '') : 'exams/announcement/';

  const read = (key) => { try { return localStorage.getItem(key); } catch (_) { return null; } };
  const write = (key, val) => { try { localStorage.setItem(key, val); } catch (_) {} };

  // Permanently disabled once dismissed via either button
  if (read(KEY)) return;

  // Preload slides; only show popup if at least one image loads
  Promise.all(
    SLIDES.map((name) => new Promise((done) => {
      const img = new Image();
      img.onload = () => done(img);
      img.onerror = () => done(null);
      img.alt = 'New exam announcement';
      img.draggable = false;
      img.src = base + name;
    }))
  ).then((images) => {
    const valid = images.filter(Boolean);
    if (valid.length) show(valid);
  });

  function show(images) {
    let current = 0;
    const total = images.length;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    const style = document.createElement('style');
    style.textContent = `
      .an-backdrop {
        position: fixed; inset: 0; z-index: 9999;
        display: flex; align-items: center; justify-content: center;
        padding: 16px;
        background: rgba(0, 0, 0, 0.82);
        backdrop-filter: blur(12px); -webkit-backdrop-filter: blur(12px);
        opacity: 0; transition: opacity 0.25s ease;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      }
      .an-backdrop.an-open { opacity: 1; }

      .an-card {
        width: min(100%, 390px, calc((100dvh - 170px) * 0.8 + 24px));
        min-width: 260px;
        padding: 12px;
        border-radius: 24px;
        background: #0a0a0a;
        border: 1px solid rgba(255, 255, 255, 0.14);
        box-shadow: 0 24px 60px rgba(0, 0, 0, 0.75);
        transform: scale(0.94) translateY(10px);
        transition: transform 0.28s cubic-bezier(0.22, 1, 0.36, 1);
      }
      .an-backdrop.an-open .an-card { transform: scale(1) translateY(0); }

      .an-stage { position: relative; border-radius: 16px; overflow: hidden; background: #000; }

      .an-badge {
        position: absolute; top: 10px; right: 10px; z-index: 2;
        padding: 4px 10px; border-radius: 999px;
        background: rgba(0, 0, 0, 0.65);
        backdrop-filter: blur(8px); -webkit-backdrop-filter: blur(8px);
        border: 1px solid rgba(255, 255, 255, 0.15);
        color: #f5f5f7; font-size: 12px; font-weight: 600; letter-spacing: 0.04em;
        pointer-events: none;
      }

      .an-track {
        display: flex; aspect-ratio: 4 / 5;
        overflow-x: auto; scroll-snap-type: x mandatory;
        scrollbar-width: none; -webkit-overflow-scrolling: touch;
      }
      .an-track::-webkit-scrollbar { display: none; }
      .an-track img {
        flex: 0 0 100%; width: 100%; height: 100%;
        object-fit: contain; scroll-snap-align: start; scroll-snap-stop: always;
        user-select: none;
      }

      .an-nav {
        position: absolute; top: 50%; transform: translateY(-50%); z-index: 2;
        width: 34px; height: 34px; border-radius: 50%;
        display: flex; align-items: center; justify-content: center;
        background: rgba(0, 0, 0, 0.55);
        backdrop-filter: blur(6px); -webkit-backdrop-filter: blur(6px);
        border: 1px solid rgba(255, 255, 255, 0.16);
        color: #fff; font-size: 18px; line-height: 1; cursor: pointer;
        opacity: 0; transition: opacity 0.2s ease, background 0.15s ease;
      }
      .an-stage:hover .an-nav { opacity: 1; }
      .an-nav:hover { background: rgba(255, 255, 255, 0.18); }
      .an-nav:disabled { opacity: 0 !important; pointer-events: none; }
      .an-prev { left: 10px; }
      .an-next { right: 10px; }

      .an-dots { display: flex; justify-content: center; gap: 6px; padding: 12px 0; }
      .an-dots i {
        width: 6px; height: 6px; border-radius: 99px;
        background: #3a3a3c; cursor: pointer;
        transition: width 0.22s ease, background 0.22s ease;
      }
      .an-dots i.on { width: 20px; background: #ffffff; }

      .an-actions { display: flex; gap: 10px; margin-top: ${total > 1 ? '0' : '12px'}; }
      .an-actions button {
        flex: 1; padding: 13px 14px; border-radius: 14px;
        font: inherit; font-size: 14px; font-weight: 600; cursor: pointer;
        transition: transform 0.12s ease, opacity 0.15s ease, background 0.15s ease;
      }
      .an-actions button:active { transform: scale(0.97); }
      .an-ignore {
        background: #141414; color: #a1a1a6;
        border: 1px solid rgba(255, 255, 255, 0.12);
      }
      .an-ignore:hover { color: #fff; border-color: rgba(255, 255, 255, 0.25); }
      .an-ok {
        background: #ffffff; color: #000000;
        border: 1px solid #ffffff;
      }
      .an-ok:hover { opacity: 0.9; }
    `;

    const box = document.createElement('div');
    box.className = 'an-backdrop';
    box.setAttribute('role', 'dialog');
    box.setAttribute('aria-modal', 'true');
    box.setAttribute('aria-label', 'New exam announcement');

    box.innerHTML = `
      <div class="an-card">
        <div class="an-stage">
          ${total > 1 ? `<div class="an-badge">1 / ${total}</div>` : ''}
          ${total > 1 ? `<button type="button" class="an-nav an-prev" aria-label="Previous slide" disabled>&#8249;</button>` : ''}
          <div class="an-track"></div>
          ${total > 1 ? `<button type="button" class="an-nav an-next" aria-label="Next slide">&#8250;</button>` : ''}
        </div>
        ${total > 1 ? `<div class="an-dots">${images.map((_, i) => `<i class="${i ? '' : 'on'}"></i>`).join('')}</div>` : ''}
        <div class="an-actions">
          <button type="button" class="an-ignore">Ignore</button>
          <button type="button" class="an-ok">I Updated</button>
        </div>
      </div>
    `;

    const track = box.querySelector('.an-track');
    const dots = [...box.querySelectorAll('.an-dots i')];
    const badge = box.querySelector('.an-badge');
    const prevBtn = box.querySelector('.an-prev');
    const nextBtn = box.querySelector('.an-next');

    images.forEach((img) => track.appendChild(img));

    const updateUI = (index) => {
      current = Math.max(0, Math.min(total - 1, index));
      dots.forEach((dot, i) => dot.classList.toggle('on', i === current));
      if (badge) badge.textContent = `${current + 1} / ${total}`;
      if (prevBtn) prevBtn.disabled = current === 0;
      if (nextBtn) nextBtn.disabled = current === total - 1;
    };

    const goTo = (index) => {
      const target = Math.max(0, Math.min(total - 1, index));
      track.scrollTo({ left: target * track.clientWidth, behavior: 'smooth' });
      updateUI(target);
    };

    track.addEventListener('scroll', () => {
      if (!track.clientWidth) return;
      updateUI(Math.round(track.scrollLeft / track.clientWidth));
    }, { passive: true });

    dots.forEach((dot, i) => dot.addEventListener('click', () => goTo(i)));
    if (prevBtn) prevBtn.addEventListener('click', () => goTo(current - 1));
    if (nextBtn) nextBtn.addEventListener('click', () => goTo(current + 1));

    const dismiss = (reason) => {
      write(KEY, reason); // Permanently disables this announcement for the user
      document.removeEventListener('keydown', onKey);
      document.body.style.overflow = prevOverflow;
      box.classList.remove('an-open');
      setTimeout(() => { box.remove(); style.remove(); }, 250);
    };

    const onKey = (e) => {
      if (e.key === 'ArrowRight') goTo(current + 1);
      else if (e.key === 'ArrowLeft') goTo(current - 1);
      else if (e.key === 'Escape') dismiss('escaped');
    };

    box.querySelector('.an-ignore').addEventListener('click', () => dismiss('ignored'));
    box.querySelector('.an-ok').addEventListener('click', () => dismiss('updated'));
    document.addEventListener('keydown', onKey);

    document.head.appendChild(style);
    document.body.appendChild(box);
    requestAnimationFrame(() => box.classList.add('an-open'));
  }
})();