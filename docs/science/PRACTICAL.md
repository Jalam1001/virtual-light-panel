# Practical implementation: what each kind of hardware can and cannot do (dataset light-biology 1.0.0)

This page answers PRD section 8 from the records in the dataset and from the app's own rules. It gives requirements and limits, not recommendations. The twelve real applications, each with its evidence, published parameters, the hardware that can deliver it and its limits, are in [APPLICATIONS.md](APPLICATIONS.md) and in both apps under Protocols > Recommendations > Real applications. No record here is approved as guidance, and feasibility is not efficacy.

Three rules apply everywhere:

- A longer exposure never makes up for too little irradiance or the wrong wavelength. The feasibility check compares each parameter on its own (core/src/feasibility.rs), and nothing in the dataset says that time can replace intensity.
- Consumer displays emit only visible light (about 400 to 750 nm). Ultraviolet and infrared protocols are not achievable on any display.
- Until a device is calibrated (Calibration), its irradiance, illuminance and melanopic EDI at the eye are unavailable, so every display comparison ends in "insufficient measurement data". No device profile in this release has measurements.

## Natural sunlight (HW-DAYLIGHT)

- Circadian: Brown et al. 2022 recommend daylight first to reach at least 250 lux melanopic EDI at the eye during the day (REC-MEL-DAYTIME). Wright et al. 2013 (camping, n = 8) report earlier and better aligned melatonin timing under the natural light-dark cycle.
- Myopia: He et al. 2015 (cluster randomized trial) added a 40-minute outdoor class each school day; light was not measured, so no dose is recorded.
- Ultraviolet: sunlight carries UVB and UVA. Previtamin D3 synthesis depends on UVB (MacLaughlin 1982, laboratory). IARC classifies solar radiation as carcinogenic to humans, and ICNIRP limits apply (REC-ICNIRP-UV). Rhodes 2010 (n = 120) and Felton 2016 (n = 16) used simulated UK summer sunlight three times a week for 6 weeks; their doses are in standard erythema doses, which the format does not store as numbers, so they are kept as text. Felton 2016 also measured low-level DNA damage from the same exposures. No self-exposure dose is recommended.
- Limit: no app can reproduce daylight; its dose at the eye or skin varies with place, season, time and weather and must be measured.

## Smartphones and tablets (HW-DISPLAY-TAB-A9-PLUS, HW-DISPLAY-ONEPLUS-8-PRO, HW-DISPLAY-GALAXY-S26, HW-TABLET-STUDY)

- Evening use: controlled studies show that tablet and e-reader light in the evening suppresses or delays melatonin (Wood 2013, Chang 2015) and that the melanopic content, not colour or brightness alone, drives the effect (Schöllhorn 2023: about 5 to 150 lux melanopic EDI at 60 cm, 3.5 h before bed).
- What a display can attempt: visible-light protocols at ordinary viewing levels, such as daytime melanopic light (L.01, L.02), evening amber (L.04) or low-level green (L.05). Whether a given phone or tablet reaches a protocol's level at the stated distance is unknown until it is measured.
- Limits: whether a display's red output reaches the irradiance used in the red-light studies (8 to 40 mW/cm2 at 670 nm) is unknown until it is measured; near-infrared and ultraviolet are not emitted at all; eye-directed protocols are never run.

## Computer monitors (HW-DISPLAY-MONITOR)

- Same physics as phones and tablets: visible light only, values unavailable until measured. A monitor's larger area and fixed distance can make measurement more repeatable, but no monitor has been measured here.

## Dedicated visible-light equipment (HW-LIGHT-BOX, HW-GREEN-LED-STRIP, HW-ROOM-LIGHTING, HW-BLUE-BLOCKING-GLASSES)

- Bright light therapy trials used 10,000 lux white light boxes for 30 minutes in the morning (Lam 2016, Terman 1998 and 2001), with clinical screening; side effects include hypomania (CI-BRIGHT-LIGHT-THERAPY).
- Green light studies used 525 nm LED strips at 4 to 100 lux, 1 to 2 hours a day, in a dark room, at 1 to 2 m (Martin 2021 migraine and fibromyalgia, preliminary, n = 29 and 21).
- Amber blue-blocking glasses for 2 to 3 hours before bed were tested in insomnia and in volunteers (Shechter 2018, Burkhart 2009).
- Dawn simulators (HW-DAWN-SIMULATOR) rise from darkness to 100 to 250 lux over the 30 to 90 minutes before waking (Avery 2001, Terman 2006, Danilenko 2015, Gabel 2013 and 2015). The app's Sunrise mode (L.03) follows the idea, but its light at the eye is unmeasured.
- Skin and acne lamps (HW-SKIN-LIGHT, HW-ACNE-LIGHT): mixed 415 and 660 nm light 15 minutes daily (Papageorgiou 2000) and large-area red and near-infrared light twice a week (Wunsch 2014), used close to the skin; a 31-trial review grades LED therapy B for acne (Jagdeo 2018).
- Limit: the illuminance a light box states holds only at its specified distance.

## Red-light panels (HW-RED-LED)

- Published non-ocular use: 670 nm at 40 mW/cm2 for 15 minutes on 800 cm2 of the upper back at 400 mm before a glucose load (Powner 2024, n = 15 plus 15 placebo; 27.7 % smaller rise).
- Published eye-directed use (670 nm, about 8 mW/cm2, 3 minutes, morning; Shinhmar 2021) is recorded as research only and is high risk; the app never runs it (CI-NO-OCULAR-PBM).
- Requirements: a measured irradiance at the stated distance and area, and the stated wavelength. Heat and thermal limits apply at high power (REC-ICNIRP-SKIN-THERMAL). Photobiomodulation shows a biphasic dose response (Huang 2009): more is not better.

## Near-infrared equipment (HW-NIR-LED, HW-TRANSCRANIAL-LED, HW-PBM-LASER)

- Published protocols: 850 nm LED panel on the back (Jeffery 2025, n small), transcranial 1064 nm laser at 250 mW/cm2 (Barrett 2013; value from the authors' 2014 article), transcranial 633/870 nm LEDs at 22.2 mW/cm2 and 13 J/cm2 per placement for 18 sessions (Naeser 2014, case series), and intra-oral red lasers in the MASCC/ISOO guideline for oral mucositis prevention (Zadik 2019, clinical use only).
- Limits: no display emits near-infrared. Near-infrared gives no visual warning; ICNIRP eye limits apply (REC-ICNIRP-IR-EYE, CI-IR-EYE). Laser protocols are clinician-directed.

## Specialized ultraviolet equipment (HW-PHOTOTHERAPY-UV, HW-UVA-SOURCE, HW-FAR-UVC-222, HW-GERMICIDAL-254)

- Recorded only as published research and clinical practice: NB-UVB and PUVA phototherapy for psoriasis under medical supervision (Elmets 2019; dosing not extracted), UVA and blood pressure (Liu 2014, 20 J/cm2), far-UVC 222 nm disinfection and skin studies (Buonanno 2020, Fukui 2020, Eadie 2021), the hazards of germicidal 254 nm lamps (Sengillo 2021, ICNIRP 2020), and small human eye studies of 222 nm lamps in occupied rooms (Kousha 2023, n = 37; Sugihara 2024, n = 5; Sugihara 2025, n = 4, 36 months). Newborn jaundice is treated with blue LED light around 475 nm (Kemper 2022, HW-NEONATAL-PHOTOTHERAPY), and NB-UVB is dosed from a minimal erythema dose test under the British guideline (Goulden 2022).
- The app has no ultraviolet functions and recommends no ultraviolet self-treatment (CI-NO-UV-SELF-TREATMENT).

## Longer-wave infrared and heat (HW-FIR-EMITTER, HW-FIR-SAUNA, HW-SAUNA)

- Far-infrared emitters (3 to 25 um) held 25 cm over a dialysis fistula for 40 minutes three times a week improved fistula patency (Chen 2022 randomized trial; Wan 2017 meta-analysis), in hospital settings.

- Published: Waon far-infrared dry sauna at 60 C for 15 minutes daily for 10 days in advanced heart failure (Tei 2016; 6-minute walk improved, BNP did not differ), and observational associations of frequent Finnish sauna use with lower cardiovascular mortality (Laukkanen 2015). These are heat exposures, not defined optical doses.

## How this connects to calibration

The Protocols > Device feasibility screen compares each protocol's reported wavelength, amount and duration with a device profile's measured values. Once Javed measures the Tab A9+ or the OnePlus 8 Pro (Calibration > Measurement mode), the same records will show per-parameter results without any change to the dataset.
