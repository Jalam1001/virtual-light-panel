// Small SVG charts for the calibration dashboard: line charts of measured
// points (with ±1 SD error bars) and bar charts of sensor channels. One y
// axis per chart, straight segments between measured points only (nothing
// fitted or extrapolated), a tooltip on hover or tap, and a data table for
// every chart.

const NS = 'http://www.w3.org/2000/svg';
// Series colours: a light's own colour where it has one, so the legend
// matches the screen; categorical slots (dark surface) for devices.
export const TARGET_COLORS = { red: '#eb6263', green: '#0aac23', blue: '#338ced', cyan: '#00a888', amber: '#d28e05', white: '#d9dee5', custom: '#e24d8b' };
export const SLOTS = ['#338ced', '#e76624', '#00a888', '#d28e05', '#e24d8b', '#0aac23', '#9887ef', '#eb6263'];
const DASHES = ['', '6 4', '2 4', '10 4 2 4'];

const svg = (tag, attrs = {}) => {
  const n = document.createElementNS(NS, tag);
  for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
  return n;
};

function niceTicks(lo, hi, count = 5) {
  if (!(hi > lo)) { const d = Math.abs(lo) || 1; lo -= d * 0.5; hi += d * 0.5; }
  const span = hi - lo;
  const step0 = span / count;
  const mag = 10 ** Math.floor(Math.log10(step0));
  const step = [1, 2, 2.5, 5, 10].map((k) => k * mag).find((s) => span / s <= count + 0.5);
  const start = Math.floor(lo / step) * step;
  const ticks = [];
  for (let v = start; v <= hi + step * 0.5; v += step) ticks.push(Math.round(v / step) * step);
  return { ticks, lo: ticks[0], hi: ticks[ticks.length - 1] };
}

export function fmt(v, digits = 3) {
  if (v === null || v === undefined || Number.isNaN(v)) return '—';
  const a = Math.abs(v);
  if (a !== 0 && (a < 0.001 || a >= 1e6)) return v.toExponential(digits - 1);
  return Number(v.toPrecision(digits + 1)).toLocaleString('en-US', { maximumFractionDigits: 6, useGrouping: false });
}

function tooltip(host) {
  let tip = host.querySelector('.chart-tip');
  if (!tip) { tip = document.createElement('div'); tip.className = 'chart-tip'; tip.hidden = true; host.append(tip); }
  return tip;
}

function table(headers, rows, caption) {
  const d = document.createElement('details');
  d.className = 'chart-table';
  const s = document.createElement('summary');
  s.textContent = 'Data table';
  const t = document.createElement('table');
  if (caption) { const c = document.createElement('caption'); c.textContent = caption; t.append(c); }
  const hr = document.createElement('tr');
  headers.forEach((h) => { const th = document.createElement('th'); th.textContent = h; hr.append(th); });
  t.append(hr);
  rows.forEach((r) => { const tr = document.createElement('tr'); r.forEach((v) => { const td = document.createElement('td'); td.textContent = v; tr.append(td); }); t.append(tr); });
  d.append(s, t);
  return d;
}

/**
 * Line chart. series: [{ name, color, dash, synthetic, points: [{ x, y, err, n, label }] }].
 * Points of a series are joined in x order by straight segments.
 */
export function lineChart(host, { series, xLabel, yLabel, xUnit = '', yUnit = '', empty = 'No measured points yet.', note = '' }) {
  host.replaceChildren();
  host.classList.add('chart');
  const pts = series.flatMap((s) => s.points);
  if (!pts.length) { const p = document.createElement('p'); p.className = 'hint'; p.textContent = empty; host.append(p); return; }
  const W = 640, H = 340, L = 64, R = 16, T = 16, B = 52;
  const xs = niceTicks(Math.min(0, ...pts.map((p) => p.x)), Math.max(...pts.map((p) => p.x)));
  const yMax = Math.max(...pts.map((p) => p.y + (p.err || 0)));
  const yMin = Math.min(0, ...pts.map((p) => p.y - (p.err || 0)));
  const ys = niceTicks(yMin, yMax);
  const sx = (x) => L + ((x - xs.lo) / (xs.hi - xs.lo)) * (W - L - R);
  const sy = (y) => T + (1 - (y - ys.lo) / (ys.hi - ys.lo)) * (H - T - B);
  const root = svg('svg', { viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': `${yLabel} against ${xLabel}` });
  const grid = svg('g', { class: 'grid' });
  for (const t of ys.ticks) {
    grid.append(svg('line', { x1: L, x2: W - R, y1: sy(t), y2: sy(t) }));
    const tx = svg('text', { x: L - 8, y: sy(t) + 4, 'text-anchor': 'end', class: 'tick' }); tx.textContent = fmt(t, 3); grid.append(tx);
  }
  for (const t of xs.ticks) {
    const tx = svg('text', { x: sx(t), y: H - B + 18, 'text-anchor': 'middle', class: 'tick' }); tx.textContent = fmt(t, 3); grid.append(tx);
  }
  grid.append(svg('line', { x1: L, x2: W - R, y1: sy(ys.lo), y2: sy(ys.lo), class: 'axis' }));
  const xl = svg('text', { x: (L + W - R) / 2, y: H - 10, 'text-anchor': 'middle', class: 'axis-label' }); xl.textContent = `${xLabel}${xUnit ? ` (${xUnit})` : ''}`;
  const yl = svg('text', { x: 14, y: (T + H - B) / 2, 'text-anchor': 'middle', class: 'axis-label', transform: `rotate(-90 14 ${(T + H - B) / 2})` }); yl.textContent = `${yLabel}${yUnit ? ` (${yUnit})` : ''}`;
  root.append(grid, xl, yl);
  const tip = tooltip(host);
  const marks = svg('g');
  series.forEach((s, si) => {
    const c = s.color || SLOTS[si % SLOTS.length];
    const sorted = [...s.points].sort((a, b) => a.x - b.x);
    if (sorted.length > 1) marks.append(svg('polyline', { points: sorted.map((p) => `${sx(p.x)},${sy(p.y)}`).join(' '), fill: 'none', stroke: c, 'stroke-width': 2, 'stroke-dasharray': s.dash || DASHES[0], 'stroke-linejoin': 'round' }));
    for (const p of sorted) {
      if (p.err) marks.append(svg('line', { x1: sx(p.x), x2: sx(p.x), y1: sy(p.y - p.err), y2: sy(p.y + p.err), stroke: c, 'stroke-width': 1.5 }));
      const dot = svg('circle', { cx: sx(p.x), cy: sy(p.y), r: 5, fill: c, stroke: '#161a20', 'stroke-width': 2 });
      const hit = svg('circle', { cx: sx(p.x), cy: sy(p.y), r: 14, fill: 'transparent', class: 'hit', tabindex: 0 });
      const show = () => {
        tip.textContent = `${s.name}${s.synthetic ? ' (SYNTHETIC)' : ''}: ${fmt(p.y, 4)} ${yUnit}${p.err ? ` ± ${fmt(p.err, 3)} SD` : ''}${p.n ? `, n = ${p.n}` : ''} at ${fmt(p.x, 4)} ${xUnit}${p.label ? ` · ${p.label}` : ''}`;
        tip.hidden = false;
        const box = host.getBoundingClientRect(), r = hit.getBoundingClientRect();
        tip.style.left = `${Math.min(box.width - 240, Math.max(0, r.left - box.left - 100))}px`;
        tip.style.top = `${Math.max(0, r.top - box.top - 54)}px`;
      };
      hit.addEventListener('pointerenter', show);
      hit.addEventListener('focus', show);
      hit.addEventListener('click', show);
      hit.addEventListener('pointerleave', () => { tip.hidden = true; });
      hit.addEventListener('blur', () => { tip.hidden = true; });
      marks.append(dot, hit);
    }
  });
  root.append(marks);
  const legend = document.createElement('ul');
  legend.className = 'legend';
  series.forEach((s, si) => {
    const li = document.createElement('li');
    const sw = document.createElement('span');
    sw.className = 'key';
    sw.style.borderTopColor = s.color || SLOTS[si % SLOTS.length];
    if (s.dash) sw.style.borderTopStyle = 'dashed';
    li.append(sw, `${s.name}${s.synthetic ? ' · SYNTHETIC' : ''}`);
    legend.append(li);
  });
  if (series.length > 1 || series.some((s) => s.synthetic)) host.append(legend);
  host.append(root);
  if (note) { const p = document.createElement('p'); p.className = 'hint'; p.textContent = note; host.append(p); }
  host.append(table([xLabel + (xUnit ? ` (${xUnit})` : ''), 'Series', yLabel + (yUnit ? ` (${yUnit})` : ''), 'SD', 'n'],
    series.flatMap((s) => s.points.map((p) => [fmt(p.x, 4), s.name + (s.synthetic ? ' (SYNTHETIC)' : ''), fmt(p.y, 5), p.err ? fmt(p.err, 4) : '—', p.n ?? '—']))));
}

/** Bar chart. bars: [{ label, value, err, color, note }]. */
export function barChart(host, { bars, yLabel, yUnit = '', note = '', empty = 'No data.' }) {
  host.replaceChildren();
  host.classList.add('chart');
  if (!bars.length || !bars.some((b) => Number.isFinite(b.value))) { const p = document.createElement('p'); p.className = 'hint'; p.textContent = empty; host.append(p); return; }
  const W = 640, H = 300, L = 64, R = 12, T = 14, B = 46;
  const vmax = Math.max(...bars.map((b) => (b.value || 0) + (b.err || 0)));
  const vmin = Math.min(0, ...bars.map((b) => b.value || 0));
  const ys = niceTicks(vmin, vmax);
  const sy = (y) => T + (1 - (y - ys.lo) / (ys.hi - ys.lo)) * (H - T - B);
  const bw = (W - L - R) / bars.length;
  const root = svg('svg', { viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': yLabel });
  for (const t of ys.ticks) {
    root.append(svg('line', { x1: L, x2: W - R, y1: sy(t), y2: sy(t), class: 'gridline' }));
    const tx = svg('text', { x: L - 8, y: sy(t) + 4, 'text-anchor': 'end', class: 'tick' }); tx.textContent = fmt(t, 3); root.append(tx);
  }
  const tip = tooltip(host);
  bars.forEach((b, i) => {
    const x = L + i * bw + 3, w = Math.max(4, bw - 6);
    const v = Number.isFinite(b.value) ? b.value : 0;
    const y0 = sy(Math.max(0, v)), y1 = sy(Math.min(0, v));
    const rect = svg('rect', { x, y: y0, width: w, height: Math.max(1, y1 - y0), rx: 4, fill: b.color || SLOTS[0], tabindex: 0 });
    const show = () => { tip.textContent = `${b.label}: ${fmt(b.value, 4)} ${yUnit}${b.err ? ` ± ${fmt(b.err, 3)} SD` : ''}${b.note ? ` · ${b.note}` : ''}`; tip.hidden = false; tip.style.left = `${Math.min(400, x * (host.clientWidth / W))}px`; tip.style.top = '0px'; };
    rect.addEventListener('pointerenter', show); rect.addEventListener('focus', show); rect.addEventListener('click', show);
    rect.addEventListener('pointerleave', () => { tip.hidden = true; });
    root.append(rect);
    if (b.err) root.append(svg('line', { x1: x + w / 2, x2: x + w / 2, y1: sy(v - b.err), y2: sy(v + b.err), stroke: '#e9edf2', 'stroke-width': 1.5 }));
    const tx = svg('text', { x: x + w / 2, y: H - B + 18, 'text-anchor': 'middle', class: 'tick' }); tx.textContent = b.label; root.append(tx);
  });
  const yl = svg('text', { x: 14, y: (T + H - B) / 2, 'text-anchor': 'middle', class: 'axis-label', transform: `rotate(-90 14 ${(T + H - B) / 2})` }); yl.textContent = `${yLabel}${yUnit ? ` (${yUnit})` : ''}`;
  root.append(yl);
  host.append(root);
  if (note) { const p = document.createElement('p'); p.className = 'hint'; p.textContent = note; host.append(p); }
  host.append(table(['Channel', yLabel + (yUnit ? ` (${yUnit})` : ''), 'SD', 'Note'], bars.map((b) => [b.label, fmt(b.value, 5), b.err ? fmt(b.err, 4) : '—', b.note || ''])));
}
