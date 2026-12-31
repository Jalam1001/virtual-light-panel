// CSV in the Android app's format (org.pocketlab.record.CsvFormat), plus a
// last column "source" (light_sensor or camera_estimate).
export const HEADER = "timestamp_local,unix_time_ms,elapsed_s,lux_raw,calibration_factor,lux_corrected,"
  + "cumulative_lux_hours,readings_in_interval,source";

/** Plain decimal with up to 4 decimals, no exponent, dot separator (as CsvFormat.number). */
export function number(v) {
  if (typeof v !== "number" || !Number.isFinite(v)) return "";
  let s = halfUp(v, 4);
  if (s.includes(".")) s = s.replace(/0+$/, "").replace(/\.$/, "");
  if (s === "-0") s = "0";
  return s;
}

/** Java's %.Nf: HALF_UP on the shortest decimal form of the double (Double.toString digits). */
function halfUp(v, digits) {
  const neg = v < 0 || Object.is(v, -0);
  let s = String(Math.abs(v));
  if (/e/i.test(s)) s = Math.abs(v).toFixed(Math.min(100, digits + 25)); // tiny or huge: exact expansion
  let [ip, fp = ""] = s.split(".");
  if (fp.length <= digits) return (neg ? "-" : "") + ip + (digits ? "." + fp.padEnd(digits, "0") : "");
  const up = fp.charCodeAt(digits) >= 53; // next digit >= 5
  let ds = (ip + fp.slice(0, digits)).split("").map(Number);
  if (up) {
    let i = ds.length - 1;
    while (i >= 0) { if (ds[i] === 9) { ds[i] = 0; i--; } else { ds[i]++; break; } }
    if (i < 0) ds.unshift(1);
  }
  const all = ds.join("");
  const intLen = all.length - digits;
  const out = all.slice(0, intLen) + (digits ? "." + all.slice(intLen) : "");
  return (neg ? "-" : "") + out;
}

export function fixed(v, digits) { return halfUp(v, digits); }

const pad = (n, w = 2) => String(n).padStart(w, "0");

/** ISO 8601 local time with UTC offset and milliseconds, like 2026-12-30T14:41:05.123-05:00. */
export function isoLocal(ms) {
  const d = new Date(ms);
  const off = -d.getTimezoneOffset();
  const sign = off >= 0 ? "+" : "-";
  const a = Math.abs(off);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}.${pad(d.getMilliseconds(), 3)}`
    + (off === 0 ? "Z" : `${sign}${pad(Math.floor(a / 60))}:${pad(a % 60)}`);
}

/** File name like LuxMeter_20261230_144105.csv (local time). */
export function fileName(ms) {
  const d = new Date(ms);
  return `LuxMeter_${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}_${pad(d.getHours())}${pad(d.getMinutes())}${pad(d.getSeconds())}.csv`;
}

export function row(unixMs, elapsedS, luxRaw, factor, cumulativeLuxHours, readings, source) {
  return `${isoLocal(unixMs)},${unixMs},${fixed(elapsedS, 3)},${number(luxRaw)},${number(factor)},`
    + `${number(luxRaw * factor)},${fixed(cumulativeLuxHours, 6)},${readings},${source}\n`;
}

const clean = (s) => String(s ?? "").replace(/[\r\n]/g, " ");
export function metadata(entries) { return entries.map(([k, v]) => `# ${clean(k)}: ${clean(v)}\n`).join(""); }

export function file(rec) { return metadata(rec.meta) + HEADER + "\n" + rec.rows.join(""); }
