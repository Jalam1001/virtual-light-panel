// Step graph of displayed lux against elapsed time (values hold until the next reading).
export function drawGraph(canvas, buf, endSeconds) {
  const dpr = window.devicePixelRatio || 1;
  const w = canvas.clientWidth, h = canvas.clientHeight;
  if (!w || !h) return;
  if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) { canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr); }
  const g = canvas.getContext("2d");
  g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.clearRect(0, 0, w, h);
  const L = 58, R = 24, T = 12, B = 30;
  const pw = w - L - R, ph = h - T - B;
  let vmax = 0;
  for (let i = 0; i < buf.size(); i++) vmax = Math.max(vmax, buf.value(i));
  const top = niceTop(vmax);
  const tEnd = Math.max(endSeconds, buf.size() ? buf.time(buf.size() - 1) : 0, 10);
  const x = (t) => L + (t / tEnd) * pw, y = (v) => T + ph - (v / top) * ph;
  g.font = "14px system-ui, sans-serif"; g.fillStyle = "#e9edf2"; g.strokeStyle = "#2a313b"; g.lineWidth = 1;
  for (let i = 0; i <= 4; i++) {
    const v = top * i / 4, yy = Math.round(y(v)) + .5;
    g.beginPath(); g.moveTo(L, yy); g.lineTo(L + pw, yy); g.stroke();
    g.textAlign = "right"; g.textBaseline = i === 0 ? "bottom" : "middle"; g.fillText(fmtAxis(v), L - 8, i === 0 ? yy - 2 : yy);
  }
  const step = niceStep(tEnd);
  g.textAlign = "center"; g.textBaseline = "top";
  for (let t = 0; t <= tEnd + 1e-9; t += step) {
    const xx = Math.round(x(t)) + .5;
    g.beginPath(); g.moveTo(xx, T); g.lineTo(xx, T + ph); g.stroke();
    g.textAlign = xx > L + pw - 20 ? "right" : t === 0 ? "left" : "center";
    g.fillText(clock(t), xx > L + pw - 20 ? L + pw + R - 2 : xx, T + ph + 6);
  }
  g.strokeStyle = "#9aa5b1"; g.lineWidth = 2;
  g.beginPath(); g.moveTo(L, T); g.lineTo(L, T + ph); g.lineTo(L + pw, T + ph); g.stroke();
  if (!buf.size()) return;
  g.strokeStyle = "#ffb547"; g.lineWidth = 3; g.lineJoin = "miter";
  g.beginPath();
  for (let i = 0; i < buf.size(); i++) {
    const xx = x(buf.time(i)), yy = y(buf.value(i));
    if (i === 0 || buf.breakBefore(i)) g.moveTo(xx, yy);
    else { g.lineTo(xx, y(buf.value(i - 1))); g.lineTo(xx, yy); }
  }
  g.stroke();
  const n = buf.size() - 1;
  g.fillStyle = "#ffb547"; g.beginPath(); g.arc(x(buf.time(n)), y(buf.value(n)), 4.5, 0, Math.PI * 2); g.fill();
}
function niceTop(v) {
  if (!(v > 0)) return 100;
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  for (const m of [1, 2, 2.5, 5, 10]) if (m * p >= v * 1.05) return m * p;
  return 10 * p;
}
function niceStep(t) { for (const s of [5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 14400]) if (t / s <= 5) return s; return 28800; }
function fmtAxis(v) { return v >= 10000 ? (v / 1000) + "k" : String(Math.round(v * 10) / 10); }
export function clock(s) {
  s = Math.max(0, Math.floor(s));
  const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, ss = s % 60;
  return h ? `${h}:${String(m).padStart(2, "0")}:${String(ss).padStart(2, "0")}` : `${m}:${String(ss).padStart(2, "0")}`;
}
