// Timing and gesture constants from Android Ui.java and MainActivity.java.
export const apple = 'cubic-bezier(.32,.72,0,1)';
const accelerate = 'cubic-bezier(.333,0,.667,.333)';
const decelerate = 'cubic-bezier(.333,.667,.667,1)';
const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

export function enter(node, { direction = 0, delay = 0, sheetRow = false } = {}) {
  for (const animation of node.getAnimations()) {
    if (animation.id === 'entrance') animation.cancel();
  }
  if (reduced()) return;
  const start = sheetRow ? 'translateY(16px)' : direction
    ? `translate(${direction * 44}px, 8px) scale(.985)`
    : 'translateY(22px) scale(.97)';
  node.animate([{ opacity: 0, transform: start }, { opacity: 1, transform: 'none' }], {
    id: 'entrance', duration: sheetRow ? 360 : direction ? 480 : 420, delay, easing: apple, fill: 'backwards'
  });
}

const frequency = Math.sqrt(12.5 ** 2 - 5 ** 2);
const springAt = t => 1 - Math.exp(-5 * t) * (Math.cos(frequency * t) + 5 / frequency * Math.sin(frequency * t));
export const spring = t => springAt(t) / springAt(1);

export function installPressFeedback() {
  const presses = new Map();
  const animations = new WeakMap();
  document.addEventListener('pointerdown', event => {
    const node = event.target.closest('button:not([data-tab], .sheet-handle, #date-list button), .lesson:not(.talks)');
    if (!node || node.disabled || event.button !== 0 || reduced()) return;
    for (const animation of node.getAnimations()) {
      if (animation.id === 'entrance') animation.finish();
    }
    const style = getComputedStyle(node);
    const from = { scale: style.scale, opacity: style.opacity };
    animations.get(node)?.cancel();
    animations.set(node, node.animate([from, { scale: .93, opacity: .8 }], { duration: 80, easing: decelerate, fill: 'forwards' }));
    presses.set(event.pointerId, node);
  });
  function release(event) {
    const node = presses.get(event.pointerId);
    if (!node) return;
    presses.delete(event.pointerId);
    const style = getComputedStyle(node);
    const scale = parseFloat(style.scale) || 1;
    const opacity = Number(style.opacity);
    animations.get(node)?.cancel();
    if (reduced()) return;
    // Sample Android's damped oscillator for Web Animations, including its overshoot.
    const frames = Array.from({ length: 61 }, (_, i) => {
      const progress = spring(i / 60);
      return { scale: scale + (1 - scale) * progress, opacity: opacity + (1 - opacity) * progress };
    });
    animations.set(node, node.animate(frames, { duration: 460 }));
  }
  for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) document.addEventListener(type, release);
}

export function dockPosition(point, cell, count) {
  const center = point / cell - .5;
  const index = Math.max(0, Math.min(count - 1, Math.ceil(center - .5)));
  const left = Math.max(0, Math.min(count - 1, center)) * cell;
  const offset = Math.min(.5, Math.abs(left - index * cell) / cell);
  const width = cell * (1 + offset * .44);
  const edge = Math.max(0, Math.min(count * cell - width, left - (width - cell) / 2));
  const u = (edge + width / 2 - count * cell / 2) / ((count - 1) * cell / 2);
  return { index, left: edge, width, x: 6 * u, y: 2 * u * u };
}

export function installDock(dock, tabs, navigate) {
  const row = dock.querySelector('.dock-row');
  const pill = row.querySelector('.dock-pill');
  let pointer = null;
  let selected = 0;
  let hover = 0;
  function tint(index) {
    hover = index;
    tabs.forEach((tab, i) => tab.toggleAttribute('data-highlight', i === index));
  }
  function position(left, width) {
    pill.style.left = `${left}%`;
    pill.style.width = `${width}%`;
  }
  function select(index, instant = false) {
    selected = index;
    if (pointer !== null) return;
    dock.classList.toggle('dock-instant', instant);
    tint(index);
    position(index * 100 / tabs.length, 100 / tabs.length);
    if (instant) {
      // Commit the starting position before enabling transitions again.
      pill.getBoundingClientRect();
      dock.classList.remove('dock-instant');
    }
  }
  function follow(event) {
    const bounds = row.getBoundingClientRect();
    const { index, left, width, x, y } = dockPosition(event.clientX - bounds.left, bounds.width / tabs.length, tabs.length);
    tint(index);
    position(left / bounds.width * 100, width / bounds.width * 100);
    if (!reduced()) dock.style.transform = `translate(${x}px, ${y}px)`;
  }
  row.addEventListener('pointerdown', event => {
    if (event.button !== 0 || pointer !== null) return;
    pointer = event.pointerId;
    row.setPointerCapture(pointer);
    dock.classList.add('dock-dragging');
    follow(event);
  });
  row.addEventListener('pointermove', event => {
    if (event.pointerId === pointer) follow(event);
  });
  function end(event) {
    if (event.pointerId !== pointer) return;
    const target = event.type === 'pointerup' ? hover : selected;
    pointer = null;
    dock.classList.remove('dock-dragging');
    dock.style.transform = '';
    select(target);
    if (event.type === 'pointerup') navigate(tabs[target]);
  }
  for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) row.addEventListener(type, end);
  return select;
}

export const shouldDismissSheet = (distance, velocity, height) => distance > height * .24 || velocity > 1100;

export function installDateSheet(dialog) {
  const panel = dialog.querySelector('.sheet-panel');
  const scrim = dialog.querySelector('.sheet-scrim');
  const list = panel.querySelector('#date-list');
  let panelMotion, scrimMotion;
  let closing = false;
  let gesture;
  let ignoreClick = false;
  const translate = y => `translateY(${y}px)`;

  function move(y, alpha, duration, fade, easing = apple) {
    const from = getComputedStyle(panel).transform;
    const opacity = Number(getComputedStyle(scrim).opacity);
    panelMotion?.cancel();
    scrimMotion?.cancel();
    panel.style.transform = translate(y);
    scrim.style.opacity = alpha;
    if (reduced()) return;
    panelMotion = panel.animate([{ transform: from }, { transform: translate(y) }], {
      duration, easing, endDelay: closing ? 10 : 0
    });
    const frames = Array.from({ length: 31 }, (_, i) => ({
      opacity: opacity + (alpha - opacity) * (1 - Math.cos(Math.PI * i / 30)) / 2
    }));
    scrimMotion = scrim.animate(frames, { duration: fade });
    return panelMotion.finished;
  }

  function open() {
    if (dialog.open) return;
    ignoreClick = false;
    dialog.showModal();
    list.scrollTop = 0;
    panel.style.transform = translate(panel.offsetHeight);
    scrim.style.opacity = 0;
    dialog.classList.remove('sheet-closing');
    move(0, 1, 440, 260);
    [...list.children].forEach((row, i) => enter(row, { sheetRow: true, delay: 120 + i * 28 }));
  }

  async function close() {
    if (closing || !dialog.open) return;
    closing = true;
    gesture = null;
    dialog.classList.add('sheet-closing');
    await move(panel.offsetHeight, 0, 220, 180, accelerate);
    dialog.close();
    closing = false;
  }
  dialog.addEventListener('cancel', event => { event.preventDefault(); void close(); });
  scrim.addEventListener('click', () => close());
  panel.querySelector('.sheet-handle').addEventListener('click', () => close());
  panel.addEventListener('click', event => {
    if (closing || ignoreClick && event.detail) {
      event.stopPropagation();
      ignoreClick = false;
    }
  }, true);

  function start(event, y) {
    if (closing || gesture) return;
    ignoreClick = false;
    if (event.target.closest('#date-list') && list.scrollTop > 0) return;
    gesture = { start: y, y, time: event.timeStamp, velocity: 0, distance: 0, active: false };
  }
  function drag(event, y) {
    if (!gesture) return;
    const distance = y - gesture.start;
    if (!gesture.active && distance < -8) { gesture = null; return; }
    const elapsed = event.timeStamp - gesture.time;
    if (elapsed > 0) {
      const speed = (y - gesture.y) / elapsed * 1000;
      gesture.velocity = gesture.velocity ? (gesture.velocity + speed) / 2 : speed;
      gesture.y = y;
      gesture.time = event.timeStamp;
    }
    if (!gesture.active && distance <= 8) return;
    if (!event.cancelable && !gesture.active) { gesture = null; return; }
    if (event.cancelable) event.preventDefault();
    gesture.active = true;
    gesture.distance = Math.max(0, distance);
    if (reduced()) return;
    panelMotion?.cancel();
    scrimMotion?.cancel();
    panel.style.transform = translate(gesture.distance);
    scrim.style.opacity = Math.max(0, 1 - gesture.distance / panel.offsetHeight);
  }
  function end(event, cancelled) {
    const swipe = gesture;
    gesture = null;
    if (!swipe?.active) return;
    ignoreClick = true;
    const velocity = event.timeStamp - swipe.time < 100 ? swipe.velocity : 0;
    if (!cancelled && shouldDismissSheet(swipe.distance, velocity, panel.offsetHeight)) void close();
    else move(0, 1, 300, 220);
  }
  panel.addEventListener('touchstart', event => {
    if (event.touches.length === 1) start(event, event.touches[0].clientY);
    else end(event, true);
  }, { passive: true });
  panel.addEventListener('touchmove', event => drag(event, event.touches[0].clientY), { passive: false });
  panel.addEventListener('touchend', event => end(event, false));
  panel.addEventListener('touchcancel', event => end(event, true));
  panel.addEventListener('pointerdown', event => {
    if (event.pointerType === 'mouse' && event.button === 0) start(event, event.clientY);
  });
  window.addEventListener('pointermove', event => {
    if (event.pointerType === 'mouse') drag(event, event.clientY);
  });
  window.addEventListener('pointerup', event => {
    if (event.pointerType === 'mouse') end(event, false);
  });
  window.addEventListener('pointercancel', event => {
    if (event.pointerType === 'mouse') end(event, true);
  });
  return { open, close };
}
