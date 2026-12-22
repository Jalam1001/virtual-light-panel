# Testing on the Samsung Galaxy Tab A9+ (SM-X210)

Everything is done in Chrome (or Samsung Internet) on the tablet. No terminal is needed.

1. Open https://jalam1001.github.io/virtual-light-panel/ . The header should read v0.2.0 · online.
2. Set the tablet's own brightness to a comfortable level (the web app can't change it).
3. Light Panel: pick L.01 Daylight, tap Start. The screen should fade up over about 3 seconds to a uniform white and go full screen.
4. Tap once: controls appear (time left, −, +, Pause, STOP). They hide again after 5 seconds.
5. Tap Pause: the screen goes dark and the timer stops. Tap Resume: light fades back.
6. Tap − and +: brightness changes smoothly, never above the limit in Settings.
7. Double-tap anywhere: the session ends at once. Check it appears under Session history.
8. Repeat Start and STOP for each of the six modes. L.05 and L.06 show an "Experimental" notice.
9. L.03 Sunrise: set Rise time to 2 minutes and watch it rise from black through orange to white.
10. Save a preset, close the tab, reopen the site: the preset is still there.
11. Offline: after one visit, turn on Airplane mode and reload. The app should still load and run.
12. Optional: Chrome menu → Add to home screen, then open it from the home screen.

## Android app (v0.2.0)

Done on the tablet itself, with no terminal and no computer. Do one step at a time and note what you see.

1. Open https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk in Chrome (or tap **Download the APK** in the web app's Settings). Open the downloaded file and allow installs from Chrome when Android asks. Install.
2. Open **Virtual Light Panel**. It opens on Light Panel, with six sections in a rail on the left (landscape). The header reads v0.2.0.
3. Calibration: the **Native capabilities** card lists each capability as Available or Not supported, and **Device characteristics** shows Samsung SM-X210, Android 16, the resolution, refresh rate, ambient light in lux, battery and thermal status.
4. Light Panel: pick L.01 Daylight, turn on **Set the screen brightness for the session**, set Hardware brightness to 40 %, tap **Start**. The screen goes full screen (no status or navigation bar) and fades up over about 3 seconds.
5. Tap once: the controls show time left, battery and thermal status, Light − / +, Screen − / +, Pause and STOP. Tap Screen +: the screen gets brighter while Light stays the same. Tap Light +: the colour gets brighter while Screen stays the same.
6. Tap **STOP**. The app comes back and the screen returns to the brightness you had before. The session appears under Session history.
7. Start again and press the **Home** button (or lock the tablet). The light stops at once; when you come back the session shows "interrupted" and the brightness is back to normal.
8. Start again and **double-tap** the light: it stops at once. Start again and use **Back**: it stops at once.
9. Repeat Start and STOP for each of the six modes. L.05 and L.06 show the Experimental notice.
10. Calibration → Measurement mode: pick Red, set Hardware brightness 60 %, Software intensity 50 %, Duration 10 s, tap **Review and start measurement**. The dialog lists the settings; tap **Start full screen**. The screen shows steady red and the measurement ends by itself after 10 seconds.
11. The record opens: type an instrument, a reading (for example 123 lux), a distance and a note, then **Save record**.
12. Experiments → **Share CSV**: the Android share sheet opens. Send it to yourself (Gmail, Drive or Files) and check it opens in a spreadsheet. Try **Save JSON file** too.
13. Airplane mode on: the app still opens and every mode still runs.
