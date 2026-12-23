# Measurement procedure (v0.3.0)

How to characterise a display's light output with the Virtual Light Panel and
an external instrument. The app shows a steady, uniform colour; the
instrument measures it; you type (or import) the readings. Nothing here is
exposure advice: the distances are measurement distances only.

## 1. What you need

- The device under test (for example the Galaxy Tab A9+, Galaxy S26 or
  OnePlus 8 Pro) with the Android app, or the web app in a browser.
- An instrument: a lux meter, a radiometer (irradiance), a luminance meter, a
  spectroradiometer, or the optional ESP32 + AS7341 sensor
  ([firmware/README.md](../firmware/README.md)). Record its make, model,
  serial number and calibration status (traceable certificate, factory
  calibration with a stated accuracy, uncalibrated or unknown).
- A ruler or tape measure, and a stand that holds the instrument still.
- A dark room, or at least one with steady lighting.

## 2. Set up

1. Charge the device, or keep it on the charger, and let it run for 10 minutes
   so the display reaches a steady temperature.
2. Turn off automatic brightness, night light, eye comfort, adaptive colour
   and any battery saver. They change the output during a measurement.
3. In the app, open Calibration, Measure. Choose the device, the colour, the
   hardware brightness (Android) and the software intensity, and the duration.
   In a browser the hardware brightness can't be set or read: set it by hand
   and record it in the form, or leave it as not recorded.
4. Place the instrument's detector at the screen centre, facing the screen
   squarely (normal incidence), at the measurement distance from the screen
   surface. Enter the distance, orientation and angle in the app.
5. With the screen off (or the colour black), take a background reading. Enter
   it as "Background, display off".

## 3. Measure

1. Press "Review and start measurement", check the settings, and start. The
   light fades in over 3 seconds and then stays steady for the duration. Wait
   until the instrument reading settles before writing it down.
2. Take several readings (three or more). The app computes the mean, standard
   deviation, coefficient of variation and a 95 % confidence interval; a single
   reading shows no spread.
3. When the light ends, the reading form opens. Enter the readings, separated
   by commas, with their quantity and unit, provenance (Measured), and the
   uncertainty of one reading if the instrument states one. Add a spectrum
   file (wavelength in nm, value) if you have one, and say whether it is
   absolute (W/(m² nm)) or relative, and whether the spectrometer has a valid
   spectral calibration.
4. Save. To enter readings without showing the light (for example, measured
   another way), use "Enter readings without showing the light".

## 4. Distance and brightness runs

Calibration, Distance and brightness run plans a series: each light, at each
level (hardware brightness or software intensity), at each distance (default
5, 10, 20, 30 and 50 cm, or your own). For each step the app shows the light,
then opens the form with the step's settings filled in. The dashboard
(Experiments, Dashboard) plots the measured points against brightness and
against distance. No inverse-square law is assumed: a display is an extended
source, and the curve is whatever you measure. A falloff exponent is fitted to
the measured points for description only.

## 5. What the app calculates, and when

Each derived quantity is computed only from measured inputs with the
calibration information it needs; otherwise it shows Unavailable and says why.
Nothing is derived from RGB values, brightness settings or ordinary lux alone.

| Calculation | Needs |
|---|---|
| Energy density, J/cm² = mW/cm² × s ÷ 1000 | Irradiance from a calibrated radiometer (or a calibrated absolute spectrum) and a duration |
| Band irradiance, spectral fractions, 440–495 nm blue irradiance | An absolute spectrum from a calibrated spectroradiometer that covers the band |
| Melanopic EDI and DER (CIE S 026) | A calibrated absolute spectrum covering 380–780 nm, and the official CIE tables. The tables are not bundled in v0.3.0, so these stay Unavailable |
| Repeatability | Two or more readings |
| Device comparison | The same light, settings, distance and orientation on both devices, and measured values on both |

AS7341 counts are relative. The app shows raw counts, dark-corrected counts
and basic counts (counts ÷ gain ÷ integration time), but never irradiance.

## 6. Records and provenance

- Raw readings are kept as entered. Processed values (means, dark-corrected
  counts) and derived values (energy density and so on) are computed when
  shown and labelled as such.
- Every device profile value is Measured, Manufacturer-specified, Estimated or
  Unavailable, with its source. A profile stays "Calibration pending" until
  genuine measurements exist, and becomes "Validated" only when you record who
  validated it, when and how.
- Synthetic test fixtures (Experiments, Import and export) are made-up numbers
  for a fictional "Synthetic test device". They are labelled SYNTHETIC
  everywhere and never count as measurements of a real device.
- Export everything as JSON (complete) or CSV (one row per reading) from
  Experiments, Import and export. The formats are in
  [DATA-SCHEMAS.md](DATA-SCHEMAS.md).

## 7. Limits

- Browsers can't set or read hardware brightness, and may apply their own
  colour management. Use the Android app for controlled brightness.
- Ambient light sensors in phones are uncalibrated and recorded as such.
- The app does not make therapeutic recommendations.
