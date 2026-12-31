// The browser's ambient light sensor (W3C Generic Sensor API). In Chrome,
// Edge and Opera it exists only after the user turns on the flag
// chrome://flags/#enable-generic-sensor-extra-classes.

export function browserName() {
  const ua = navigator.userAgent || "";
  const brands = (navigator.userAgentData && navigator.userAgentData.brands || []).map(b => b.brand);
  const ver = (re) => (ua.match(re) || [])[1] || "";
  if (/SamsungBrowser\//.test(ua)) return { name: "Samsung Internet " + ver(/SamsungBrowser\/([\d.]+)/), chromium: false, family: "samsung" };
  if (/EdgA?\//.test(ua)) return { name: "Edge " + ver(/EdgA?\/(\d+)/), chromium: true, family: "edge" };
  if (/OPR\//.test(ua)) return { name: "Opera " + ver(/OPR\/(\d+)/), chromium: true, family: "opera" };
  if (/Firefox\//.test(ua)) return { name: "Firefox " + ver(/Firefox\/(\d+)/), chromium: false, family: "firefox" };
  if (brands.includes("Chromium") || /Chrome\//.test(ua)) return { name: "Chrome " + ver(/Chrome\/(\d+)/), chromium: true, family: "chrome" };
  if (/Safari\//.test(ua)) return { name: "Safari " + ver(/Version\/([\d.]+)/), chromium: false, family: "safari" };
  return { name: "this browser", chromium: false, family: "other" };
}

/** What the light sensor can do here: {state, why}. state: available,
 *  flag-off, unsupported, insecure, denied, no-hardware, error. */
export async function probeSensor(timeoutMs = 4000) {
  if (!window.isSecureContext) return { state: "insecure", why: "The page is not on a secure (https) address, so the browser hides the sensor." };
  if (!("AmbientLightSensor" in window)) {
    const b = browserName();
    return b.chromium
      ? { state: "flag-off", why: `${b.name} has the light sensor switched off. Turn it on with the three steps above.` }
      : { state: "unsupported", why: `${b.name} cannot read the light sensor.` };
  }
  try {
    if (navigator.permissions) {
      const p = await navigator.permissions.query({ name: "ambient-light-sensor" }).catch(() => null);
      if (p && p.state === "denied") return { state: "denied", why: "Motion and light sensors are blocked for this site in the browser's site settings." };
    }
  } catch { /* query not supported: try the sensor itself */ }
  return new Promise((resolve) => {
    let s, done = false;
    const finish = (r) => { if (done) return; done = true; try { s && s.stop(); } catch {} resolve(r); };
    try {
      s = new AmbientLightSensor({ frequency: 2 });
      s.addEventListener("reading", () => finish({ state: "available", why: "" }));
      s.addEventListener("error", (e) => finish(errorState(e.error)));
      s.start();
      setTimeout(() => finish(s && s.activated ? { state: "available", why: "" } : { state: "error", why: "The sensor did not answer. It reports only when the light changes; try again." }), timeoutMs);
    } catch (e) { finish(errorState(e)); }
  });
}

function errorState(e) {
  const n = e && e.name;
  if (n === "NotAllowedError" || n === "SecurityError") return { state: "denied", why: "The browser did not allow the light sensor for this site." };
  if (n === "NotReadableError") return { state: "no-hardware", why: "The browser has the sensor turned on, but it cannot reach a light sensor on this device." };
  return { state: "error", why: (e && e.message) || "The light sensor reported an error." };
}

/** Starts the sensor. onReading(lux) per value; onError(message). Returns stop(). */
export function startSensor(onReading, onError) {
  const s = new AmbientLightSensor({ frequency: 5 });
  s.addEventListener("reading", () => { if (Number.isFinite(s.illuminance)) onReading(s.illuminance); });
  s.addEventListener("error", (e) => onError(errorState(e.error).why));
  s.start();
  return () => { try { s.stop(); } catch {} };
}
