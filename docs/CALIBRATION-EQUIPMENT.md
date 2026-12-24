# Calibration equipment and the estimate without an instrument

Reference for Calibration > Estimate without an instrument (web app and Android app, v0.5.0). The same explanation is shown in both apps next to the estimate.

## What melanopic EDI is

Melanopic EDI (equivalent daylight illuminance, CIE S 026:2018) says how strongly a light acts on the eye's melanopsin cells, which set the body clock and suppress melatonin. It is given in lux of daylight that would have the same effect. Brown et al. 2022 (PLoS Biology, doi:10.1371/journal.pbio.3001571; records REC-MEL-DAYTIME, REC-MEL-EVENING, REC-MEL-SLEEP) recommend at least 250 lx during the day, at most 10 lx in the 3 hours before bed and at most 1 lx for sleep, measured at the eye.

## How the estimate is made

Melanopic EDI = melanopic DER × illuminance (CIE S 026). The melanopic DER is a factor that depends only on the light's mix of wavelengths; daylight (CIE D65) has a factor of exactly 1.

- Daylight: the factor is taken as 1 (the D65 reference). Real daylight varies with sky and time of day, which the estimate does not include.
- A colour on a screen: the core (`core/src/estimate.rs`) models the panel's red, green and blue light as three bands of light and works out the factor for the colour shown, using the CIE S 026 melanopic and V(λ) tables already in the core. The band positions and widths are not measured for any of the devices; they span a grid meant to cover typical LCD panels (blue LED with phosphor, broad green and red) and OLED panels (narrower bands): blue 445 to 465 nm, 20 to 35 nm wide; green 520 to 545 nm, 30 to 70 nm wide; red 610 to 635 nm, 20 to 60 nm wide. The amount of each band is solved so that the mixture has the colour sent to the screen (sRGB), using the analytic approximation of the CIE 1931 colour-matching functions by Wyman, Sloan and Shirley (2013, Journal of Computer Graphics Techniques 2(2)). Screens with and without colour management are both covered. The app shows the nominal value and the lowest and highest over the grid.
- Illuminance: typed in, or on Android read from the phone's light sensor (averaged over 2 seconds). Hold the phone where your eyes would be, its screen facing the light. A web page cannot read the light sensor in most browsers, so the web app takes a typed value.

Model results for full-brightness colours (factor: nominal, then range): white 0.95 (0.58 to 1.34); blue 5.8 (3.2 to 16.6); cyan 1.18 (0.75 to 2.12); green 0.69 (0.36 to 1.11); amber 0.30 (0.10 to 0.52); red 0.09 (0.002 to 0.29). These are model outputs, not measurements of any device.

## Why it is uncertain

- No spectrum of these screens has been measured, so the range covers typical panels, not one device's true value. A real screen can still fall outside it.
- Phone light sensors are not calibrated and read coloured light worst of all. That error is not part of the range shown.
- The estimate is a rough guide, for example to see whether an evening screen is far above or far below 10 lx. It is not saved as a measurement, does not change any device profile and is not used by the feasibility check, which keeps calibrated status separate.

## What would calibrate it

A spectrometer: an instrument that measures how much light arrives at each wavelength. Melanopic EDI is calculated from that full spectrum, so a plain lux meter or a colour sensor cannot do it exactly. It goes where your eyes would be, facing the panel. You show each colour on the tablet or phone and record the spectrum (Calibration > Measure, attach the spectrum file with the illuminance); the app then works out each device's real factor and brightness at that distance, and those replace the estimates.

Three levels of equipment:

1. Proper tool: a handheld lighting spectrometer. The [UPRtek MK350S Premium](https://www.uprtek.com/en/product/spectrometers/mk350s-premium) covers 380 to 780 nm and reports melanopic lux (manufacturer's page, read 2026-12-24). A Sekonic C-7000 SpectroMaster was used in this [worked example of melanopic EDI readings](https://tigoe.github.io/LightProjects/spectrometers/melanopic-edi-readings.html). These are professional meters.
2. Hobby option: the [Adafruit AS7341 10-Channel Light / Color Sensor Breakout](https://www.adafruit.com/products/4698) (product 4698) on an ESP32, which this project's firmware supports (Calibration > Sensor; `firmware/`). It has 10 broad colour channels rather than a full spectrum, so it gives a better estimate than a phone, not a true calibration.
3. Free option: a phone's light sensor with this estimate.

Prices were not checked; look them up before buying anything.

Not part of melanopic EDI, for completeness: the red and near-infrared protocols in the dataset are stated in mW/cm², which needs an optical power meter with a photodiode sensor covering those wavelengths (for example a Thorlabs S120C sensor, 400 to 1100 nm, on a Thorlabs power meter console), not a spectrometer. A display emits no near-infrared.
