// Tells the visitor what their own browser can do with the Lux Meter before they open the app.
(function () {
  var el = document.getElementById('check'), more = document.getElementById('check-more');
  var ua = navigator.userAgent || '';
  var chromium = /Chrome\//.test(ua) && !/SamsungBrowser\//.test(ua);
  if ('AmbientLightSensor' in window) {
    el.textContent = 'Your browser has the light sensor turned on. The web app\'s Lux Meter can read it.';
    el.className = 'big-line ok';
  } else if (chromium) {
    el.textContent = 'Your browser can read the light sensor once you turn it on (steps below).';
    el.className = 'big-line no';
    more.textContent = 'Until then, the web app\'s Lux Meter can use the camera estimate on Android, and the Android app reads the sensor directly.';
  } else {
    el.textContent = 'Your browser cannot read the light sensor.';
    el.className = 'big-line no';
    more.textContent = 'Use the Android app (APK), or Chrome on Android for the web app.';
  }
})();
