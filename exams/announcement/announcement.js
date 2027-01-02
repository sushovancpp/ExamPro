// Temporary "new exam" announcement.
// To remove: delete the exams/announcement folder and its <script> line in index.html.
(function () {
  const SLIDES = ['Slide1.jpg', 'Slide2.jpg', 'Slide3.jpg', 'Slide4.jpg']; // names are case sensitive
  const MAX_IGNORES = 3;
  const KEY = 'exampro_announce_wbp_constable';
  const base = document.currentScript.src.replace(/[^/]*$/, '');

  const read = (store, key) => { try { return window[store].getItem(key); } catch (_) { return null; } };
  const write = (store, key, value) => { try { window[store].setItem(key, value); } catch (_) {} };

  const saved = read('localStorage', KEY);
  if (saved === 'checked' || Number(saved) >= MAX_IGNORES) return;
  if (read('sessionStorage', KEY)) return; // already ignored since the app was opened

  // Only photos that load are shown; with none, there is no popup
  Promise.all(SLIDES.map(name => new Promise(done => {
    const img = new Image();
    img.onload = () => done(img);
    img.onerror = () => done(null);
    img.alt = 'New exam announcement';
    img.src = base + name;
  }))).then(images => show(images.filter(Boolean)));

  function show(images) {
    if (!images.length) return;

    const style = document.createElement('style');
    style.textContent = `
      .an { position: fixed; inset: 0; z-index: 100; display: flex; align-items: center; justify-content: center;
            padding: 16px; background: rgba(0, 0, 0, 0.86); }
      .an-card { width: min(100%, 400px, calc((100dvh - 190px) * 0.8 + 26px)); min-width: 240px; padding: 12px;
                 border-radius: 22px; background: #111; border: 1px solid rgba(255, 255, 255, 0.14); }
      .an-track { display: flex; aspect-ratio: 4 / 5; overflow-x: auto; scroll-snap-type: x mandatory;
                  scrollbar-width: none; border-radius: 14px; background: #000; }
      .an-track::-webkit-scrollbar { display: none; }
      .an-track img { flex: 0 0 100%; width: 100%; height: 100%; object-fit: contain; scroll-snap-align: start; scroll-snap-stop: always; }
      .an-dots { display: flex; justify-content: center; gap: 7px; padding: 12px 0; }
      .an-dots i { width: 7px; height: 7px; border-radius: 99px; background: #48484a; cursor: pointer; transition: width 0.2s ease; }
      .an-dots i.on { width: 18px; background: #fff; }
      .an-actions { display: flex; gap: 10px; }
      .an-actions button { flex: 1; padding: 13px; border-radius: 14px; font: inherit; font-size: 15px; font-weight: 700; cursor: pointer;
                           background: transparent; color: #f5f5f7; border: 1px solid rgba(255, 255, 255, 0.18); }
      .an-actions button.an-ok { background: #f5f5f7; color: #000; border-color: #f5f5f7; }
    `;

    const box = document.createElement('div');
    box.className = 'an';
    box.setAttribute('role', 'dialog');
    box.setAttribute('aria-modal', 'true');
    box.setAttribute('aria-label', 'New exam announcement');
    box.innerHTML = `<div class="an-card">
        <div class="an-track"></div>
        <div class="an-dots">${images.map((_, i) => `<i class="${i ? '' : 'on'}"></i>`).join('')}</div>
        <div class="an-actions">
          <button type="button" class="an-ignore">Ignore</button>
          <button type="button" class="an-ok">I checked</button>
        </div>
      </div>`;

    const track = box.querySelector('.an-track');
    const dots = [...box.querySelectorAll('.an-dots i')];
    images.forEach(img => track.appendChild(img));

    track.addEventListener('scroll', () => {
      const index = Math.round(track.scrollLeft / track.clientWidth);
      dots.forEach((dot, i) => dot.classList.toggle('on', i === index));
    }, { passive: true });
    dots.forEach((dot, i) => dot.addEventListener('click', () =>
      track.scrollTo({ left: i * track.clientWidth, behavior: 'smooth' })));

    const close = () => { box.remove(); style.remove(); };
    box.querySelector('.an-ok').addEventListener('click', () => {
      write('localStorage', KEY, 'checked');
      close();
    });
    box.querySelector('.an-ignore').addEventListener('click', () => {
      write('localStorage', KEY, String(Number(read('localStorage', KEY)) + 1));
      write('sessionStorage', KEY, '1');
      close();
    });

    document.head.appendChild(style);
    document.body.appendChild(box);
  }
})();