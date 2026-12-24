#!/usr/bin/env python3
"""Builds data/knowledge/datasets/light-biology.json from the extraction files.

Inputs: research/light-biology/extraction/*.json (one file per research worker,
format in research/light-biology/extraction/BRIEF.md) and the curation tables
below (targets, mechanisms, conditions, hardware, recommendations and the
mapping of each extracted protocol and effect to them).

Rules applied here, so that nothing is invented:
- A value is "reported" only when the number appears in the quoted source
  text; otherwise it is "derived" and the provenance note quotes the text it
  was worked out from (or the formula the extractor gave).
- A value in a unit the format does not accept, or given only as words, is
  stored as unavailable and the source's own wording is kept in the record's
  notes ("Reported as ...").
- Missing parameters are unavailable (value null), never zero.

Run: python3 scripts/build-light-biology.py   (writes the dataset and a log)
"""
import glob
import json
import os
import re
import unicodedata
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import light_biology_round3 as R3  # noqa: E402
import light_biology_round4 as R4  # noqa: E402

ROOT = os.path.normpath(os.path.join(os.path.dirname(__file__), '..'))
EXT = os.path.join(ROOT, 'research', 'light-biology', 'extraction')
OUT = os.path.join(ROOT, 'data', 'knowledge', 'datasets', 'light-biology.json')
LOG = os.path.join(ROOT, 'research', 'light-biology', 'conversion-log.md')

DATASET_VERSION = '1.2.0'
TODAY = '2026-12-24'
VIS = ['violet_blue', 'green', 'yellow_amber', 'red']
REGIONS = ['UVC', 'UVB', 'UVA', 'violet_blue', 'green', 'yellow_amber', 'red', 'NIR_IRA', 'longwave_IR']

VER_SOURCE = {'status': 'source_verified', 'reviewed_by': 'Literature extraction by Claude (AI assistant); not a scientific review',
              'reviewed_at': TODAY}
VER_CURATED = {'status': 'unreviewed', 'note': 'Classification record written for this dataset from the cited sources; awaiting scientific review.'}
PROV = {'prepared_by': 'Claude (AI assistant) for Virtual Light Panel v0.5.0, audited for v0.5.1', 'source': 'research/light-biology/extraction', 'method': 'Fetched source pages; values copied only where stated'}

log = []


def L(msg):
    log.append(msg)


# ---------------------------------------------------------------- curation

TARGETS = {
    'TGT-IPRGC-MELANOPSIN': ('Intrinsically photosensitive retinal ganglion cells (melanopsin)', 'circadian_neuroendocrine', 'Retinal ganglion cells containing melanopsin; their input drives circadian entrainment, melatonin suppression and alerting responses. The CIE S 026 melanopic quantities weight light by this receptor.', ['violet_blue', 'green']),
    'TGT-CIRCADIAN-CLOCK': ('Central circadian clock (suprachiasmatic nucleus) and melatonin rhythm', 'circadian_neuroendocrine', 'The circadian timing system, measured in the cited studies through melatonin onset and rhythm.', VIS),
    'TGT-RETINA-MOOD': ('Light at the eye acting on mood (pathway not established)', 'nervous', 'Bright light therapy is delivered through the eyes; the cited trials measure mood, not the pathway.', VIS),
    'TGT-RETINA-CONES': ('Retinal cone photoreceptors and cone-driven pathways', 'visual', 'Cone photoreceptors and the retinal and thalamic pathways they drive (colour contrast, photophobia).', VIS),
    'TGT-RETINA-PHOTORECEPTOR-MITO': ('Photoreceptor mitochondria', 'visual', 'Mitochondria of retinal photoreceptors, proposed by the cited studies as the site of 670 nm effects.', ['red', 'NIR_IRA']),
    'TGT-RETINA-HAZARD': ('Retina (photoreceptors and retinal pigment epithelium) as a site of light injury', 'visual', 'Site of photochemical (blue-light) and thermal retinal injury addressed by exposure limits and case reports.', ['violet_blue', 'red', 'NIR_IRA']),
    'TGT-EYE-GROWTH': ('Eye growth and refraction (axial length, choroid)', 'visual', 'Axial elongation of the eye and refractive development in children (myopia).', VIS),
    'TGT-CORNEA': ('Cornea and conjunctiva', 'visual', 'Anterior eye tissues that absorb ultraviolet and far infrared radiation (photokeratitis, thermal injury).', ['UVC', 'UVB', 'UVA', 'longwave_IR']),
    'TGT-LENS': ('Crystalline lens', 'visual', 'Lens of the eye; chronic high infrared exposure is associated with cataract.', ['UVA', 'NIR_IRA', 'longwave_IR']),
    'TGT-PAIN-VISUAL': ('Visual-pathway-dependent pain modulation', 'nervous', 'Pain modulation that depends on light reaching the eyes (green light studies); the human pathway is not established.', ['green']),
    'TGT-SKIN-EPIDERMIS': ('Skin epidermis', 'skin', 'Outer skin layer: previtamin D3 synthesis, erythema, ultraviolet damage and phototherapy.', ['UVC', 'UVB', 'UVA']),
    'TGT-SKIN-DERMIS': ('Skin dermis (fibroblasts, collagen)', 'skin', 'Dermal fibroblasts and connective tissue: photoaging, infrared A responses.', ['UVA', 'NIR_IRA']),
    'TGT-SKIN-NO-VASCULAR': ('Skin nitric oxide stores and blood pressure', 'cardiovascular', 'Nitric oxide related species stored in skin that UVA can mobilise into the circulation.', ['UVA']),
    'TGT-NEONATAL-BILIRUBIN': ('Bilirubin in the skin and superficial capillaries of newborns', 'metabolic', 'Target of neonatal phototherapy.', ['violet_blue']),
    'TGT-ORAL-MUCOSA': ('Oral mucosa', 'other', 'Lining of the mouth; site of oral mucositis during cancer therapy.', ['red', 'NIR_IRA']),
    'TGT-DENTAL-PULP': ('Dental pulp and dental stem cells (latent TGF-beta1)', 'cellular', 'Dental pulp tissue and stem cells; latent TGF-beta1 in the extracellular matrix.', ['NIR_IRA']),
    'TGT-CORTEX': ('Cerebral cortex reached through the scalp', 'nervous', 'Cortical regions under transcranial light placements (prefrontal and other regions).', ['red', 'NIR_IRA']),
    'TGT-DOPAMINERGIC': ('Midbrain dopaminergic neurons', 'nervous', 'Neurons lost in Parkinson\'s disease; studied in MPTP mice and in human pilot studies.', ['red', 'NIR_IRA']),
    'TGT-MITOCHONDRIA-CCO': ('Mitochondria (cytochrome c oxidase)', 'cellular', 'Mitochondrial respiratory chain; cytochrome c oxidase is the proposed photoacceptor for red and near-infrared light.', ['red', 'NIR_IRA']),
    'TGT-SYSTEMIC-GLUCOSE': ('Blood glucose regulation', 'metabolic', 'Whole-body glucose handling, measured after an oral glucose load.', ['red']),
    'TGT-BODY-OPTICS': ('Light transmission through body tissues', 'other', 'Penetration of long-wavelength light through skin, bone and organs.', ['red', 'NIR_IRA']),
    'TGT-PERIPHERAL-NERVE': ('Peripheral nerves (small-diameter fibres)', 'nervous', 'Small nociceptive nerve fibres.', ['red', 'NIR_IRA']),
    'TGT-NECK-MSK': ('Neck musculoskeletal tissues', 'musculoskeletal', 'Muscles, joints and soft tissues of the neck.', ['red', 'NIR_IRA']),
    'TGT-CARDIO-THERMAL': ('Cardiovascular system under whole-body heat', 'cardiovascular', 'Cardiovascular responses to sauna and far-infrared heat; the exposure is thermal, not a defined waveband.', ['longwave_IR']),
    'TGT-MICROBES': ('Bacteria, fungi and viruses (environment, air, skin surface)', 'other', 'Microorganisms inactivated by 405 nm and far-UVC light; not a human tissue.', ['UVC', 'violet_blue']),
    'TGT-WHOLE-BODY-SUN': ('Whole body under habitual sun exposure', 'other', 'Population exposure to sunlight (skin and eyes), studied observationally.', ['UVB', 'UVA'] + VIS + ['NIR_IRA']),
    'TGT-ACNE': ('Pilosebaceous units and acne lesions', 'skin', 'Skin sites of acne vulgaris treated with blue and red light in the cited trials.', ['violet_blue', 'red']),
    'TGT-WOUND': ('Chronic wounds (diabetic foot ulcers)', 'skin', 'Wound bed of chronic ulcers treated with low-level light as an adjunct.', ['red', 'NIR_IRA']),
    'TGT-AVF': ('Arteriovenous fistula vessels in hemodialysis', 'cardiovascular', 'Surgically created vein-artery connection used for dialysis; far-infrared emitters are placed over it during treatment.', ['longwave_IR']),
}

MECHS = {
    'MEC-MELANOPSIN-NONVISUAL': ('Melanopsin phototransduction driving non-visual responses', 'ipRGC melanopsin absorbs mainly short-wavelength (blue) light and signals to the circadian clock and other brain areas; responses scale with melanopic irradiance (CIE S 026).', ['TGT-IPRGC-MELANOPSIN', 'TGT-CIRCADIAN-CLOCK'], ['BRAINARD2001', 'BROWN2022', 'CIES026-2018', 'SCHOLLHORN2023']),
    'MEC-MELATONIN-SUPPRESSION': ('Light-induced suppression and delay of pineal melatonin', 'Evening and night light at the eye suppresses melatonin and delays its onset, with larger effects at higher melanopic light levels and longer exposures.', ['TGT-IPRGC-MELANOPSIN', 'TGT-CIRCADIAN-CLOCK'], ['GOOLEY2011', 'WOOD2013', 'CHANG2015', 'SCHOLLHORN2023']),
    'MEC-CIRCADIAN-PHASE': ('Circadian phase shifting by timed light', 'Morning light advances and evening light delays circadian timing; the cited trials time light to the melatonin rhythm.', ['TGT-CIRCADIAN-CLOCK'], ['TERMAN2001', 'WRIGHT2013']),
    'MEC-CCO-PHOTOACCEPTOR': ('Cytochrome c oxidase photoacceptor (mitochondrial respiration)', 'Red and near-infrared photons are absorbed by cytochrome c oxidase, changing the redox state of the respiratory chain; proposed outcomes include nitric oxide release, more respiration and ATP. Largely from cellular and animal work.', ['TGT-MITOCHONDRIA-CCO'], ['KARU1999', 'HAMBLIN2017']),
    'MEC-BIPHASIC-DOSE': ('Biphasic dose response in photobiomodulation', 'Low doses of red/NIR light can stimulate while higher doses have no effect or inhibit; more is not better.', ['TGT-MITOCHONDRIA-CCO'], ['HUANG2009']),
    'MEC-TGFB-ACTIVATION': ('Light-generated ROS activating latent TGF-beta1', 'Near-infrared laser light generates reactive oxygen species that oxidise latent TGF-beta1 and release the active growth factor (animal and laboratory work).', ['TGT-DENTAL-PULP'], ['ARANY2014']),
    'MEC-NERVE-BLOCK': ('Conduction block in small nerve fibres', 'Red/NIR light can slow or block conduction in small-diameter fibres, proposed as an analgesic mechanism.', ['TGT-PERIPHERAL-NERVE'], ['BUZZA2024']),
    'MEC-PHOTOCHEMICAL-RETINAL': ('Photochemical (blue-light) retinal injury', 'Short-wavelength light can injure the retina photochemically; ICNIRP limits weight exposure by the blue-light hazard function B(lambda), which peaks at 435-440 nm.', ['TGT-RETINA-HAZARD'], ['ICNIRP2013']),
    'MEC-THERMAL-INJURY': ('Thermal injury from absorbed radiation', 'Absorbed infrared and intense visible radiation heats tissue (skin burns, corneal and lens injury, cataract with chronic exposure).', ['TGT-LENS', 'TGT-CORNEA', 'TGT-RETINA-HAZARD'], ['ICNIRP2013']),
    'MEC-PREVITAMIN-D3': ('UVB photolysis of 7-dehydrocholesterol to previtamin D3', 'UVB in the skin converts 7-dehydrocholesterol to previtamin D3; the spectral character of the light changes the yield.', ['TGT-SKIN-EPIDERMIS'], ['MACLAUGHLIN1982']),
    'MEC-UV-PHOTODAMAGE': ('Ultraviolet photodamage of skin and eye', 'Acute ultraviolet effects (erythema, photokeratitis) and chronic effects (photoaging, skin cancer); ICNIRP weights acute hazard with S(lambda), peaking at 270 nm.', ['TGT-SKIN-EPIDERMIS', 'TGT-SKIN-DERMIS', 'TGT-CORNEA'], ['ICNIRP2004', 'FISHER2002', 'IARC55-1992']),
    'MEC-CUTANEOUS-NO': ('Mobilisation of skin nitric oxide stores by UVA', 'UVA releases nitric oxide related species stored in skin, independently of nitric oxide synthase in the cited study, lowering blood pressure.', ['TGT-SKIN-NO-VASCULAR'], ['LIU2014']),
    'MEC-PORPHYRIN-PDI': ('Photoexcitation of microbial porphyrins (405 nm)', 'Violet-blue light at about 405 nm excites endogenous porphyrins in bacteria, producing reactive oxygen species that kill them.', ['TGT-MICROBES'], ['MACLEAN2009', 'MACLEAN2014']),
    'MEC-FAR-UVC': ('Far-UVC (222 nm) microbial inactivation with limited skin penetration', '222 nm light inactivates microbes; the cited authors state it is absorbed in the outer dead skin layer, so skin effects are small at the doses tested.', ['TGT-MICROBES', 'TGT-SKIN-EPIDERMIS'], ['BUONANNO2020', 'FUKUI2020', 'EADIE2021']),
    'MEC-CONE-PHOTOPHOBIA': ('Cone-driven signals in migraine photophobia', 'In migraine, green light produced the smallest cone-driven retinal and cortical responses and the least headache intensification of the colours tested.', ['TGT-RETINA-CONES', 'TGT-PAIN-VISUAL'], ['NOSEDA2016']),
    'MEC-OPIOID-ANTINOCICEPTION': ('Visually mediated endogenous opioid antinociception (rats)', 'In rats, green light reduced pain behaviour; the effect was blocked by opaque contact lenses and by naloxone, pointing to a visual input and endogenous opioids.', ['TGT-PAIN-VISUAL'], ['IBRAHIM2017']),
    'MEC-IRA-MITO-RETROGRADE': ('Infrared A induction of MMP-1 through mitochondrial signalling', 'Infrared A raised matrix metalloproteinase-1 in human skin through mitochondrial reactive oxygen species; topical antioxidants reduced it.', ['TGT-SKIN-DERMIS'], ['SCHROEDER2008']),
    'MEC-THERMAL-CARDIO': ('Cardiovascular responses to whole-body heat (proposed)', 'Repeated heat exposure is proposed to act through vasodilation and neurohumoral changes; not established by the cited studies.', ['TGT-CARDIO-THERMAL'], ['TEI2016WAON', 'LAUKKANEN2015']),
    'MEC-NIR-PENETRATION': ('Deep tissue penetration of red and near-infrared light', 'Long wavelengths are weakly absorbed by tissue and can pass through the body; sunlight near-infrared was measured after passing through the human thorax.', ['TGT-BODY-OPTICS'], ['JEFFERY2025']),
    'MEC-FIR-TISSUE': ('Far-infrared absorption by tissue water (proposed vascular effects)', 'Far-infrared is absorbed by water in the outer tissue; reviews propose vasodilation and nitric oxide related effects beyond heating. Mechanism not established in humans.', ['TGT-AVF', 'TGT-CARDIO-THERMAL'], ['VATANSEVER2012']),
    'MEC-MITO-MELATONIN-HYPOTHESIS': ('Hypothesis: near-infrared drives mitochondrial melatonin production', 'Proposed, not tested: deep-penetrating near-infrared in sunlight stimulates melatonin synthesis in mitochondria.', ['TGT-MITOCHONDRIA-CCO'], ['ZIMMERMAN2019']),
}

CONDS = {
    'CON-CIRCADIAN-DISRUPTION': ('Circadian disruption and evening light exposure', 'OBJ-PREVENTION'),
    'CON-SLEEP-QUALITY': ('Sleep quality and sleep timing', 'OBJ-OPTIMIZATION'),
    'CON-INSOMNIA': ('Insomnia symptoms', 'OBJ-THERAPEUTIC'),
    'CON-DEMENTIA': ('Dementia (sleep, mood and agitation)', 'OBJ-THERAPEUTIC'),
    'CON-SAD': ('Seasonal affective disorder (winter depression)', 'OBJ-THERAPEUTIC'),
    'CON-MDD': ('Nonseasonal major depressive disorder', 'OBJ-THERAPEUTIC'),
    'CON-NEONATAL-JAUNDICE': ('Neonatal hyperbilirubinemia (infants 35 weeks or more)', 'OBJ-THERAPEUTIC'),
    'CON-MYOPIA': ('Myopia in children', 'OBJ-PREVENTION'),
    'CON-HOSPITAL-INFECTION': ('Environmental and airborne microbial contamination', 'OBJ-PREVENTION'),
    'CON-MIGRAINE': ('Migraine and migraine photophobia', 'OBJ-THERAPEUTIC'),
    'CON-FIBROMYALGIA': ('Fibromyalgia', 'OBJ-THERAPEUTIC'),
    'CON-PAIN': ('Acute and chronic pain', 'OBJ-THERAPEUTIC'),
    'CON-CARDIOVASCULAR': ('Cardiovascular disease and mortality', 'OBJ-PREVENTION'),
    'CON-HEART-FAILURE': ('Advanced chronic heart failure', 'OBJ-THERAPEUTIC'),
    'CON-PHOTOAGING': ('Skin photoaging', 'OBJ-PREVENTION'),
    'CON-ORAL-MUCOSITIS': ('Oral mucositis from cancer therapy', 'OBJ-THERAPEUTIC'),
    'CON-TBI': ('Chronic mild traumatic brain injury', 'OBJ-THERAPEUTIC'),
    'CON-PARKINSONS': ('Parkinson\'s disease', 'OBJ-THERAPEUTIC'),
    'CON-NECK-PAIN': ('Neck pain', 'OBJ-THERAPEUTIC'),
    'CON-AGEING-VISION': ('Age-related decline in retinal function', 'OBJ-OPTIMIZATION'),
    'CON-RETINAL-TOXICITY': ('Toxic retinal injury (methanol, animal model)', 'OBJ-THERAPEUTIC'),
    'CON-RETINAL-INJURY': ('Retinal light injury', 'OBJ-PREVENTION'),
    'CON-CATARACT': ('Cataract and anterior eye thermal injury', 'OBJ-PREVENTION'),
    'CON-PHOTOKERATITIS': ('Photokeratitis and ultraviolet eye injury', 'OBJ-PREVENTION'),
    'CON-SKIN-CANCER': ('Skin cancer', 'OBJ-PREVENTION'),
    'CON-VITAMIN-D': ('Vitamin D status', 'OBJ-OPTIMIZATION'),
    'CON-PSORIASIS': ('Psoriasis', 'OBJ-THERAPEUTIC'),
    'CON-BLOOD-PRESSURE': ('Blood pressure', 'OBJ-OPTIMIZATION'),
    'CON-GLUCOSE': ('Blood glucose after a meal', 'OBJ-OPTIMIZATION'),
    'CON-DENTAL-PULP': ('Exposed dental pulp (repair)', 'OBJ-THERAPEUTIC'),
    'CON-COGNITION': ('Attention, working memory and mood in healthy adults', 'OBJ-OPTIMIZATION'),
    'CON-MORTALITY': ('All-cause mortality', 'OBJ-PREVENTION'),
    'CON-ACNE': ('Acne vulgaris', 'OBJ-THERAPEUTIC'),
    'CON-DFU': ('Diabetic foot ulcer', 'OBJ-THERAPEUTIC'),
    'CON-AVF': ('Arteriovenous fistula maturation and patency in hemodialysis', 'OBJ-THERAPEUTIC'),
}

HW = {
    'HW-DAYLIGHT': ('Natural daylight (outdoors and through windows)', 'daylight', ['UVB', 'UVA'] + VIS + ['NIR_IRA', 'longwave_IR'], 'Broadband sunlight and skylight. Brown et al. 2022 say daylight should be used first to meet daytime melanopic levels. Outdoors it also carries ultraviolet and infrared, so skin and eye protection limits (ICNIRP) apply. Not reproducible by a display.', None),
    'HW-ROOM-LIGHTING': ('Indoor electric room lighting', 'lamp', VIS, 'Ceiling and room lamps as used in the cited studies (for example 4100 K fluorescent). Melanopic EDI at the eye depends on spectrum, level and geometry and has to be measured.', None),
    'HW-TABLET-STUDY': ('Self-luminous tablets and e-readers (as used in the studies)', 'consumer_display', VIS, 'Tablets and e-readers at full brightness in evening studies (Wood 2013, Chang 2015). Displays emit only visible light (about 400-750 nm). Light levels at the eye from the studies apply only to the devices and settings used there.', None),
    'HW-DISPLAY-TAB-A9-PLUS': ('Samsung Galaxy Tab A9+ (SM-X210)', 'consumer_display', VIS, 'Javed\'s tablet. Uses the app\'s device profile; every optical value is unavailable until it is calibrated, so feasibility shows insufficient data.', 'samsung-galaxy-tab-a9-plus'),
    'HW-DISPLAY-ONEPLUS-8-PRO': ('OnePlus 8 Pro', 'consumer_display', VIS, 'Javed\'s phone. Uses the app\'s device profile; optical values are unavailable until it is calibrated.', 'oneplus-8-pro'),
    'HW-DISPLAY-GALAXY-S26': ('Samsung Galaxy S26', 'consumer_display', VIS, 'Uses the app\'s device profile; optical values are unavailable until it is calibrated.', 'samsung-galaxy-s26'),
    'HW-DISPLAY-MONITOR': ('Computer monitor (generic profile)', 'consumer_display', VIS, 'Generic monitor profile. A monitor emits only visible light; its irradiance and melanopic EDI at the eye depend on model, brightness and distance and are unavailable until measured.', 'generic-monitor'),
    'HW-LIGHT-BOX': ('Bright light therapy box (about 10,000 lux at the eye)', 'lamp', VIS, 'Fluorescent or LED white light boxes with a diffusing screen and UV filter, as used in bright light therapy trials (Lam 2016, Terman 1998, 2001). The illuminance is only reached at the distance the device specifies.', None),
    'HW-BLUE-BLOCKING-GLASSES': ('Amber blue-blocking glasses', 'other', ['violet_blue'], 'Amber-tinted lenses worn in the evening to block short-wavelength light (Burkhart 2009, Shechter 2018). Filtering hardware, not a light source.', None),
    'HW-GANZFELD': ('Ganzfeld and monochromator stimulators (laboratory)', 'optical_instrument', VIS, 'Laboratory full-field stimulators used for action spectra and migraine photophobia studies.', None),
    'HW-GREEN-LED-STRIP': ('Green LED strip (about 525 nm)', 'led_panel', ['green'], 'Low-level green LED strips used at home in the Arizona migraine and fibromyalgia studies, with illuminance between 4 and 100 lux at the eye.', None),
    'HW-RED-LED': ('Red LED devices (630-670 nm)', 'led_panel', ['red'], 'LED torches, arrays and panels at 630-670 nm used in the 670 nm vision, glucose and animal studies. Irradiance at the target depends on distance and must be measured.', None),
    'HW-NIR-LED': ('Near-infrared LED panels (about 850 nm)', 'infrared_source', ['NIR_IRA'], 'Near-infrared LED panels such as the 850 nm ceiling panel in Jeffery et al. 2025. Not emitted by any display.', None),
    'HW-TRANSCRANIAL-LED': ('Transcranial red/near-infrared LED cluster heads and headsets', 'led_panel', ['red', 'NIR_IRA'], 'Medical LED cluster heads (Naeser 2014) and commercial headsets (Liebert 2021) applied to the scalp.', None),
    'HW-PBM-LASER': ('Photobiomodulation lasers (low-level lasers)', 'laser', ['red', 'NIR_IRA'], 'Clinical and research lasers (632.8-660 nm intra-oral, 810 nm, 1064 nm transcranial). Laser safety rules apply; use is clinician-directed in the cited protocols.', None),
    'HW-RLRL-DEVICE': ('Repeated low-level red light (RLRL) eye devices for myopia', 'laser', ['red'], 'Desktop devices that shine 650 nm light into the eyes. Outputs measured in Ostrin 2024 can exceed retinal exposure limits, and a case of retinal damage is reported (Liu 2023). The app never runs eye-directed protocols.', None),
    'HW-NEONATAL-PHOTOTHERAPY': ('Neonatal phototherapy units (narrow-band blue LED)', 'led_panel', ['violet_blue'], 'Medical phototherapy devices for newborn jaundice, used under clinical care (AAP 2022).', None),
    'HW-405-DECONTAMINATION': ('405 nm environmental decontamination lighting', 'led_panel', ['violet_blue'], 'Ceiling-mounted 405 nm systems (HINS-light) studied for hospital surface decontamination.', None),
    'HW-UVA-SOURCE': ('Broadband UVA lamps (research)', 'ultraviolet_source', ['UVA'], 'UVA fluorescent irradiation units used in laboratory studies (Liu 2014). Ultraviolet sources are outside what the app supports.', None),
    'HW-PHOTOTHERAPY-UV': ('Clinical ultraviolet phototherapy (NB-UVB, PUVA)', 'ultraviolet_source', ['UVB', 'UVA'], 'Dermatology phototherapy under medical supervision (Elmets 2019). Not a self-treatment device; the app has no ultraviolet functions.', None),
    'HW-FAR-UVC-222': ('Filtered krypton-chloride far-UVC lamps (222 nm)', 'ultraviolet_source', ['UVC'], 'Excimer lamps with filters studied for air and surface disinfection.', None),
    'HW-GERMICIDAL-254': ('Germicidal low-pressure mercury lamps (254 nm)', 'ultraviolet_source', ['UVC'], 'Conventional germicidal lamps. Direct exposure causes photokeratitis and erythema (ICNIRP 2020, Sengillo 2021).', None),
    'HW-FIR-SAUNA': ('Far-infrared dry sauna (Waon therapy)', 'infrared_source', ['longwave_IR'], 'Far-infrared heated dry sauna at 60 C used in Waon therapy trials (Tei 2016).', None),
    'HW-SAUNA': ('Traditional Finnish sauna', 'other', ['longwave_IR'], 'Hot-air sauna; heat exposure rather than a defined light source (Laukkanen 2015).', None),
    'HW-DAWN-SIMULATOR': ('Dawn simulators (bedside light that rises before waking)', 'lamp', VIS, 'Bedside lamps programmed to rise from darkness to about 100-300 lux at the eye before the alarm, as in the dawn simulation trials (Avery 2001, Terman 2006, Gabel 2013, Danilenko 2015).', None),
    'HW-SKIN-LIGHT': ('Large-area red and near-infrared skin light units', 'lamp', ['yellow_amber', 'red', 'NIR_IRA'], 'Full-body or partial-body polychromatic light units used in skin studies (Wunsch 2014). Output and spectrum vary by model.', None),
    'HW-ACNE-LIGHT': ('Blue and red light units for acne', 'lamp', ['violet_blue', 'red'], 'Lamps with blue (about 415 nm) and red (about 660 nm) output used in acne trials (Papageorgiou 2000).', None),
    'HW-FIR-EMITTER': ('Far-infrared emitters for hemodialysis access (5-25 um)', 'infrared_source', ['longwave_IR'], 'Ceramic far-infrared radiators held 20-25 cm above the fistula during dialysis (Wan 2017, Chen 2022). Medical use.', None),
    'HW-SOLAR-SIMULATOR': ('Solar simulators (research UV sources)', 'ultraviolet_source', ['UVB', 'UVA'], 'Lamps that reproduce the ultraviolet part of sunlight for controlled studies (Rhodes 2010, Felton 2016).', None),
}

# mapping of each extracted protocol (P) and effect (E): key:index -> target, mechanism, conditions, hardware, modes
M = {
    'SCHOLLHORN2023:P0': ('TGT-IPRGC-MELANOPSIN', None, ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'], ['HW-TABLET-STUDY'], ['L.04']),
    'SCHOLLHORN2023:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'], None, ['L.04']),
    'WOOD2013:P0': ('TGT-IPRGC-MELANOPSIN', None, ['CON-CIRCADIAN-DISRUPTION'], ['HW-TABLET-STUDY'], ['L.02', 'L.04']),
    # round 2
    'GOLDEN2005:P0': ('TGT-RETINA-MOOD', None, ['CON-SAD', 'CON-MDD'], ['HW-LIGHT-BOX'], ['L.01']),
    'GOLDEN2005:P1': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'SCHROEDER2008:P1': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], [], []),
    'AVERY2001:P0': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'AVERY2001:P1': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-LIGHT-BOX'], ['L.01']),
    'AVERY2001:P2': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'AVERY2001:E0': ('TGT-RETINA-MOOD', 'MEC-CIRCADIAN-PHASE', ['CON-SAD'], None, ['L.03']),
    'TERMAN2006:P0': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'TERMAN2006:P1': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'TERMAN2006:P2': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-LIGHT-BOX'], ['L.01']),
    'TERMAN2006:E0': ('TGT-RETINA-MOOD', 'MEC-CIRCADIAN-PHASE', ['CON-SAD'], None, ['L.03']),
    'GABEL2013:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-SLEEP-QUALITY'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'GABEL2013:P1': ('TGT-IPRGC-MELANOPSIN', None, ['CON-SLEEP-QUALITY'], [], ['L.02']),
    'GABEL2013:E0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-SLEEP-QUALITY'], None, ['L.03']),
    'GABEL2013:E1': ('TGT-CIRCADIAN-CLOCK', 'MEC-CIRCADIAN-PHASE', ['CON-SLEEP-QUALITY'], None, ['L.02']),
    'GABEL2015:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-COGNITION'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'GABEL2015:E0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-COGNITION'], None, ['L.03']),
    'DANILENKO2015:P0': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-DAWN-SIMULATOR'], ['L.03']),
    'DANILENKO2015:P1': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-LIGHT-BOX'], ['L.01']),
    'DANILENKO2015:E0': ('TGT-RETINA-MOOD', None, ['CON-SAD'], None, ['L.03']),
    'WUNSCH2014:P0': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], ['HW-SKIN-LIGHT'], ['L.06']),
    'WUNSCH2014:P1': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], ['HW-SKIN-LIGHT'], ['L.06']),
    'WUNSCH2014:P2': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], ['HW-SKIN-LIGHT'], ['L.06']),
    'WUNSCH2014:P3': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], ['HW-SKIN-LIGHT'], ['L.06']),
    'WUNSCH2014:E0': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], None, ['L.06']),
    'PAPAGEORGIOU2000:P0': ('TGT-ACNE', None, ['CON-ACNE'], ['HW-ACNE-LIGHT'], []),
    'PAPAGEORGIOU2000:P1': ('TGT-ACNE', None, ['CON-ACNE'], ['HW-ACNE-LIGHT'], []),
    'PAPAGEORGIOU2000:E0': ('TGT-ACNE', None, ['CON-ACNE'], None, []),
    'HUANG2021DFU:P0': ('TGT-WOUND', None, ['CON-DFU'], ['HW-PBM-LASER'], []),
    'HUANG2021DFU:E0': ('TGT-WOUND', None, ['CON-DFU'], None, []),
    'JAGDEO2018:P0': ('TGT-ACNE', None, ['CON-ACNE'], ['HW-ACNE-LIGHT'], []),
    'JAGDEO2018:P1': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], ['HW-SKIN-LIGHT'], ['L.06']),
    'JAGDEO2018:E0': ('TGT-SKIN-DERMIS', None, ['CON-ACNE', 'CON-PHOTOAGING'], None, []),
    'VATANSEVER2012:P0': ('TGT-AVF', None, ['CON-AVF'], ['HW-FIR-EMITTER'], []),
    'VATANSEVER2012:E0': ('TGT-AVF', 'MEC-FIR-TISSUE', ['CON-AVF'], None, []),
    'WAN2017:P0': ('TGT-AVF', None, ['CON-AVF'], ['HW-FIR-EMITTER'], []),
    'WAN2017:E0': ('TGT-AVF', 'MEC-FIR-TISSUE', ['CON-AVF'], None, []),
    'CHEN2022FIR:P0': ('TGT-AVF', None, ['CON-AVF'], ['HW-FIR-EMITTER'], []),
    'CHEN2022FIR:E0': ('TGT-AVF', 'MEC-FIR-TISSUE', ['CON-AVF'], None, []),
    'RHODES2010:P0': ('TGT-SKIN-EPIDERMIS', None, ['CON-VITAMIN-D'], ['HW-SOLAR-SIMULATOR'], []),
    'RHODES2010:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-PREVITAMIN-D3', ['CON-VITAMIN-D'], None, []),
    'FELTON2016:P0': ('TGT-SKIN-EPIDERMIS', None, ['CON-VITAMIN-D', 'CON-SKIN-CANCER'], ['HW-SOLAR-SIMULATOR'], []),
    'FELTON2016:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-UV-PHOTODAMAGE', ['CON-VITAMIN-D', 'CON-SKIN-CANCER'], None, []),
    'GOULDEN2022:P0': ('TGT-SKIN-EPIDERMIS', None, ['CON-PSORIASIS'], ['HW-PHOTOTHERAPY-UV'], []),
    'MINH2024:P0': ('TGT-SKIN-EPIDERMIS', None, ['CON-PSORIASIS'], ['HW-PHOTOTHERAPY-UV'], []),
    'MINH2024:P1': ('TGT-SKIN-EPIDERMIS', None, ['CON-PSORIASIS'], ['HW-PHOTOTHERAPY-UV'], []),
    'KOUSHA2023:P0': ('TGT-CORNEA', None, ['CON-HOSPITAL-INFECTION', 'CON-PHOTOKERATITIS'], ['HW-FAR-UVC-222'], []),
    'KOUSHA2023:E0': ('TGT-CORNEA', 'MEC-FAR-UVC', ['CON-PHOTOKERATITIS'], None, []),
    'SUGIHARA2024:P0': ('TGT-CORNEA', None, ['CON-PHOTOKERATITIS'], ['HW-FAR-UVC-222'], []),
    'SUGIHARA2024:E0': ('TGT-CORNEA', 'MEC-FAR-UVC', ['CON-PHOTOKERATITIS'], None, []),
    'SUGIHARA2025:P0': ('TGT-CORNEA', None, ['CON-PHOTOKERATITIS'], ['HW-FAR-UVC-222'], []),
    'SUGIHARA2025:E0': ('TGT-CORNEA', 'MEC-FAR-UVC', ['CON-PHOTOKERATITIS'], None, []),
    'WOOD2013:P1': ('TGT-IPRGC-MELANOPSIN', None, ['CON-CIRCADIAN-DISRUPTION'], ['HW-TABLET-STUDY'], ['L.02']),
    'WOOD2013:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.02', 'L.04']),
    'BRAINARD2001:P0': ('TGT-IPRGC-MELANOPSIN', None, [], ['HW-GANZFELD'], []),
    'BRAINARD2001:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELANOPSIN-NONVISUAL', [], None, ['L.02']),
    'GOOLEY2011:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-CIRCADIAN-DISRUPTION'], ['HW-ROOM-LIGHTING'], ['L.04']),
    'GOOLEY2011:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.04']),
    'CHANG2015:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'], ['HW-TABLET-STUDY'], ['L.04']),
    'CHANG2015:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'], None, ['L.04']),
    'FIGUEIRO2020:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-DEMENTIA'], ['HW-ROOM-LIGHTING'], ['L.01']),
    'FIGUEIRO2020:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-MELANOPSIN-NONVISUAL', ['CON-DEMENTIA'], None, ['L.01']),
    'MOOREEDE2023:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELANOPSIN-NONVISUAL', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.02', 'L.04']),
    'BONMATI2014:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.04']),
    'SHECHTER2018:P0': ('TGT-IPRGC-MELANOPSIN', None, ['CON-INSOMNIA'], ['HW-BLUE-BLOCKING-GLASSES'], ['L.04']),
    'SHECHTER2018:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-INSOMNIA'], None, ['L.04']),
    'BURKHART2009:P0': ('TGT-IPRGC-MELANOPSIN', None, ['CON-SLEEP-QUALITY'], ['HW-BLUE-BLOCKING-GLASSES'], ['L.04']),
    'BURKHART2009:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-SLEEP-QUALITY'], None, ['L.04']),
    'ICNIRP2013:E0': ('TGT-RETINA-HAZARD', 'MEC-PHOTOCHEMICAL-RETINAL', ['CON-RETINAL-INJURY'], None, ['L.02']),
    'BROWN2022:E0': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELANOPSIN-NONVISUAL', ['CON-SLEEP-QUALITY'], None, ['L.01', 'L.02']),
    'BROWN2022:E1': ('TGT-IPRGC-MELANOPSIN', 'MEC-MELATONIN-SUPPRESSION', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.04']),
    'GOLDEN2005:E0': ('TGT-RETINA-MOOD', None, ['CON-SAD', 'CON-MDD'], None, ['L.01']),
    'LAM2016:P0': ('TGT-RETINA-MOOD', None, ['CON-MDD'], ['HW-LIGHT-BOX'], ['L.01']),
    'LAM2016:E0': ('TGT-RETINA-MOOD', None, ['CON-MDD'], None, ['L.01']),
    'TERMAN1998:P0': ('TGT-RETINA-MOOD', None, ['CON-SAD'], ['HW-LIGHT-BOX'], ['L.01']),
    'TERMAN1998:E0': ('TGT-RETINA-MOOD', 'MEC-CIRCADIAN-PHASE', ['CON-SAD'], None, ['L.01']),
    'TERMAN2001:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-SAD'], ['HW-LIGHT-BOX'], ['L.01']),
    'TERMAN2001:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-CIRCADIAN-PHASE', ['CON-SAD'], None, ['L.01']),
    'TERMAN2005:E0': ('TGT-RETINA-MOOD', None, ['CON-SAD', 'CON-MDD'], None, ['L.01']),
    'KEMPER2022:P0': ('TGT-NEONATAL-BILIRUBIN', None, ['CON-NEONATAL-JAUNDICE'], ['HW-NEONATAL-PHOTOTHERAPY'], []),
    'KEMPER2022:E0': ('TGT-NEONATAL-BILIRUBIN', None, ['CON-NEONATAL-JAUNDICE'], None, []),
    'HE2015:P0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], ['HW-DAYLIGHT'], ['L.01']),
    'HE2015:E0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], None, ['L.01']),
    'WRIGHT2013:P0': ('TGT-CIRCADIAN-CLOCK', None, ['CON-CIRCADIAN-DISRUPTION'], ['HW-DAYLIGHT'], ['L.01']),
    'WRIGHT2013:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-CIRCADIAN-PHASE', ['CON-CIRCADIAN-DISRUPTION'], None, ['L.01']),
    'LINDQVIST2014:E0': ('TGT-WHOLE-BODY-SUN', None, ['CON-MORTALITY'], None, []),
    'MACLEAN2009:P0': ('TGT-MICROBES', None, ['CON-HOSPITAL-INFECTION'], ['HW-405-DECONTAMINATION'], []),
    'MACLEAN2009:E0': ('TGT-MICROBES', 'MEC-PORPHYRIN-PDI', ['CON-HOSPITAL-INFECTION'], None, []),
    'MACLEAN2010:P0': ('TGT-MICROBES', None, ['CON-HOSPITAL-INFECTION'], ['HW-405-DECONTAMINATION'], []),
    'MACLEAN2010:E0': ('TGT-MICROBES', 'MEC-PORPHYRIN-PDI', ['CON-HOSPITAL-INFECTION'], None, []),
    'MACLEAN2014:E0': ('TGT-MICROBES', 'MEC-PORPHYRIN-PDI', ['CON-HOSPITAL-INFECTION'], None, []),
    'MARTIN2021CEPH:P0': ('TGT-PAIN-VISUAL', None, ['CON-MIGRAINE'], ['HW-GREEN-LED-STRIP'], ['L.05']),
    'MARTIN2021CEPH:E0': ('TGT-PAIN-VISUAL', None, ['CON-MIGRAINE'], None, ['L.05']),
    'NOSEDA2016:P0': ('TGT-RETINA-CONES', None, ['CON-MIGRAINE'], ['HW-GANZFELD'], ['L.05']),
    'NOSEDA2016:E0': ('TGT-RETINA-CONES', 'MEC-CONE-PHOTOPHOBIA', ['CON-MIGRAINE'], None, ['L.05']),
    'IBRAHIM2017:P0': ('TGT-PAIN-VISUAL', None, ['CON-PAIN'], ['HW-GREEN-LED-STRIP'], ['L.05']),
    'IBRAHIM2017:E0': ('TGT-PAIN-VISUAL', 'MEC-OPIOID-ANTINOCICEPTION', ['CON-PAIN'], None, ['L.05']),
    'MARTIN2021PM:P0': ('TGT-PAIN-VISUAL', None, ['CON-FIBROMYALGIA'], ['HW-GREEN-LED-STRIP'], ['L.05']),
    'MARTIN2021PM:E0': ('TGT-PAIN-VISUAL', None, ['CON-FIBROMYALGIA'], None, ['L.05']),
    'LAUKKANEN2015:E0': ('TGT-CARDIO-THERMAL', 'MEC-THERMAL-CARDIO', ['CON-CARDIOVASCULAR', 'CON-MORTALITY'], None, []),
    'SCHROEDER2008:P0': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], [], []),
    'SCHROEDER2008:E0': ('TGT-SKIN-DERMIS', 'MEC-IRA-MITO-RETROGRADE', ['CON-PHOTOAGING'], None, []),
    'ICNIRP2013VISIR:E0': ('TGT-LENS', 'MEC-THERMAL-INJURY', ['CON-CATARACT'], None, []),
    'TEI2016WAON:P0': ('TGT-CARDIO-THERMAL', None, ['CON-HEART-FAILURE'], ['HW-FIR-SAUNA'], []),
    'TEI2016WAON:E0': ('TGT-CARDIO-THERMAL', 'MEC-THERMAL-CARDIO', ['CON-HEART-FAILURE'], None, []),
    'ZADIK2019:P0': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-PBM-LASER'], []),
    'ZADIK2019:P1': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-PBM-LASER'], []),
    'ZADIK2019:P2': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-PBM-LASER'], []),
    'ZADIK2019:P3': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-PBM-LASER'], []),
    'ZADIK2019:P4': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-PBM-LASER'], []),
    'ZADIK2019:E0': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], None, ['L.06']),
    'ARANY2014:P0': ('TGT-DENTAL-PULP', None, ['CON-DENTAL-PULP'], ['HW-PBM-LASER'], []),
    'ARANY2014:P1': ('TGT-DENTAL-PULP', None, [], ['HW-PBM-LASER'], []),
    'ARANY2014:E0': ('TGT-DENTAL-PULP', 'MEC-TGFB-ACTIVATION', ['CON-DENTAL-PULP'], None, []),
    'BARRETT2013:P0': ('TGT-CORTEX', None, ['CON-COGNITION'], ['HW-PBM-LASER'], []),
    'BARRETT2013:E0': ('TGT-CORTEX', 'MEC-CCO-PHOTOACCEPTOR', ['CON-COGNITION'], None, []),
    'NAESER2014:P0': ('TGT-CORTEX', None, ['CON-TBI'], ['HW-TRANSCRANIAL-LED'], []),
    'NAESER2014:E0': ('TGT-CORTEX', 'MEC-CCO-PHOTOACCEPTOR', ['CON-TBI'], None, []),
    'LIEBERT2021:P0': ('TGT-DOPAMINERGIC', None, ['CON-PARKINSONS'], ['HW-TRANSCRANIAL-LED', 'HW-PBM-LASER'], []),
    'LIEBERT2021:E0': ('TGT-DOPAMINERGIC', None, ['CON-PARKINSONS'], None, []),
    'MORO2013:P0': ('TGT-DOPAMINERGIC', None, ['CON-PARKINSONS'], ['HW-RED-LED'], []),
    'MORO2013:E0': ('TGT-DOPAMINERGIC', 'MEC-CCO-PHOTOACCEPTOR', ['CON-PARKINSONS'], None, ['L.06']),
    'HAMBLIN2017:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-CCO-PHOTOACCEPTOR', [], None, ['L.06']),
    'HUANG2009:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-BIPHASIC-DOSE', [], None, ['L.06']),
    'BUZZA2024:E0': ('TGT-PERIPHERAL-NERVE', 'MEC-NERVE-BLOCK', ['CON-PAIN'], None, []),
    'CHOW2009:E0': ('TGT-NECK-MSK', None, ['CON-NECK-PAIN'], None, []),
    'SHINHMAR2021:P0': ('TGT-RETINA-CONES', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], ['L.06']),
    'SHINHMAR2021:E0': ('TGT-RETINA-CONES', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, ['L.06']),
    'SHINHMAR2020:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], ['L.06']),
    'SHINHMAR2020:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, ['L.06']),
    'POWNER2024:P0': ('TGT-SYSTEMIC-GLUCOSE', None, ['CON-GLUCOSE'], ['HW-RED-LED'], ['L.06']),
    'POWNER2024:E0': ('TGT-SYSTEMIC-GLUCOSE', 'MEC-CCO-PHOTOACCEPTOR', ['CON-GLUCOSE'], None, ['L.06']),
    'JEFFERY2025:P0': ('TGT-RETINA-CONES', None, ['CON-AGEING-VISION'], ['HW-NIR-LED'], []),
    'JEFFERY2025:E0': ('TGT-BODY-OPTICS', 'MEC-NIR-PENETRATION', [], None, []),
    'JEFFERY2025:E1': ('TGT-RETINA-CONES', None, ['CON-AGEING-VISION'], None, []),
    'WEINRICH2019:P0': ('TGT-MITOCHONDRIA-CCO', None, [], ['HW-RED-LED'], []),
    'WEINRICH2019:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-CCO-PHOTOACCEPTOR', [], None, ['L.06']),
    'WEINRICH2017:P0': ('TGT-MITOCHONDRIA-CCO', None, [], ['HW-RED-LED'], []),
    'WEINRICH2017:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-CCO-PHOTOACCEPTOR', [], None, ['L.06']),
    'SIVAPATHASUNTHARAM2017:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], []),
    'SIVAPATHASUNTHARAM2017:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, []),
    'EELLS2003:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-RETINAL-TOXICITY'], ['HW-RED-LED'], []),
    'EELLS2003:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-RETINAL-TOXICITY'], None, []),
    'KARU1999:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-CCO-PHOTOACCEPTOR', [], None, ['L.06']),
    'ZIMMERMAN2019:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-MITO-MELATONIN-HYPOTHESIS', [], None, []),
    'JIANG2022:P0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], ['HW-RLRL-DEVICE'], []),
    'JIANG2022:E0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], None, []),
    'LIU2023:E0': ('TGT-RETINA-HAZARD', 'MEC-PHOTOCHEMICAL-RETINAL', ['CON-RETINAL-INJURY', 'CON-MYOPIA'], None, []),
    'OSTRIN2024:E0': ('TGT-RETINA-HAZARD', None, ['CON-RETINAL-INJURY', 'CON-MYOPIA'], None, []),
    'MACLAUGHLIN1982:P0': ('TGT-SKIN-EPIDERMIS', None, ['CON-VITAMIN-D'], [], []),
    'MACLAUGHLIN1982:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-PREVITAMIN-D3', ['CON-VITAMIN-D'], None, []),
    'IARC55-1992:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-UV-PHOTODAMAGE', ['CON-SKIN-CANCER'], None, []),
    'IARC100D-2012:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-UV-PHOTODAMAGE', ['CON-SKIN-CANCER'], None, []),
    'ICNIRP2004:E0': ('TGT-CORNEA', 'MEC-UV-PHOTODAMAGE', ['CON-PHOTOKERATITIS'], None, []),
    'ICNIRP2020UVC:E0': ('TGT-CORNEA', 'MEC-UV-PHOTODAMAGE', ['CON-PHOTOKERATITIS'], None, []),
    'SENGILLO2021:E0': ('TGT-CORNEA', 'MEC-UV-PHOTODAMAGE', ['CON-PHOTOKERATITIS'], None, []),
    'BUONANNO2020:P0': ('TGT-MICROBES', None, ['CON-HOSPITAL-INFECTION'], ['HW-FAR-UVC-222'], []),
    'BUONANNO2020:E0': ('TGT-MICROBES', 'MEC-FAR-UVC', ['CON-HOSPITAL-INFECTION'], None, []),
    'EADIE2021:P0': ('TGT-SKIN-EPIDERMIS', None, [], ['HW-FAR-UVC-222'], []),
    'EADIE2021:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-FAR-UVC', [], None, []),
    'FUKUI2020:P0': ('TGT-MICROBES', None, ['CON-HOSPITAL-INFECTION'], ['HW-FAR-UVC-222'], []),
    'FUKUI2020:E0': ('TGT-MICROBES', 'MEC-FAR-UVC', ['CON-HOSPITAL-INFECTION'], None, []),
    'LIU2014:P0': ('TGT-SKIN-NO-VASCULAR', None, ['CON-BLOOD-PRESSURE'], ['HW-UVA-SOURCE'], []),
    'LIU2014:E0': ('TGT-SKIN-NO-VASCULAR', 'MEC-CUTANEOUS-NO', ['CON-BLOOD-PRESSURE'], None, []),
    'ELMETS2019:E0': ('TGT-SKIN-EPIDERMIS', None, ['CON-PSORIASIS'], None, []),
    'FISHER2002:E0': ('TGT-SKIN-DERMIS', 'MEC-UV-PHOTODAMAGE', ['CON-PHOTOAGING'], None, []),
}

# extracted protocols that are not exposure protocols: guidance (moved to recommendations) or observations/measurements
SKIP_PROTOCOLS = {
    'BROWN2022:P0': 'recommendation (REC-MEL-DAYTIME)', 'BROWN2022:P1': 'recommendation (REC-MEL-EVENING)', 'BROWN2022:P2': 'recommendation (REC-MEL-SLEEP)',
    'ICNIRP2013VISIR:P0': 'exposure limit (REC-ICNIRP-IR-EYE)', 'ICNIRP2013VISIR:P1': 'exposure limit (REC-ICNIRP-SKIN-THERMAL)',
    'ICNIRP2004:P0': 'exposure limit (REC-ICNIRP-UV)',
    'LAUKKANEN2015:P0': 'observational exposure categories, not a protocol (kept as an effect)',
    'LIU2023:P0': 'case report of harm, not a protocol (kept as an effect)',
    'OSTRIN2024:P0': 'device output measurement, not an exposure protocol (kept as an effect)',
}
# sources whose extraction gives no spectral region: navigation region, with the reason recorded on the record
REGION_FALLBACK = {
    'FIGUEIRO2020': (VIS, 'The lighting spectrum was not captured in the extraction; listed under visible light (white light intervention) for navigation only.'),
    'LIEBERT2021': (['red', 'NIR_IRA'], 'Device wavelengths are in the paper\'s Supplementary Table 1, which was not read; listed under red and near-infrared as photobiomodulation devices for navigation only.'),
    'CHOW2009': (['red', 'NIR_IRA'], 'The meta-analysis pools red and infrared low-level laser trials; per-wavelength results were not extracted.'),
}
# "ocular" means a device aimed at or worn over the eyes (goggles, a tube over the eye, a ganzfeld, eye-directed lasers).
# Ordinary viewing of rooms, daylight, light boxes and screens reaches the eyes too but is not eye-targeted delivery;
# those records keep ocular false and say "through the eyes (ordinary viewing)" in their notes.
OCULAR_DIRECT = {'SUGIHARA2024:P0', 'WOOD2013:P1', 'BRAINARD2001:P0', 'NOSEDA2016:P0', 'SHINHMAR2021:P0', 'SHINHMAR2020:P0', 'JIANG2022:P0'}
OCULAR_RECS = {'REC-ICNIRP-BLUE', 'REC-ICNIRP-IR-EYE', 'REC-ICNIRP-UV', 'REC-RLRL-CAUTION'}
MERGE_PUBS = {'ICNIRP2013VISIR': 'ICNIRP2013'}  # same guideline found by two workers

EXTRA_PUBS = [
    {
        'key': 'SCHOLLHORN2023', 'title': 'Melanopic irradiance defines the impact of evening display light on sleep latency, melatonin and alertness',
        'authors': ['Schöllhorn I', 'Stefani O', 'Lucas RJ', 'Spitschan M', 'Slawik HC', 'Cajochen C'], 'year': 2023, 'journal': 'Communications Biology', 'volume': '6', 'pages': '228',
        'doi': '10.1038/s42003-023-04598-4', 'pmid': None, 'url': 'https://www.nature.com/articles/s42003-023-04598-4',
        'verified_via': ['https://www.nature.com/articles/s42003-023-04598-4', 'research/REFERENCES.md (bibliographic details checked 2026-12-22)'], 'read': 'full text', 'kind': 'original',
        'study_design': 'laboratory_human', 'evidence': 'controlled_human', 'population': 'Healthy young men', 'sample_size': {'value': 72, 'where': 'Methods', 'quote': 'Seventy-two healthy male participants'},
        'findings': ['Displays with low versus high melanopic output, at matched colour and luminance, were viewed for 3.5 h starting 4 h before habitual bedtime at 60 cm.',
                     'Lower melanopic light gave shorter sleep latency (largest group p = 0.024), less melatonin suppression, about 0.5 h earlier melatonin onset and lower alertness.',
                     'Across groups, log melanopic EDI predicted sleep latency (adjusted R2 = 0.77) and melatonin AUC (adjusted R2 = 0.89); alertness showed no dose-response.'],
        'limitations': ['Men only, healthy and young.', 'Custom five-primary display; consumer displays cannot hold colour constant while changing melanopic output in the same way.', 'Lowest melanopic EDI values are stated inconsistently between sections (about 4 or 5 lx).'],
        'regions': VIS, 'priority_researchers': [],
        'protocols': [{
            'title': 'Evening display light with low or high melanopic output at constant colour, 3.5 h before bedtime',
            'protocol_type': 'experimental', 'objective': 'prevention', 'target': 'ipRGC', 'ocular': True, 'regions': VIS,
            'params': {
                'luminance_cd_m2': {'value': [27, 284], 'unit': 'cd/m2', 'where': 'Methods', 'quote': 'Groups 1 to 3 spanned 27 to 134 cd/m2, and group 4 was 284 cd/m2', 'status': 'reported'},
                'melanopic_edi': {'value': [5, 150], 'unit': 'lx', 'where': 'Results', 'quote': 'about 5 lx mEDI (LM, intensity 1) to about 150 lx mEDI (HM, intensity 4)', 'status': 'reported'},
                'duration': {'value': 3.5, 'unit': 'h', 'where': 'Methods', 'quote': 'exposed to LM or HM, respectively, for 3.5 h', 'status': 'reported'},
                'distance': {'value': 60, 'unit': 'cm', 'where': 'Methods', 'quote': 'at a distance of 60 cm in front of the screen', 'status': 'reported'},
                'time_of_day': {'value': 'starting 4 h before habitual bedtime', 'where': 'Methods', 'quote': 'starting 4 h before habitual bedtime', 'status': 'reported'},
                'population': {'value': '72 healthy men in four light intensity groups of 18', 'where': 'Methods', 'quote': 'Seventy-two healthy male participants', 'status': 'reported'},
            },
            'control': 'Within-subject: low versus high melanopic condition', 'outcomes': ['Sleep latency', 'Melatonin suppression and onset', 'Subjective alertness (KSS)'],
            'effect_size': 'See findings', 'adverse_effects': ['none reported in what was read'], 'contraindications': [], 'hardware': 'Custom five-primary display'}],
        'effects': [{'title': 'Melanopic content of evening display light, not colour or brightness alone, drives sleep and melatonin effects', 'regions': VIS, 'wavelength_nm': None,
                     'target': 'ipRGC', 'mechanism': 'melanopsin', 'response': 'Lower melanopic output shortened sleep latency, reduced melatonin suppression and advanced melatonin onset, with dose-response across melanopic EDI.',
                     'direction': 'context_dependent', 'evidence': 'controlled_human', 'uncertainties': ['Young men only', 'Laboratory display, not a consumer device']}],
    },
    {
        'key': 'OH2015', 'title': 'Analysis of circadian properties and healthy levels of blue light from smartphones at night',
        'authors': ['Oh JH', 'Yoo H', 'Park HK', 'Do YR'], 'year': 2015, 'journal': 'Scientific Reports', 'volume': '5', 'pages': '11325',
        'doi': '10.1038/srep11325', 'pmid': None, 'url': 'https://www.nature.com/articles/srep11325',
        'verified_via': ['research/REFERENCES.md (checked against the publisher page 2026-12-22; the 2026-12-23 fetch failed)'], 'read': 'bibliographic and summary', 'kind': 'original',
        'study_design': 'computational_or_theoretical', 'evidence': 'cellular_or_laboratory', 'population': None, 'sample_size': None,
        'findings': ['Spectra of three phone displays (two LCD, one AMOLED) were measured with a spectroradiometer at 20 cm at full brightness; all show a narrow blue peak.', 'Circadian illuminance and melatonin suppression were estimated from the spectra (models, not measurements in people).'],
        'limitations': ['Device measurements and model estimates only; no human outcomes.', 'Phones from 2014; current displays differ.', 'Values not re-read in this release; summary from the project reference list.'],
        'regions': VIS, 'priority_researchers': [], 'protocols': [], 'effects': [],
    },
]

RECS = [
    # id, title, objective, conditions, population, pubs, effects, summary, regions, params, precautions, ocular, hardware, modes
    ('REC-MEL-DAYTIME', 'Daytime indoor light: at least 250 lux melanopic EDI at the eye', 'OBJ-OPTIMIZATION', ['CON-SLEEP-QUALITY'],
     'Healthy adults aged 18 to 55 with regular daytime schedules (as stated by the source).', ['BROWN2022', 'CIES026-2018'], ['BROWN2022:E0'],
     'Expert consensus (Brown et al. 2022): throughout the day, a minimum melanopic EDI of 250 lux at the eye, measured in the vertical plane at about 1.2 m height; daylight first where available.',
     VIS, {'melanopic_edi': (250, 'the recommended minimum melanopic EDI is 250 lux at the eye measured in the vertical plane'), 'distance': None,
           'time_of_day': 'Throughout the daytime'},
     ['Not intended for night shift workers; the source notes special considerations for children, older people and clinical populations.', 'Melanopic EDI is not photopic illuminance: a display or lamp has to be measured to know its melanopic EDI.', 'A longer time under dimmer light is not stated by the source to make up for a lower level.'],
     True, ['HW-DAYLIGHT', 'HW-ROOM-LIGHTING', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-MONITOR'], ['L.01', 'L.02']),
    ('REC-MEL-EVENING', 'Evening light: at most 10 lux melanopic EDI from at least 3 hours before bedtime', 'OBJ-PREVENTION', ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'],
     'Healthy adults aged 18 to 55 with regular daytime schedules (as stated by the source).', ['BROWN2022', 'GOOLEY2011', 'CHANG2015', 'SCHOLLHORN2023'], ['BROWN2022:E1', 'CHANG2015:E0', 'GOOLEY2011:E0'],
     'Expert consensus (Brown et al. 2022): starting at least 3 hours before bedtime, a maximum melanopic EDI of 10 lux at the eye, vertical plane at about 1.2 m. Controlled studies show evening room light and tablet light suppress or delay melatonin.',
     VIS, {'melanopic_edi': (10, 'the recommended maximum melanopic EDI is 10 lux measured at the eye'), 'time_of_day': 'starting at least 3 hours before bedtime'},
     ['Not intended for night shift workers.', 'Display brightness settings do not tell the melanopic EDI at the eye; measure it (Calibration).'],
     True, ['HW-ROOM-LIGHTING', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-MONITOR', 'HW-BLUE-BLOCKING-GLASSES'], ['L.04']),
    ('REC-MEL-SLEEP', 'Sleep environment: at most 1 lux melanopic EDI (10 lux if vision is needed)', 'OBJ-PREVENTION', ['CON-CIRCADIAN-DISRUPTION', 'CON-SLEEP-QUALITY'],
     'Healthy adults aged 18 to 55 with regular daytime schedules (as stated by the source).', ['BROWN2022'], ['BROWN2022:E1'],
     'Expert consensus (Brown et al. 2022): the sleep environment should be as dark as possible, with a maximum ambient melanopic EDI of 1 lux at the eye; where activities need vision at night, a maximum of 10 lux melanopic EDI at the eye.',
     VIS, {'melanopic_edi': (1, 'The recommended maximum ambient melanopic EDI is 1 lux measured at the eye.'), 'time_of_day': 'night-time sleep environment'},
     ['Visual safety comes first: older adults may need more light for safe movement at night (as stated by the source).'],
     True, ['HW-ROOM-LIGHTING'], ['L.04']),
    ('REC-ICNIRP-BLUE', 'Keep retinal blue-light exposure within ICNIRP limits', 'OBJ-PREVENTION', ['CON-RETINAL-INJURY'],
     'Everyone; occupational and general exposure (ICNIRP guideline).', ['ICNIRP2013'], ['ICNIRP2013:E0'],
     'ICNIRP 2013 limits blue-light-weighted radiance dose to 1 x 10^6 J m-2 sr-1 for 0.25 s to 10,000 s and radiance to 100 W m-2 sr-1 beyond 10,000 s (B(lambda) weighted, peak 435-440 nm). Values were read from a text extraction of the guideline and should be checked against the typeset PDF.',
     ['violet_blue'], {}, ['Do not stare at intense sources (bright LEDs, the sun, lasers).', 'Limits are for healthy adults and are not treatment doses.'],
     True, [], ['L.02']),
    ('REC-ICNIRP-IR-EYE', 'Keep infrared exposure of the eye within ICNIRP limits (780 nm to 3 um)', 'OBJ-PREVENTION', ['CON-CATARACT'],
     'Everyone; occupational and general exposure (ICNIRP guideline).', ['ICNIRP2013'], ['ICNIRP2013VISIR:E0'],
     'ICNIRP 2013: infrared irradiance of the cornea and lens (780-3000 nm, 780-1000 nm weighted 0.3) of at most 100 W/m2 for exposures of 1000 s or longer; for shorter exposures 18 x t^-0.75 x 10^3 W/m2. Chronic high infrared exposure is linked to cataract. Read from a text extraction; check against the typeset PDF.',
     ['NIR_IRA', 'longwave_IR'], {'irradiance': (100, 'EEL IR ¼ 100 W mj2 for t Q 1000 s', 'W/m2', 'Guideline, Eq. 21 (text extraction)')},
     ['Near-infrared is invisible: no glare or blink reflex warns of overexposure.', 'Do not look into infrared LED panels or lamps.'],
     True, ['HW-NIR-LED'], []),
    ('REC-ICNIRP-SKIN-THERMAL', 'Avoid skin burns from intense visible and infrared sources (ICNIRP limit for exposures up to 10 s)', 'OBJ-PREVENTION', [],
     'Everyone (ICNIRP guideline).', ['ICNIRP2013'], [],
     'ICNIRP 2013: skin thermal limit of 2.0 x 10^4 x t^0.25 J/m2 for exposures up to 10 s; for longer exposures heat-stress guidance applies instead. Read from a text extraction; check against the typeset PDF.',
     VIS + ['NIR_IRA', 'longwave_IR'], {}, ['Stop if the skin feels hot.', 'Heat from high-power red and near-infrared panels is not covered by display safety limits.'],
     False, ['HW-RED-LED', 'HW-NIR-LED', 'HW-PBM-LASER'], []),
    ('REC-ICNIRP-UV', 'Keep ultraviolet exposure within ICNIRP limits (180-400 nm)', 'OBJ-PREVENTION', ['CON-PHOTOKERATITIS', 'CON-SKIN-CANCER'],
     'Everyone; the skin limit is a desirable goal for the most sensitive skin types (ICNIRP guideline).', ['ICNIRP2004', 'ICNIRP2020UVC', 'IARC55-1992'], ['ICNIRP2004:E0', 'ICNIRP2020UVC:E0', 'IARC55-1992:E0'],
     'ICNIRP 2004: within 8 hours, effective (S(lambda)-weighted, peak 270 nm) radiant exposure of the eye at most 30 J/m2, also a desirable goal for sensitive skin; UVA (315-400 nm) unweighted exposure of the eye at most 10^4 J/m2. IARC classifies solar radiation as carcinogenic to humans.',
     ['UVC', 'UVB', 'UVA'], {'energy_density': (30, 'should not exceed 30 J m2 effective spectrally weighted', 'J/m2', 'Exposure Limits section'), 'duration': (8, 'within an 8-h period', 'h', 'Exposure Limits section')},
     ['Ultraviolet functionality is not part of this app.', 'Germicidal UVC lamps must never shine on people.', 'No ultraviolet self-treatment is recommended here.'],
     True, ['HW-GERMICIDAL-254', 'HW-FAR-UVC-222', 'HW-DAYLIGHT'], []),
    ('REC-RLRL-CAUTION', 'Eye-directed red light devices: caution, clinician supervision only', 'OBJ-PREVENTION', ['CON-MYOPIA', 'CON-RETINAL-INJURY'],
     'Children and adults considering repeated low-level red light for myopia.', ['JIANG2022', 'LIU2023', 'OSTRIN2024'], ['JIANG2022:E0', 'LIU2023:E0', 'OSTRIN2024:E0'],
     'A randomized trial reports slower axial elongation with repeated 650 nm light, but measured outputs of commercial devices can exceed retinal maximum permissible exposure and a case of foveal damage is reported. The app never runs eye-directed protocols.',
     ['red'], {}, ['Never look into red or near-infrared LEDs or lasers.', 'Eye-directed light only under an eye specialist\'s care.'],
     True, ['HW-RLRL-DEVICE'], ['L.06']),
]

# Real applications (PRD section 8): one record per application, kept with the recommendations so both apps show
# them under Protocols > Recommendations and in feasibility. Each says what the published evidence shows, which
# hardware can and cannot deliver it, and copies the parameters of one named published protocol unchanged.
# Status proposed, not reviewed: shown as "Not approved as guidance".
DISPLAY_LIMIT = ('Phones, tablets and monitors: they emit only visible light (about 400 to 750 nm), and none of the bundled '
                 'device profiles is calibrated yet, so whether a screen reaches the published level at the stated distance is unknown '
                 'until it is measured (Calibration). A longer session does not make up for too little light.')
APPS = [
    dict(id='REC-APP-BRIGHT-LIGHT', title='Application: bright light therapy for winter and nonseasonal depression', objective='OBJ-THERAPEUTIC',
         conditions=['CON-SAD', 'CON-MDD'], population='Adults with seasonal affective disorder or nonseasonal major depression, in the cited trials under clinical care.',
         pubs=['GOLDEN2005', 'LAM2016', 'TERMAN1998', 'TERMAN2001', 'TERMAN2006', 'AVERY2001', 'DANILENKO2015', 'TERMAN2005'], from_protocol='PRO-LAM2016-1',
         summary='A meta-analysis (Golden 2005) found bright light effective for winter depression (effect size 0.84, eight studies) and for nonseasonal depression (0.53, three studies), but not as an add-on to antidepressants in nonseasonal depression. In a randomized trial (Lam 2016, n = 122, four arms) 10,000 lux white light for 30 minutes each morning reduced the primary depression score (MADRS) by 13.4 points alone and 16.9 with fluoxetine, against 6.5 with sham light and placebo; fluoxetine alone (8.8) was not better than placebo. Secondary response rates were 50% (light), 75.9% (light with fluoxetine) and 33.3% (placebo). Morning timing worked better than evening (Terman 1998, 2001). The parameters shown are those of the Lam 2016 trial.',
         regions=VIS, hardware=['HW-LIGHT-BOX', 'HW-DAYLIGHT', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-MONITOR'], modes=['L.01'],
         precautions=['Clinical treatment in the trials, with screening; side effects include hypomania (CI-BRIGHT-LIGHT-THERAPY). Not a replacement for prescribed care.',
                      'Light boxes: the stated lux level holds only at the distance the device specifies.',
                      DISPLAY_LIMIT + ' No study here tested a phone or tablet as a light therapy device.'],
         contra=['CI-BRIGHT-LIGHT-THERAPY'], tags=['application', 'broadband']),
    dict(id='REC-APP-DAWN', title='Application: dawn simulation (light rising before waking)', objective='OBJ-THERAPEUTIC',
         conditions=['CON-SAD', 'CON-SLEEP-QUALITY', 'CON-COGNITION'], population='Adults with winter depression (Avery 2001, Terman 2006, Danilenko 2015) and healthy adults under mild sleep restriction (Gabel 2013, 2015).',
         pubs=['AVERY2001', 'TERMAN2006', 'DANILENKO2015', 'GABEL2013', 'GABEL2015', 'GOLDEN2005'], from_protocol='PRO-AVERY2001-1',
         summary='Bedside light rising from darkness to 100 to 250 lux over the 30 to 90 minutes before waking. In Avery 2001 (n = 95) dawn simulation beat a dim red placebo and 10,000 lux bright light for remission; in Terman 2006 (n = 99) it was not superior to a dawn pulse or bright light; in Danilenko 2015 (crossover, n = 40) it worked about as well as bright light (42.2% vs 43.8% score reduction). Golden 2005 pooled an effect size of 0.73 for dawn simulation in winter depression (five studies). Gabel 2013 and 2015 report better morning mood and some cognitive gains after mild sleep restriction. The parameters shown are those of Avery 2001.',
         regions=VIS, hardware=['HW-DAWN-SIMULATOR', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO'], modes=['L.03'],
         precautions=['The trials used dedicated bedside dawn simulators; the app\'s Sunrise mode (L.03) follows the same idea but its light at the eye is unmeasured.',
                      DISPLAY_LIMIT, 'Winter depression is treated with clinical care in the cited trials.'],
         contra=[], tags=['application', 'broadband']),
    dict(id='REC-APP-GREEN-PAIN', title='Application: low-level green light for migraine and fibromyalgia', objective='OBJ-THERAPEUTIC',
         conditions=['CON-MIGRAINE', 'CON-FIBROMYALGIA'], population='Adults with episodic or chronic migraine (n = 29) and fibromyalgia (n = 21) in preliminary one-way crossover studies.',
         pubs=['MARTIN2021CEPH', 'MARTIN2021PM', 'NOSEDA2016', 'IBRAHIM2017'], from_protocol='PRO-MARTIN2021CEPH-1',
         summary='Home exposure to a 525 nm green LED strip for 1 to 2 hours a day in a dark room (the papers print 4 to 100 lux for the white LED phase and describe the green phase as using similar parameters) reduced headache days (chronic migraine 22.3 to 9.4 per month) and fibromyalgia pain (8.38 to 4.86 of 10) in small preliminary one-way crossover studies without a sham-green control; the white LED phase changed little (fibromyalgia pain 8.71 to 8.14, not significant). The migraine paper gives 7 or 8 episodic patients in different sections. Green light also intensified migraine headache least of the colours tested (Noseda 2016), and reduced pain behaviour in rats through the eyes (Ibrahim 2017). The parameters shown are those of Martin 2021 (migraine).',
         regions=['green'], hardware=['HW-GREEN-LED-STRIP', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-MONITOR'], modes=['L.05'],
         precautions=['Preliminary evidence (small, no randomized sham control); keep prescribed treatment.',
                      'The studies used narrow green LEDs (525 plus or minus 10 nm). A display\'s green primary has its own spectrum, which has to be measured before comparing.',
                      DISPLAY_LIMIT],
         contra=[], tags=['application']),
    dict(id='REC-APP-RED-BODY', title='Application: red light on the body (non-ocular)', objective='OBJ-OPTIMIZATION',
         conditions=['CON-GLUCOSE', 'CON-AGEING-VISION'], population='Healthy adults in small preliminary studies (Powner 2024: 15 plus 15; Jeffery 2025: small groups).',
         pubs=['POWNER2024', 'JEFFERY2025', 'WEINRICH2019', 'HAMBLIN2017', 'HUANG2009'], from_protocol='PRO-POWNER2024-1',
         summary='670 nm at 40 mW/cm2 for 15 minutes on 800 cm2 of the upper back at 400 mm, 45 minutes before a glucose drink, reduced the rise in blood glucose by 27.7% (Powner 2024). A separate study with a different wavelength, near-infrared at 850 nm on the back, lowered colour contrast thresholds, and the blue-yellow (tritan) change remained with the head shielded (Jeffery 2025, 13 exposed and 5 shielded; the sham result is not reported and the exposure distance is given as 50 cm in one section and 1.5 m in another). It is a related modality, not the 670 nm experiment. Mechanisms are proposed from cellular and animal work (cytochrome c oxidase); the dose response is biphasic (Huang 2009). The parameters shown are those of Powner 2024.',
         regions=['red'], hardware=['HW-RED-LED', 'HW-NIR-LED', 'HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO'], modes=['L.06'],
         precautions=['Small preliminary studies; not a treatment for diabetes.', 'Never shine red or near-infrared panels into the eyes (CI-NO-OCULAR-PBM).',
                      'Red panels: irradiance falls with distance; measure it at the stated distance and area.', DISPLAY_LIMIT + ' Near-infrared is not emitted by any display.'],
         contra=['CI-NO-OCULAR-PBM'], tags=['application']),
    dict(id='REC-APP-SKIN', title='Application: red, near-infrared and blue light for skin (appearance and acne)', objective='OBJ-THERAPEUTIC',
         conditions=['CON-PHOTOAGING', 'CON-ACNE'], population='Adults with skin ageing concerns (Wunsch 2014, n = 136) or mild to moderate acne (Papageorgiou 2000, n = 107).',
         pubs=['WUNSCH2014', 'PAPAGEORGIOU2000', 'JAGDEO2018'], from_protocol='PRO-PAPAGEORGIOU2000-1',
         summary='Large-area red and near-infrared light twice a week for 30 sessions improved skin roughness and dermal collagen density against untreated controls (Wunsch 2014; controls not randomized, an author worked for the device maker). Daily 15-minute mixed blue (415 nm) and red (660 nm) light reduced inflammatory acne lesions by 76% at 12 weeks (Papageorgiou 2000); it was no longer better than blue light alone at week 12, and comedone differences were not significant. The mixed light had two discrete peaks, 415 nm and 660 nm, not a continuous 415 to 660 nm band. A systematic review of 31 LED trials gives grade B support for acne and acute wound healing and grade C for skin rejuvenation (Jagdeo 2018). The parameters shown are those of Papageorgiou 2000.',
         regions=['violet_blue', 'red', 'NIR_IRA'], hardware=['HW-SKIN-LIGHT', 'HW-ACNE-LIGHT', 'HW-RED-LED'], modes=['L.06'],
         precautions=['Mild adverse events reported in LED trials (pigment changes, dryness, erythema, stinging) (Jagdeo 2018).', 'Protect the eyes from bright LED sources.',
                      DISPLAY_LIMIT + ' The skin studies used dedicated lamps close to the skin; no display was tested.'],
         contra=['CI-NO-OCULAR-PBM'], tags=['application']),
    dict(id='REC-APP-PBM-CLINICAL', title='Application: clinical photobiomodulation (oral mucositis, wounds, pain)', objective='OBJ-THERAPEUTIC',
         conditions=['CON-ORAL-MUCOSITIS', 'CON-DFU', 'CON-NECK-PAIN'], population='Patients under clinical care: cancer therapy (Zadik 2019), diabetic foot ulcers (Huang 2021), neck pain (Chow 2009).',
         pubs=['ZADIK2019', 'HUANG2021DFU', 'CHOW2009', 'ARANY2014'], from_protocol='PRO-ZADIK2019-1',
         summary='The MASCC/ISOO guideline recommends intra-oral low-level laser protocols to prevent oral mucositis in stem cell transplant and head and neck radiotherapy (levels of evidence I and II). A meta-analysis of 13 trials found laser therapy doubled complete healing of diabetic foot ulcers (RR 2.10) at very low certainty. A meta-analysis supports low-level laser for neck pain (Chow 2009). The parameters shown are those of the first MASCC/ISOO protocol; its printed fluence (1.0 J/cm2) does not equal its irradiance times time (31.25 mW/cm2 x 40 s = 1.25 J/cm2), a discrepancy in the source that is flagged, not corrected.',
         regions=['red', 'NIR_IRA'], hardware=['HW-PBM-LASER'], modes=[],
         precautions=['Clinical use by trained staff; follow a published protocol exactly and do not mix its parameters (Zadik 2019).', 'Some protocols have a potential thermal effect (CI-PBM-THERMAL).',
                      'Not reproducible with a display: these protocols use lasers at tens to hundreds of mW/cm2 on small spots.'],
         contra=['CI-PBM-THERMAL'], tags=['application']),
    dict(id='REC-APP-TRANSCRANIAL', title='Application: transcranial red and near-infrared light (brain)', objective='OBJ-THERAPEUTIC',
         conditions=['CON-TBI', 'CON-PARKINSONS', 'CON-COGNITION'], population='Small studies: chronic mild TBI (Naeser 2014, n = 11), Parkinson\'s disease (Liebert 2021, n = 12), healthy adults (Barrett 2013).',
         pubs=['NAESER2014', 'LIEBERT2021', 'BARRETT2013', 'GONZALEZLIMA2014', 'MORO2013'], from_protocol='PRO-NAESER2014-1',
         summary='Open-label and pilot studies report improved executive function and memory after 18 sessions of transcranial LEDs in chronic mild TBI, and improved mobility and cognition in Parkinson\'s disease (no sham arm); 1064 nm laser on the forehead improved attention and memory in healthy adults in a controlled study. Evidence is preliminary. The parameters shown are those of Naeser 2014.',
         regions=['red', 'NIR_IRA'], hardware=['HW-TRANSCRANIAL-LED', 'HW-PBM-LASER'], modes=[],
         precautions=['Research and clinical settings only in the cited studies.', 'Protect the eyes from near-infrared and laser sources (CI-IR-EYE).', 'Not reproducible with a display: near-infrared is not emitted.'],
         contra=['CI-IR-EYE'], tags=['application']),
    dict(id='REC-APP-DISINFECTION', title='Application: 405 nm and far-UVC (222 nm) disinfection of rooms', objective='OBJ-PREVENTION',
         conditions=['CON-HOSPITAL-INFECTION', 'CON-PHOTOKERATITIS'], population='Occupied rooms: hospital isolation room (MacLean 2010), office (Kousha 2023), eye clinic (Sugihara 2025).',
         pubs=['MACLEAN2009', 'MACLEAN2010', 'MACLEAN2014', 'BUONANNO2020', 'KOUSHA2023', 'SUGIHARA2024', 'SUGIHARA2025', 'ICNIRP2020UVC', 'SENGILLO2021'], from_protocol='PRO-MACLEAN2009-1',
         summary='405 nm light kills bacteria in the laboratory and reduced surface bacteria by 56 to 86% in an occupied isolation room. Filtered 222 nm far-UVC inactivated airborne coronaviruses in the laboratory (Buonanno 2020: about 90 uW/cm2 for about 20 s per pass) and, in occupied rooms, showed no measurable eye discomfort (Kousha 2023, n = 37) or eye changes over 36 months (Sugihara 2025, n = 4); deliberate eye exposure caused only transient symptoms (Sugihara 2024, n = 5). Conventional 254 nm germicidal lamps cause photokeratitis. The parameters shown are those of MacLean 2009 (laboratory).',
         regions=['violet_blue', 'UVC'], hardware=['HW-405-DECONTAMINATION', 'HW-FAR-UVC-222', 'HW-GERMICIDAL-254'], modes=[],
         precautions=['Germicidal 254 nm lamps must never expose people (CI-GERMICIDAL-UVC).', 'Human far-UVC eye data are small (4 to 37 people); exposure limits apply.', 'This app has no ultraviolet functions; displays do not emit 405 nm at germicidal levels as far as any measurement here shows.'],
         contra=['CI-GERMICIDAL-UVC', 'CI-NO-UV-SELF-TREATMENT'], tags=['application']),
    dict(id='REC-APP-VITAMIN-D', title='Application: sunlight, ultraviolet and vitamin D (with skin risk)', objective='OBJ-OPTIMIZATION',
         conditions=['CON-VITAMIN-D', 'CON-SKIN-CANCER'], population='White adults (Rhodes 2010, n = 120) and white and South Asian adults (Felton 2016, n = 16) in the UK.',
         pubs=['MACLAUGHLIN1982', 'RHODES2010', 'FELTON2016', 'HOLICK2007', 'IARC55-1992', 'ICNIRP2004'], from_protocol=None,
         summary='UVB converts 7-dehydrocholesterol in skin to previtamin D3 (MacLaughlin 1982). Simulated UK summer sunlight of 1.3 standard erythema doses three times a week for 6 weeks on about 35% of the skin brought 90% of white adults to at least 20 ng/ml 25(OH)D (Rhodes 2010); the same regimen produced low-level DNA damage that cleared within a day, and smaller vitamin D gains in South Asian skin (Felton 2016). Solar radiation is carcinogenic to humans (IARC). No ultraviolet parameter is stored as a value here because the doses are in standard erythema doses.',
         regions=['UVB', 'UVA'], hardware=['HW-DAYLIGHT', 'HW-SOLAR-SIMULATOR'], modes=[],
         precautions=['No ultraviolet self-treatment is recommended, and this app has no ultraviolet functions (CI-NO-UV-SELF-TREATMENT).', 'Keep within ICNIRP ultraviolet limits (REC-ICNIRP-UV).', 'Not reproducible with a display.'],
         contra=['CI-NO-UV-SELF-TREATMENT'], tags=['application']),
    dict(id='REC-APP-PHOTOTHERAPY', title='Application: medical phototherapy (newborn jaundice, psoriasis)', objective='OBJ-THERAPEUTIC',
         conditions=['CON-NEONATAL-JAUNDICE', 'CON-PSORIASIS'], population='Newborns of 35 weeks or more (AAP 2022) and people with psoriasis treated by dermatology services (BAD 2022, AAD-NPF 2019).',
         pubs=['KEMPER2022', 'GOULDEN2022', 'ELMETS2019', 'MINH2024'], from_protocol='PRO-KEMPER2022-1',
         summary='Narrow-band blue LED light around 475 nm (460 to 490 nm) treats newborn jaundice (AAP 2022). Narrowband UVB (311 nm) phototherapy treats psoriasis under supervision; the British guideline advises minimal erythema dose testing before starting and skin cancer surveillance after more than 500 treatments (Goulden 2022). The parameters shown are those of the AAP guideline.',
         regions=['violet_blue', 'UVB'], hardware=['HW-NEONATAL-PHOTOTHERAPY', 'HW-PHOTOTHERAPY-UV'], modes=[],
         precautions=['Medical treatment only, under clinical supervision.', 'No ultraviolet self-treatment (CI-NO-UV-SELF-TREATMENT).', 'Not reproducible with a display.'],
         contra=['CI-NO-UV-SELF-TREATMENT'], tags=['application']),
    dict(id='REC-APP-FAR-INFRARED', title='Application: far infrared and whole-body heat', objective='OBJ-THERAPEUTIC',
         conditions=['CON-AVF', 'CON-HEART-FAILURE', 'CON-CARDIOVASCULAR'], population='Hemodialysis patients (Wan 2017, 1899 patients; Chen 2022, n = 101), advanced heart failure (Tei 2016, n = 149), Finnish men (Laukkanen 2015, observational).',
         pubs=['WAN2017', 'CHEN2022FIR', 'VATANSEVER2012', 'TEI2016WAON', 'LAUKKANEN2015'], from_protocol='PRO-CHEN2022FIR-1',
         summary='A far-infrared emitter (about 3 to 25 um) held 25 cm above the dialysis fistula for 40 minutes three times a week improved fistula blood flow and patency (meta-analysis of 21 studies; randomized trial: 12-month failure 16% vs 35.3%). Repeated far-infrared sauna (Waon) improved 6-minute walk distance in heart failure, though its primary endpoint did not differ. Frequent Finnish sauna use is associated with lower cardiovascular mortality in an observational cohort. The parameters shown are those of Chen 2022.',
         regions=['longwave_IR'], hardware=['HW-FIR-EMITTER', 'HW-FIR-SAUNA', 'HW-SAUNA'], modes=[],
         precautions=['Medical settings in the dialysis and heart failure studies.', 'Heat exposure, not a defined optical dose; protect the eyes from intense infrared (CI-IR-EYE).', 'Not reproducible with a display.'],
         contra=['CI-IR-EYE'], tags=['application']),
    dict(id='REC-APP-OUTDOOR-MYOPIA', title='Application: outdoor time at school to prevent myopia', objective='OBJ-PREVENTION',
         conditions=['CON-MYOPIA'], population='First-grade children in Guangzhou schools (He 2015, cluster randomized, 1903 children).',
         pubs=['HE2015', 'JIANG2022', 'OSTRIN2024', 'LIU2023'], from_protocol='PRO-HE2015-1',
         summary='One extra 40-minute outdoor class each school day for 3 years lowered 3-year myopia incidence from 39.5% to 30.4%; light levels were not measured. Eye-directed red light devices slowed eye growth in a trial (Jiang 2022) but bench measurements show three minutes of viewing two such devices exceeds laser exposure limits (Ostrin 2024) and one case of retinal damage is reported (Liu 2023), so they are recorded as research only. The parameters shown are those of He 2015.',
         regions=VIS, hardware=['HW-DAYLIGHT'], modes=['L.01'],
         precautions=['Outdoors, sun protection and ICNIRP ultraviolet limits apply.', 'Eye-directed red light devices: research only, never from this app (CI-NO-OCULAR-PBM).', 'Not reproducible with a display: the studied exposure is daylight.'],
         contra=['CI-NO-OCULAR-PBM'], tags=['application', 'broadband']),
]

# Study-specific hardware assessment (PRD v0.5.1 section 5). Classes: used_in_study (named by the study and linked to
# that study's conditions only), candidate_unverified (a plausible device class whose output is unmeasured),
# partial_or_incompatible (a required band or geometry is missing; the reason says which), clinical_only (kept
# read-only whatever its optical output). No item is physically_compatible: no device here has been measured.
UNCAL = 'Not calibrated: its output at the eye or skin has not been measured, so whether it meets the study condition is insufficient data, not a yes or no.'
DISPLAYS = ['HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-MONITOR']
HW_ASSESS = {
    'REC-APP-BRIGHT-LIGHT': [
        ('HW-LIGHT-BOX', 'used_in_study', ['PRO-LAM2016-1', 'PRO-TERMAN1998-1', 'PRO-TERMAN2001-1', 'PRO-AVERY2001-2', 'PRO-TERMAN2006-3', 'PRO-DANILENKO2015-2'],
         'Fluorescent white light boxes with diffusers were the light sources in these trial arms (for example a 10,000 lux Carex Day-Light Classic box in Lam 2016); the stated illuminance applies only at the distance each study used.'),
        ('HW-DAYLIGHT', 'candidate_unverified', ['PRO-LAM2016-1'], 'No cited trial used daylight as the treatment; outdoor daylight can exceed 10,000 lux, but its timing, level and ultraviolet content are uncontrolled. Not equivalent to the trial light boxes.'),
    ] + [(h, 'candidate_unverified', ['PRO-LAM2016-1'], 'A display is a candidate pending measurement, not equivalent to a dedicated light box: no cited study used a screen, and its illuminance at the trial distance (about 35 cm, 10,000 lux) is unmeasured. ' + UNCAL) for h in DISPLAYS],
    'REC-APP-DAWN': [
        ('HW-DAWN-SIMULATOR', 'used_in_study', ['PRO-AVERY2001-1', 'PRO-AVERY2001-3', 'PRO-TERMAN2006-1', 'PRO-TERMAN2006-2', 'PRO-GABEL2013-1', 'PRO-GABEL2015-1', 'PRO-DANILENKO2015-1'],
         'Bedside dawn simulators were used in these arms (Avery 2001: rising to 250 lux over 1.5 h; dim red placebo dawn peaking at 0.5 lux; Gabel 2015: an LED prototype of a commercial wake-up light). Peak lux and ramp profile differ by study.'),
    ] + [(h, 'candidate_unverified', ['PRO-AVERY2001-1', 'PRO-DANILENKO2015-1'], 'Candidate pending measurement: the app\'s Sunrise mode follows the idea of a rising light, but no study used a phone or tablet, and its illuminance at the eye from the bedside is unmeasured. ' + UNCAL) for h in DISPLAYS[:2]],
    'REC-APP-GREEN-PAIN': [
        ('HW-GREEN-LED-STRIP', 'used_in_study', ['PRO-MARTIN2021CEPH-1', 'PRO-MARTIN2021PM-1', 'PRO-IBRAHIM2017-1'],
         'Green LED strips (525 nm, from a named supplier) were used at home in the two human studies and in the rat study; the papers print 4 to 100 lux for the white LED phase and describe the green phase as using similar exposure parameters.'),
        ('HW-GANZFELD', 'used_in_study', ['PRO-NOSEDA2016-1'], 'A full-field ganzfeld stimulator was used for the brief colour tests in Noseda 2016; it is a laboratory instrument, not a home device.'),
    ] + [(h, 'candidate_unverified', ['PRO-MARTIN2021CEPH-1'], 'Candidate pending measurement: before any equivalence claim, the display green primary\'s spectral peak and bandwidth must be measured and compared with the 525 nm LED strip, as must the illuminance at the studied 1 to 2 m. ' + UNCAL) for h in DISPLAYS],
    'REC-APP-RED-BODY': [
        ('HW-RED-LED', 'used_in_study', ['PRO-POWNER2024-1'], 'Powner 2024 used a 670 nm LED array (half-power band 10 nm, 40 mW/cm2 stated, 400 mm from about 800 cm2 of the upper back).'),
        ('HW-RED-LED', 'used_in_study', ['PRO-WEINRICH2019-1'], 'Weinrich 2019 (flies) used a 670 nm LED device; an animal study, not a human condition.'),
        ('HW-NIR-LED', 'used_in_study', ['PRO-JEFFERY2025-1'], 'Jeffery 2025 used an 850 nm LED ceiling panel (half-power band 830 to 865 nm). This is a related experimental modality, not the 670 nm experiment.'),
        ('HW-NIR-LED', 'partial_or_incompatible', ['PRO-POWNER2024-1'], 'An 850 nm source cannot match the 670 nm requirement of Powner 2024: the required band is missing. A longer exposure does not make up for a different wavelength.'),
        ('HW-RED-LED', 'partial_or_incompatible', ['PRO-JEFFERY2025-1'], 'A 670 nm red source does not provide the 850 nm band that Jeffery 2025 used.'),
    ] + [(h, 'candidate_unverified', ['PRO-POWNER2024-1'], 'Candidate pending measurement for the 670 nm condition only: whether its red primary emits at 670 nm and reaches 40 mW/cm2 over the studied area is unmeasured. A display emits no 850 nm near-infrared, so it is incompatible with Jeffery 2025. ' + UNCAL) for h in DISPLAYS[:2]],
    'REC-APP-SKIN': [
        ('HW-SKIN-LIGHT', 'used_in_study', ['PRO-WUNSCH2014-1', 'PRO-WUNSCH2014-2', 'PRO-WUNSCH2014-3', 'PRO-WUNSCH2014-4'], 'Wunsch 2014 used four named full or partial body units (two medium-pressure lamps filtered to 570 to 850 nm, two fluorescent units with dominant 611 to 650 nm emission); the device maker funded the study.'),
        ('HW-ACNE-LIGHT', 'used_in_study', ['PRO-PAPAGEORGIOU2000-1', 'PRO-PAPAGEORGIOU2000-2'], 'Papageorgiou 2000 used portable home lamps: one with two discrete peaks (415 nm blue and 660 nm red), one with blue light alone. Device details are in the full text, which could not be read.'),
        ('HW-RED-LED', 'partial_or_incompatible', ['PRO-PAPAGEORGIOU2000-1'], 'A red-only source lacks the 415 nm blue channel, so it cannot reproduce the mixed blue and red arm.'),
        ('HW-RED-LED', 'candidate_unverified', ['PRO-WUNSCH2014-3', 'PRO-WUNSCH2014-4'], 'A red LED panel may cover part of the 611 to 650 nm band of the fluorescent units, but its spectrum, irradiance (5.9 and 13.3 mW/cm2 in the 611 to 650 nm band for these two units) and exposed area are unmeasured; not equivalent to the studied units.'),
    ],
    'REC-APP-PBM-CLINICAL': [
        ('HW-PBM-LASER', 'clinical_only', ['PRO-ZADIK2019-1', 'PRO-ZADIK2019-2', 'PRO-ZADIK2019-3', 'PRO-ZADIK2019-4', 'PRO-ZADIK2019-5', 'PRO-ARANY2014-1', 'PRO-ARANY2014-2'],
         'Intra-oral and laboratory lasers used by trained staff; the guideline protocols stay read-only in the app whatever a device can emit, and their parameters must not be interchanged.'),
    ],
    'REC-APP-TRANSCRANIAL': [
        ('HW-PBM-LASER', 'used_in_study', ['PRO-BARRETT2013-1', 'PRO-LIEBERT2021-1'], 'Barrett 2013 used a 1064 nm laser on the forehead; Liebert 2021 used 904 nm lasers on the neck and abdomen together with LEDs.'),
        ('HW-TRANSCRANIAL-LED', 'used_in_study', ['PRO-NAESER2014-1', 'PRO-LIEBERT2021-1'], 'Naeser 2014 used LED cluster heads with 633 nm and 870 nm diodes; Liebert 2021 used 810 nm LED headsets. Each device belongs to its own study condition.'),
        ('HW-RED-LED', 'used_in_study', ['PRO-MORO2013-1'], 'Moro 2013 (mice) used a hand-held 670 nm LED device held 1 to 2 cm above the head.'),
    ],
    'REC-APP-DISINFECTION': [
        ('HW-405-DECONTAMINATION', 'used_in_study', ['PRO-MACLEAN2009-1', 'PRO-MACLEAN2010-1'], 'A 405 nm LED array in the laboratory (MacLean 2009) and a ceiling-mounted 405 nm room system (MacLean 2010).'),
        ('HW-FAR-UVC-222', 'clinical_only', ['PRO-BUONANNO2020-1', 'PRO-KOUSHA2023-1', 'PRO-SUGIHARA2024-1', 'PRO-SUGIHARA2025-1'], 'Filtered 222 nm lamps used in these studies; ultraviolet records stay informational and are never run from the app.'),
        ('HW-GERMICIDAL-254', 'clinical_only', [], 'Conventional 254 nm germicidal lamps cause photokeratitis on direct exposure; listed for risk context only.'),
    ],
    'REC-APP-VITAMIN-D': [
        ('HW-SOLAR-SIMULATOR', 'clinical_only', ['PRO-RHODES2010-1', 'PRO-FELTON2016-1'], 'Research irradiation cabinets with ultraviolet tubes (Felton 2016 names the cabinet and tubes); ultraviolet exposure stays read-only science.'),
        ('HW-DAYLIGHT', 'clinical_only', ['PRO-RHODES2010-1'], 'The studies set their cabinet doses to match summer sunlight; outdoor exposure carries skin-cancer risk, and the app has no ultraviolet functions.'),
    ],
    'REC-APP-PHOTOTHERAPY': [
        ('HW-NEONATAL-PHOTOTHERAPY', 'clinical_only', ['PRO-KEMPER2022-1'], 'Medical blue LED phototherapy for newborns (about 475 nm, 460 to 490 nm), given under clinical care.'),
        ('HW-PHOTOTHERAPY-UV', 'clinical_only', ['PRO-GOULDEN2022-1', 'PRO-MINH2024-1', 'PRO-MINH2024-2'], 'Narrowband UVB phototherapy units used by dermatology services (Minh 2024 names the device).'),
    ],
    'REC-APP-FAR-INFRARED': [
        ('HW-FIR-EMITTER', 'clinical_only', ['PRO-CHEN2022FIR-1', 'PRO-WAN2017-1', 'PRO-VATANSEVER2012-1'], 'A named far-infrared emitter held 25 cm above the fistula during dialysis (Chen 2022), the device most of the pooled trials used (Wan 2017).'),
        ('HW-FIR-SAUNA', 'clinical_only', ['PRO-TEI2016WAON-1'], 'A far-infrared dry sauna at 60 C (Waon therapy) under hospital supervision; the exposure is heat, not a defined optical dose.'),
        ('HW-SAUNA', 'clinical_only', [], 'Traditional sauna from the observational cohort (Laukkanen 2015); an association, not a protocol.'),
    ],
    'REC-APP-OUTDOOR-MYOPIA': [
        ('HW-DAYLIGHT', 'used_in_study', ['PRO-HE2015-1'], 'An extra outdoor class at school; light levels were not measured.'),
        ('HW-RLRL-DEVICE', 'clinical_only', ['PRO-JIANG2022-1'], 'Eye-directed 650 nm desktop device from the Jiang 2022 trial; research only and never run from the app (outputs can exceed retinal exposure limits).'),
    ],
}


def _wood_effect(out):
    e = next(x for x in out['effects'] if x['id'] == 'EFF-WOOD2013-1')
    if e.get('wavelength'):
        e.pop('wavelength')
        e['uncertainties'] = list(e.get('uncertainties') or []) + ['Corrected in v0.5.1: the 470 nm wavelength belonged to the blue-goggles arm (PRO-WOOD2013-2), not to the tablet-only result described here; it was removed from this effect.']
        L('- EFF-WOOD2013-1: wavelength 470 nm removed (goggles arm, not the tablet-only arm)')


def _jagdeo_adverse(out):
    p = next(x for x in out['protocols'] if x['id'] == 'PRO-JAGDEO2018-2')
    p['adverse_effects'] = ['No adverse events reported for this trial (Lee 2007, as tabulated by the review and in its abstract). The ocular symptoms listed earlier belonged to a different trial (Nam) and were removed.']
    L('- PRO-JAGDEO2018-2: adverse effects corrected (ocular symptoms belonged to another trial)')


EFFECT_FIXES = [_wood_effect, _jagdeo_adverse]

CONTRA = [
    ('CI-NO-OCULAR-PBM', 'No direct eye-directed photobiomodulation from this app', 'Protocols that shine red or near-infrared light into the eyes (670 nm vision studies, myopia devices) are recorded as published research only. Device outputs can exceed retinal exposure limits (Ostrin 2024) and retinal damage is reported (Liu 2023).', ['CON-RETINAL-INJURY'], ['red', 'NIR_IRA'], ['OSTRIN2024', 'LIU2023']),
    ('CI-NO-UV-SELF-TREATMENT', 'No ultraviolet self-treatment', 'Ultraviolet exposure causes erythema, photokeratitis, photoaging and skin cancer; clinical ultraviolet phototherapy is given under medical supervision. This app has no ultraviolet functions.', ['CON-SKIN-CANCER', 'CON-PHOTOKERATITIS'], ['UVC', 'UVB', 'UVA'], ['ICNIRP2004', 'IARC55-1992', 'ELMETS2019', 'SENGILLO2021']),
    ('CI-GERMICIDAL-UVC', 'Germicidal 254 nm lamps must not expose people', 'Direct exposure to conventional germicidal lamps causes photokeratitis and skin erythema (case series and ICNIRP statement).', ['CON-PHOTOKERATITIS'], ['UVC'], ['ICNIRP2020UVC', 'SENGILLO2021']),
    ('CI-BRIGHT-LIGHT-THERAPY', 'Bright light therapy: hypomania and other side effects', 'Reviewed side effects of bright light therapy include hypomania (relevant in bipolar disorder) and autonomic activation; trials were run with clinical screening.', ['CON-SAD', 'CON-MDD'], VIS, ['TERMAN2005', 'LAM2016']),
    ('CI-NIGHT-SHIFT', 'Melanopic light recommendations do not apply to night shift workers', 'The consensus recommendations were written for healthy adults with regular daytime schedules; the source excludes night shift work and notes special considerations for children, older people and clinical populations.', ['CON-CIRCADIAN-DISRUPTION'], VIS, ['BROWN2022']),
    ('CI-PBM-THERMAL', 'High power density photobiomodulation can heat tissue', 'The MASCC/ISOO guideline marks several intra-oral protocols (417-1000 mW/cm2) as having a potential thermal effect and says parameters must not be interchanged or extrapolated.', ['CON-ORAL-MUCOSITIS'], ['red', 'NIR_IRA'], ['ZADIK2019']),
    ('CI-IR-EYE', 'Infrared and intense light: protect the eyes', 'Chronic high infrared exposure of the lens is linked to cataract; near-infrared gives no visual warning.', ['CON-CATARACT'], ['NIR_IRA', 'longwave_IR'], ['ICNIRP2013']),
]

# ---------------------------------------------------------------- helpers

UNIT_OK = {
    'wavelength': {'nm'}, 'bandwidth': {'nm'}, 'irradiance': {'mW/cm2', 'W/m2', 'uW/cm2'}, 'illuminance': {'lx'}, 'luminance': {'cd/m2'},
    'duration': {'s', 'min', 'h'}, 'energy_density': {'J/cm2', 'mJ/cm2', 'J/m2'}, 'area': {'cm2', 'mm2', 'm2'}, 'distance': {'cm', 'mm', 'm'},
    'melanopic_edi': {'lx'}, 'count': {'count'},
}
ALIASES = {'lux': 'lx', 'mw/cm2': 'mW/cm2', 'mw/cm²': 'mW/cm2', 'µw/cm2': 'uW/cm2', 'µw/cm²': 'uW/cm2', 'w/m2': 'W/m2', 'w/m²': 'W/m2',
           'j/cm2': 'J/cm2', 'j/cm²': 'J/cm2', 'mj/cm2': 'mJ/cm2', 'j/m2': 'J/m2', 'sec': 's', 'seconds': 's', 'minutes': 'min', 'mins': 'min',
           'hours': 'h', 'hr': 'h', 'hrs': 'h', 'cm²': 'cm2', 'mm²': 'mm2'}
FIELD = {'wavelength_nm': 'wavelength', 'bandwidth_nm': 'bandwidth', 'irradiance': 'irradiance', 'illuminance_lx': 'illuminance', 'luminance_cd_m2': 'luminance',
         'duration': 'duration', 'energy_density': 'energy_density', 'area': 'area', 'distance': 'distance', 'melanopic_edi': 'melanopic_edi'}
TEXTF = {'orientation': 'orientation', 'anatomical_location': 'anatomical_location', 'time_of_day': 'time_of_day', 'frequency': 'frequency', 'study_period': 'period', 'population': 'population'}


def norm_unit(u):
    if not u:
        return None, ''
    u = str(u).strip()
    head = re.split(r'[\s(]', u, maxsplit=1)[0]
    rest = u[len(head):].strip()
    h = ALIASES.get(head.lower(), head)
    return h, rest


def num_forms(x):
    out = set()
    if isinstance(x, (int, float)):
        out.add(('%g' % x))
        if float(x).is_integer():
            i = int(x)
            out |= {str(i), f'{i:,}', f'{i:,}'.replace(',', ' '), f'{i:,}'.replace(',', '\u2009'), f'{i:,}'.replace(',', '\u202f')}
        else:
            out.add(str(x))
            out.add(('%g' % x).replace('.', '·'))
    return out


def in_quote(v, quote):
    q = (quote or '').replace('\u00a0', ' ')
    vals = v if isinstance(v, list) else [v]
    for x in vals:
        if not any(re.search(r'(?<![\d.])' + re.escape(f) + r'(?![\d])', q) for f in num_forms(x)):
            return False
    return True


def prov(pub, p, note=None):
    out = {'publication': pub}
    loc = p.get('where')
    if loc:
        out['location'] = str(loc)[:300]
    n = note
    if p.get('quote'):
        qn = f'Source text: "{p["quote"]}"'
        n = f'{n}. {qn}' if n else qn
    if n:
        out['note'] = n[:1000]
    return out


def unavailable(field):
    if field in TEXTF.values():
        return {'status': 'unavailable', 'value': None}
    canon = {'wavelength': 'nm', 'bandwidth': 'nm', 'irradiance': 'mW/cm2', 'illuminance': 'lx', 'luminance': 'cd/m2', 'duration': 's',
             'energy_density': 'J/cm2', 'area': 'cm2', 'distance': 'cm', 'melanopic_edi': 'lx'}[field]
    return {'status': 'unavailable', 'value': None, 'unit': canon}


def parse_num(v):
    if isinstance(v, bool):
        return None
    if isinstance(v, (int, float)):
        return v
    if isinstance(v, list) and len(v) == 2 and all(isinstance(a, (int, float)) and not isinstance(a, bool) for a in v):
        return [v[0], v[1]] if v[0] <= v[1] else [v[1], v[0]]
    return None


def quantity(field, p, pub, ctx, notes):
    """Extracted parameter -> quantity object; anything not storable becomes unavailable plus a note."""
    if not p:
        return unavailable(field)
    v = parse_num(p.get('value'))
    unit, qual = norm_unit(p.get('unit'))
    conv = None
    if unit == 'W/cm2' and field == 'irradiance' and v is not None:
        f = 1000
        v = [a * f for a in v] if isinstance(v, list) else v * f
        unit, conv = 'mW/cm2', 'converted from W/cm2 (x1000)'
    if unit == 'kJ/m2' and field == 'energy_density' and v is not None:
        v = [a * 1000 for a in v] if isinstance(v, list) else v * 1000
        unit, conv = 'J/m2', 'converted from kJ/m2 (x1000)'
    if v is None and field == 'distance' and str(p.get('unit')).strip() == 'inch':
        m_ = re.match(r'^\s*([0-9.]+)\s*inch', str(p.get('value')))
        if m_:
            v, unit, conv = round(float(m_.group(1)) * 2.54, 2), 'cm', f'converted from {m_.group(1)} inch (x2.54)'
    if 'per nm' in str(p.get('unit')) or 'unverified' in str(p.get('unit')):
        v = None  # spectral irradiance or an unit the extractor could not confirm: kept as a note only
    if v is None or unit not in UNIT_OK[field] or (isinstance(v, (int, float)) and v == 0):
        notes.append(f'{field.replace("_", " ")}: reported as "{p.get("value")}{" " + str(p.get("unit")) if p.get("unit") else ""}" ({p.get("where") or "source"}); not stored as a value because it is not a single figure in an accepted unit.')
        L(f'- {ctx} {field}: kept as note (value {p.get("value")!r}, unit {p.get("unit")!r})')
        return unavailable(field)
    st = p.get('status') or 'reported'
    note_bits = []
    if qual:
        note_bits.append(f'Unit as written: {p.get("unit")}')
    if conv:
        note_bits.append(conv)
        st = 'derived'
    if st == 'reported' and not in_quote(v, p.get('quote')):
        st = 'derived'
        note_bits.append('The figure is not written in the quoted sentence itself; it was computed from, or read next to, that text by the extractor')
        L(f'- {ctx} {field}: {v} {unit} marked derived (not literally in quote)')
    if st == 'derived':
        if p.get('formula'):
            note_bits.append(f'Derived: {p["formula"]}')
        if not note_bits:
            note_bits.append('Derived by the extractor')
    return {'status': st, 'value': v, 'unit': unit, 'provenance': prov(pub, p, '; '.join(note_bits) or None)}


def tquantity(p, pub):
    if not p or p.get('value') in (None, '', []):
        return {'status': 'unavailable', 'value': None}
    v = p['value']
    if isinstance(v, list):
        v = '–'.join(str(a) for a in v) + (f' {p["unit"]}' if p.get('unit') and p['unit'] not in ('text', 'description', 'as stated') else '')
    elif not isinstance(v, str):
        v = str(v) + (f' {p["unit"]}' if p.get('unit') and p['unit'] not in ('text', 'description', 'as stated') else '')
    return {'status': 'reported', 'value': str(v)[:500], 'provenance': prov(pub, p)}


def spd(p, pub):
    if not p or not p.get('value'):
        return {'status': 'unavailable', 'value': None}
    return {'status': 'reported', 'description': str(p['value'])[:500], 'provenance': prov(pub, p)}


def regions_of(rs):
    out = [r for r in (rs or []) if r in REGIONS]
    return out


def tags_of(rs):
    return ['broadband'] if 'broadband' in (rs or []) else []


def clip(s, n):
    s = str(s)
    return s if len(s) <= n else s[:n - 1] + '…'


# ---------------------------------------------------------------- build

def _merge_round4():
    for name, src in (('TARGETS', R4.TARGETS), ('MECHS', R4.MECHS), ('CONDS', R4.CONDS), ('HW', R4.HW), ('M', R4.M), ('SKIP_PROTOCOLS', R4.SKIP_PROTOCOLS)):
        dst = globals()[name]
        clash = set(dst) & set(src)
        if clash:
            raise SystemExit(f'round4: {name} already has {sorted(clash)}')
        dst.update(src)
    OCULAR_DIRECT.update(R4.OCULAR_DIRECT)


def main():
    _merge_round4()
    pubs = {}
    workers = {}
    researchers = {}
    for f in sorted(glob.glob(os.path.join(EXT, '*.json'))):
        d = json.load(open(f, encoding='utf-8'))
        w = d['worker']
        for p in d['publications']:
            p['_worker'] = w
            if p['key'] in MERGE_PUBS:
                tgt = MERGE_PUBS[p['key']]
                workers.setdefault('merge', []).append(p)
                continue
            pubs[p['key']] = p
        for r in d.get('researchers', []):
            k = r['name'].split()[-1].upper().replace('-', '')
            if k in researchers:
                researchers[k]['key_publications'] = sorted(set(researchers[k]['key_publications']) | set(r.get('key_publications', [])))
                researchers[k]['regions'] = sorted(set(researchers[k].get('regions', [])) | set(r.get('regions', [])))
            else:
                researchers[k] = dict(r)
    for p in EXTRA_PUBS:
        p['_worker'] = 'integrator'
        pubs[p['key']] = p
    # round 2 (2026-12-23): new sources and amendments to existing ones (extraction/round2, brief AMENDMENT-BRIEF.md)
    for f in sorted(glob.glob(os.path.join(EXT, 'round2', '*.json'))):
        d = json.load(open(f, encoding='utf-8'))
        w = 'round2/' + d['worker']
        for p in d.get('publications', []):
            p['_worker'] = w
            pubs[p['key']] = p
        for r in d.get('researchers', []):
            k = r['name'].split()[-1].upper().replace('-', '')
            if k in researchers:
                researchers[k]['key_publications'] = sorted(set(researchers[k].get('key_publications', [])) | set(r.get('key_publications', [])))
            else:
                researchers[k] = dict(r)
        for a in d.get('amendments', []):
            p = pubs.get(a['key'])
            if p is None:
                print('amendment for unknown key', a['key'])
                sys.exit(1)
            for k, v in (a.get('set') or {}).items():
                if v not in (None, '', []):
                    p[k] = v
            p['verified_via'] = list(p.get('verified_via') or []) + list(a.get('add_verified_via') or [])
            p['findings'] = list(p.get('findings') or []) + list(a.get('findings_add') or [])
            p['limitations'] = list(p.get('limitations') or []) + list(a.get('limitations_add') or [])
            for pp in a.get('protocol_params') or []:
                tgt = p['protocols'][pp['protocol_index']]
                for k, v in (pp.get('params') or {}).items():
                    if v:
                        tgt['params'][k] = v
            p['protocols'] = list(p.get('protocols') or []) + list(a.get('add_protocols') or [])
            if a.get('corrections'):
                p['_checks'] = list(p.get('_checks') or []) + list(a['corrections'])
            p['_amended_by'] = sorted(set(p.get('_amended_by', [])) | {w})
            L(f'- {a["key"]} amended by {w}: ' + ', '.join(x for x in ['set ' + '/'.join((a.get('set') or {}).keys()) if a.get('set') else '', f'{len(a.get("protocol_params") or [])} protocol updates' if a.get('protocol_params') else '', f'{len(a.get("add_protocols") or [])} protocols added' if a.get('add_protocols') else '', 'checks noted' if a.get('corrections') else ''] if x))
    # round 4 (2026-12-24, v0.5.2): Veto 2020 and its references (extraction/round4, brief BRIEF-VETO.md)
    r4_add, r4_enrich, r4_audit = R4.load(ROOT, L)
    clash = set(r4_add) & set(pubs)
    if clash:
        raise SystemExit(f'round4: duplicate publication keys {sorted(clash)}')
    pubs.update(r4_add)
    for r in R4.researchers(ROOT):
        k = r['name'].split()[-1].upper().replace('-', '')
        k = re.sub(r'[^A-Z0-9]', '', unicodedata.normalize('NFKD', k).encode('ascii', 'ignore').decode())
        if k in researchers:
            researchers[k]['key_publications'] = sorted(set(researchers[k].get('key_publications', [])) | set(r.get('key_publications', [])))
            researchers[k]['regions'] = sorted(set(researchers[k].get('regions', [])) | set(r.get('regions', [])))
        else:
            researchers[k] = dict(r)
    # merged publications contribute protocols/effects under the surviving key
    for p in workers.get('merge', []):
        tgt = pubs[MERGE_PUBS[p['key']]]
        tgt.setdefault('_merged', []).append(p)
        tgt['findings'] = tgt.get('findings', []) + [x for x in p.get('findings', []) if x not in tgt.get('findings', [])]
        tgt['regions'] = [r for r in REGIONS if r in set(tgt.get('regions') or []) | set(p.get('regions') or [])]
        L(f'- merged {p["key"]} into {MERGE_PUBS[p["key"]]} (same DOI)')

    pid = lambda k: 'PUB-' + re.sub(r'[^A-Z0-9-]', '', k.upper())
    rid = {}
    for k, r in researchers.items():
        rid[r['name']] = 'RES-' + re.sub(r'[^A-Z0-9]', '', k)

    out = {k: [] for k in ['publications', 'researchers', 'targets', 'mechanisms', 'objectives', 'conditions', 'effects', 'protocols', 'recommendations', 'contraindications', 'hardware']}
    eff_ids = {}
    used_t, used_m, used_c, used_h = set(), set(), set(), set()

    def pub_researchers(p):
        ids = []
        for n in p.get('priority_researchers', []) or []:
            for name, i in rid.items():
                if name.split()[-1].lower() == n.split()[-1].lower() and i not in ids:
                    ids.append(i)
        for name, i in rid.items():
            r = researchers[i[4:]] if i[4:] in researchers else None
        return ids

    # pass 1: publications
    for key, p in pubs.items():
        pub_id = pid(key)
        rec = {'id': pub_id, 'verification': dict(VER_SOURCE, note=clip(f'Checked by fetching: {", ".join(p.get("verified_via") or [])}. Read: {p.get("read")}.', 1000)),
               'provenance': {'source': 'research/light-biology/extraction/' + p['_worker'] + '.json', 'prepared_by': PROV['prepared_by'], 'note': f'Kind: {p.get("kind")}'},
               'title': clip(p['title'], 600), 'authors': p['authors'] or ['(authors not shown on the source page)'],
               'study_design': p['study_design'], 'evidence': p['evidence'], 'certainty': 'not_assessed'}
        if p.get('_checks'):
            rec['notes'] = clip('Value and citation checks (2026-12-23): ' + ' | '.join(p['_checks']), 4000)
        if p.get('_amended_by'):
            rec['provenance']['note'] += '; amended by ' + ', '.join(p['_amended_by'])
        if p.get('year'):
            rec['year'] = int(p['year'])
        j = p.get('journal')
        if j:
            vol = ', '.join(x for x in [f'vol {p["volume"]}' if p.get('volume') else '', f'issue {p["issue"]}' if p.get('issue') else '', f'pp {p["pages"]}' if p.get('pages') else ''] if x)
            rec['journal'] = clip(j + (f' ({vol})' if vol else ''), 300)
        if p.get('doi'):
            rec['doi'] = p['doi']
        if p.get('pmid'):
            rec['pmid'] = str(p['pmid'])
        if p.get('url') and str(p['url']).startswith('https://'):
            rec['url'] = p['url']
        if p.get('population'):
            rec['population'] = clip(p['population'], 1000)
        ss = p.get('sample_size')
        if ss and isinstance(ss.get('value'), int) and ss['value'] > 0:
            st = 'reported' if in_quote(ss['value'], ss.get('quote')) else 'derived'
            q = {'status': st, 'value': ss['value'], 'unit': 'count', 'provenance': prov(pub_id, ss, None if st == 'reported' else 'Counted from the quoted text')}
            rec['sample_size'] = q
        else:
            rec['sample_size'] = {'status': 'unavailable', 'value': None, 'unit': 'count'}
        rec['findings'] = [clip(x, 2000) for x in p.get('findings', []) if x]
        rec['limitations'] = [clip(x, 2000) for x in p.get('limitations', []) if x]
        rs = regions_of(p.get('regions'))
        if rs:
            rec['regions'] = rs
        t = tags_of(p.get('regions')) + ([p['kind']] if p.get('kind') else [])
        if t:
            rec['tags'] = t
        rr = pub_researchers(p)
        if rr:
            rec['researchers'] = rr
        out['publications'].append(rec)

    def eff_record(key, i, e, pub_id):
        mk = f'{key}:E{i}'
        m = M.get(mk)
        if not m:
            print('missing effect mapping', mk)
            sys.exit(1)
        target, mech, conds, _, modes = m
        rs = regions_of(e.get('regions')) or (['longwave_IR'] if target == 'TGT-CARDIO-THERMAL' else None)
        fb_note = None
        if not rs:
            # region not stated by the extractor: use the publication's, else the recorded fallback
            rs = regions_of(pubs[key].get('regions'))
        if not rs and key in REGION_FALLBACK:
            rs, fb_note = REGION_FALLBACK[key]
        if not rs:
            print('no region', mk)
            sys.exit(1)
        eid = f'EFF-{re.sub(r"[^A-Z0-9-]", "", key.upper())}-{i + 1}'
        eff_ids[mk] = eid
        rec = {'id': eid, 'verification': dict(VER_SOURCE, note='Effect summarised from the cited publication.'), 'title': clip(e['title'], 300), 'regions': rs,
               'target': target, 'response': clip(e.get('response') or e['title'], 3000), 'direction': e['direction'], 'objectives': [],
               'publications': [pub_id], 'evidence': e['evidence'], 'certainty': 'not_assessed'}
        if target == 'TGT-CARDIO-THERMAL' and not regions_of(e.get('regions')):
            rec['uncertainties'] = ['The exposure is whole-body heat, not a defined optical waveband; listed under longer-wave infrared for navigation only.']
        if fb_note:
            rec['uncertainties'] = rec.get('uncertainties', []) + [fb_note]
        wl = e.get('wavelength_nm')
        if wl:
            notes = []
            wl = dict(wl, unit=wl.get('unit') or 'nm')
            q = quantity('wavelength', wl, pub_id, mk, notes)
            if q['status'] != 'unavailable':
                rec['wavelength'] = q
        if mech:
            rec['mechanism'] = mech
            used_m.add(mech)
        if conds:
            rec['conditions'] = conds
            used_c.update(conds)
            rec['objectives'] = sorted({CONDS[c][1] for c in conds})
        if not rec['objectives']:
            rec['objectives'] = ['OBJ-PREVENTION'] if e['direction'] == 'harmful' else ['OBJ-OPTIMIZATION']
        u = [x for x in (e.get('uncertainties') or []) if x]
        if u:
            rec['uncertainties'] = rec.get('uncertainties', []) + [clip(x, 1000) for x in u]
        if e.get('mechanism') and not str(e['mechanism']).lower().startswith(('not ', 'n/a')):
            rec['notes'] = clip('Mechanism as described by the source: ' + e['mechanism'], 2000)
        if modes:
            rec['related_modes'] = modes
        if tags_of(e.get('regions')):
            rec['tags'] = ['broadband']
        used_t.add(target)
        return rec

    # pass 2: effects and protocols
    r4_protocols = []
    for key, p in pubs.items():
        pub_id = pid(key)
        srcs = [(key, p)] + [(key, q) for q in p.get('_merged', [])]
        ei = 0
        for _, src in srcs:
            for e in src.get('effects') or []:
                mk_src = f'{src["key"]}:E{(src.get("effects") or []).index(e)}'
                rec = eff_record(src['key'], (src.get('effects') or []).index(e), e, pub_id)
                out['effects'].append(rec)
        pi = 0
        for _, src in srcs:
            for i, pr in enumerate(src.get('protocols') or []):
                mk = f'{src["key"]}:P{i}'
                if mk in SKIP_PROTOCOLS:
                    L(f'- {mk} not stored as a protocol: {SKIP_PROTOCOLS[mk]}')
                    continue
                m = M.get(mk)
                if not m:
                    print('missing protocol mapping', mk)
                    sys.exit(1)
                target, _, conds, hw, modes = m
                pi += 1
                prid = f'PRO-{re.sub(r"[^A-Z0-9-]", "", key.upper())}-{pi}'
                notes = []
                params = pr.get('params') or {}
                rs = regions_of(pr.get('regions')) or regions_of(p.get('regions'))
                if not rs and key in REGION_FALLBACK:
                    rs = REGION_FALLBACK[key][0]
                    notes.append(REGION_FALLBACK[key][1])
                if not rs:
                    print('protocol without region', mk)
                    sys.exit(1)
                objective = {'prevention': 'OBJ-PREVENTION', 'optimization': 'OBJ-OPTIMIZATION', 'therapeutic': 'OBJ-THERAPEUTIC'}[pr['objective']]
                rec = {'id': prid, 'verification': dict(VER_SOURCE, note='Parameters copied from the cited publication where stated; missing ones are unavailable.'),
                       'title': clip(pr['title'], 300), 'protocol_type': pr['protocol_type'], 'objective': objective, 'conditions': conds, 'target': target,
                       'publications': [pub_id], 'regions': rs}
                for k in ['wavelength_nm', 'bandwidth_nm']:
                    rec[FIELD[k]] = quantity(FIELD[k], params.get(k), pub_id, mk, notes)
                rec['spd'] = spd(params.get('spd_description'), pub_id)
                for k in ['irradiance', 'illuminance_lx', 'luminance_cd_m2', 'duration', 'energy_density', 'area', 'distance']:
                    rec[FIELD[k]] = quantity(FIELD[k], params.get(k), pub_id, mk, notes)
                if params.get('melanopic_edi'):
                    rec['melanopic_edi'] = quantity('melanopic_edi', params.get('melanopic_edi'), pub_id, mk, notes)
                for k, f in TEXTF.items():
                    rec[f] = tquantity(params.get(k), pub_id)
                rec['ocular'] = mk in OCULAR_DIRECT
                if pr.get('ocular') and not rec['ocular']:
                    notes.append('Route: light reaches the eyes through ordinary viewing (room, daylight, light box or screen); not eye-targeted delivery.')
                oc = [clip(x, 1000) for x in (pr.get('outcomes') or []) if x]
                if pr.get('effect_size'):
                    oc.append(clip('Effect size: ' + pr['effect_size'], 1000))
                if pr.get('control'):
                    oc.append(clip('Control: ' + pr['control'], 1000))
                rec['outcomes'] = oc
                rec['adverse_effects'] = [clip(x, 1000) for x in (pr.get('adverse_effects') or []) if x] or ['Not reported in what was read']
                if hw:
                    rec['equipment'] = hw
                    used_h.update(hw)
                if pr.get('hardware'):
                    rec['equipment_note'] = clip('As described by the source: ' + pr['hardware'], 2000)
                rec['evidence'] = src['evidence'] if src['evidence'] != 'established_clinical_or_guideline' or pr['protocol_type'] == 'clinical' else src['evidence']
                rec['certainty'] = 'not_assessed'
                rec['consumer_display_feasibility'] = 'unknown'
                if modes:
                    rec['related_modes'] = modes
                cis = []
                if rec['ocular'] and any(r in ('red', 'NIR_IRA') for r in rs):
                    cis.append('CI-NO-OCULAR-PBM')
                if any(r in ('UVC', 'UVB', 'UVA') for r in rs):
                    cis.append('CI-NO-UV-SELF-TREATMENT')
                if key == 'ZADIK2019':
                    cis.append('CI-PBM-THERMAL')
                if key in ('LAM2016', 'TERMAN1998', 'TERMAN2001'):
                    cis.append('CI-BRIGHT-LIGHT-THERAPY')
                if cis:
                    rec['contraindications'] = cis
                stated_ci = [x for x in (pr.get('contraindications') or []) if x and 'not stated' not in x.lower()]
                if stated_ci:
                    notes.append('Contraindications or exclusions stated by the source: ' + '; '.join(stated_ci))
                tg = tags_of(pr.get('regions'))
                if pr.get('condition'):
                    notes.append(f'Condition as stated: {pr["condition"]}')
                if notes:
                    rec['notes'] = clip(' '.join(notes), 4000)
                if tg:
                    rec['tags'] = tg
                used_t.add(target)
                used_c.update(conds)
                out['protocols'].append(rec)
                if key in r4_add:
                    r4_protocols.append((mk, prid, pr, p, rec))

    # round 4: the new protocols get a round-3 style audit entry built from their extraction
    r4_entries = [R4.protocol_audit(mk, prid, pr, p, R4.profile_of(mk, rec)) for mk, prid, pr, p, rec in r4_protocols]
    # round 3 (v0.5.1): source audit of every protocol field, effect attributes and identifiers
    audit_rows, audit_conflicts, audit_corrections = R3.apply(out, ROOT, L, [('research/light-biology/extraction/round4 (generated by scripts/light_biology_round4.py)', {'protocols': r4_entries})])
    for fix in EFFECT_FIXES:
        fix(out)

    # recommendations
    for (rid_, title, obj, conds, popn, rpubs, reffs, summary, rs, params, prec, ocular, hw, modes) in RECS:
        rec = {'id': rid_, 'verification': dict(VER_SOURCE, note='Wording and values checked against the cited guideline or consensus; not yet reviewed by a scientist, so not approved as guidance.'),
               'title': title, 'objective': obj, 'conditions': conds, 'population': popn, 'supporting_publications': [pid(k) for k in rpubs],
               'supporting_protocols': [], 'supporting_effects': [eff_ids[e] for e in reffs], 'evidence_summary': summary, 'regions': rs}
        for f in ['wavelength', 'irradiance', 'illuminance', 'duration', 'energy_density', 'distance']:
            rec[f] = unavailable(f)
        main_pub = pid(rpubs[0])
        for f, val in params.items():
            if val is None:
                continue
            if f == 'time_of_day':
                continue
            if f == 'melanopic_edi':
                v, q = val
                rec['melanopic_edi'] = {'status': 'reported', 'value': v, 'unit': 'lx', 'provenance': {'publication': main_pub, 'location': 'Recommendations', 'note': f'Source text: "{q}"'}}
            else:
                v, q, unit, loc = val
                rec[f] = {'status': 'reported', 'value': v, 'unit': unit, 'provenance': {'publication': main_pub, 'location': loc, 'note': f'Source text: "{q}". Exposure limit, not a dose to aim for.'}}
        tod = params.get('time_of_day')
        rec['time_of_day'] = {'status': 'reported', 'value': tod, 'provenance': {'publication': main_pub, 'location': 'Recommendations'}} if tod else {'status': 'unavailable', 'value': None}
        rec['frequency'] = {'status': 'unavailable', 'value': None}
        if hw:
            rec['hardware'] = hw
            used_h.update(hw)
        rec['precautions'] = prec
        rec['ocular'] = rid_ in OCULAR_RECS
        rec['status'] = 'proposed'
        if modes:
            rec['related_modes'] = modes
        rec['contraindications'] = {'REC-MEL-DAYTIME': ['CI-NIGHT-SHIFT'], 'REC-MEL-EVENING': ['CI-NIGHT-SHIFT'], 'REC-MEL-SLEEP': ['CI-NIGHT-SHIFT'], 'REC-ICNIRP-UV': ['CI-NO-UV-SELF-TREATMENT', 'CI-GERMICIDAL-UVC'],
                                    'REC-RLRL-CAUTION': ['CI-NO-OCULAR-PBM'], 'REC-ICNIRP-IR-EYE': ['CI-IR-EYE']}.get(rid_, [])
        used_c.update(conds)
        out['recommendations'].append(rec)

    prot_by_id = {r['id']: r for r in out['protocols']}
    for a in APPS:
        apubs = [pid(k) for k in a['pubs']]
        rec = {'id': a['id'], 'verification': dict(VER_SOURCE, note='Application summary written from the cited records; every number is in those records. Not reviewed by a scientist, so not approved as guidance.'),
               'title': a['title'], 'objective': a['objective'], 'conditions': a['conditions'], 'population': a['population'], 'supporting_publications': apubs,
               'supporting_protocols': [r['id'] for r in out['protocols'] if set(r['publications']) & set(apubs)],
               'supporting_effects': [r['id'] for r in out['effects'] if set(r['publications']) & set(apubs)],
               'evidence_summary': a['summary'], 'regions': a['regions']}
        src = prot_by_id.get(a['from_protocol']) if a['from_protocol'] else None
        if a['from_protocol'] and not src:
            print('application source protocol missing', a['from_protocol'])
            sys.exit(1)
        for f in ['wavelength', 'irradiance', 'illuminance', 'duration', 'energy_density', 'distance']:
            q = src.get(f) if src else None
            rec[f] = json.loads(json.dumps(q)) if q else unavailable(f)
        for f in ['time_of_day', 'frequency']:
            q = src.get(f) if src else None
            rec[f] = json.loads(json.dumps(q)) if q else {'status': 'unavailable', 'value': None}
        if src and src.get('channels') and rec['wavelength'].get('status') == 'unavailable':
            rec['wavelength']['reason_note'] = 'The source protocol has discrete spectral channels (' + ', '.join(f"{c['label']} {c['wavelength'].get('value')} nm" for c in src['channels']) + f'); see {src["id"]}. They are not a continuous range.'
        if src and src.get('melanopic_edi'):
            rec['melanopic_edi'] = src['melanopic_edi']
        rec['hardware'] = a['hardware']
        used_h.update(a['hardware'])
        ha = HW_ASSESS.get(a['id'])
        if ha:
            rec['hardware_assessment'] = [dict(hardware=h, **{'class': c}, protocols=ps, reason=r) for (h, c, ps, r) in ha]
            for (h, c, ps, r) in ha:
                used_h.add(h)
                for x in ps:
                    if x not in prot_by_id:
                        print('hardware assessment: unknown protocol', x)
                        sys.exit(1)
        rec['precautions'] = a['precautions']
        rec['contraindications'] = a['contra']
        rec['ocular'] = False
        rec['status'] = 'proposed'
        if a['modes']:
            rec['related_modes'] = a['modes']
        rec['tags'] = a['tags']
        if src:
            rec['notes'] = f'Parameters copied unchanged from {src["id"]} ({src["title"]}).'
        used_c.update(a['conditions'])
        out['recommendations'].append(rec)

    for (cid, title, desc, conds, rs, cpubs) in CONTRA:
        out['contraindications'].append({'id': cid, 'verification': dict(VER_SOURCE, note='Summarises the cited sources.'), 'title': title, 'description': desc,
                                         'conditions': conds, 'regions': rs, 'publications': [pid(k) for k in cpubs]})
        used_c.update(conds)

    for tid, (name, system, desc, rs) in TARGETS.items():
        if tid in used_t:
            out['targets'].append({'id': tid, 'verification': VER_CURATED, 'name': name, 'system': system, 'description': desc, 'regions': rs})
    for mid, (name, desc, tg, mpubs) in MECHS.items():
        if mid in used_m:
            out['mechanisms'].append({'id': mid, 'verification': dict(VER_SOURCE, note='Description summarises the cited publications.'), 'name': name, 'description': desc,
                                      'targets': [t for t in tg if t in used_t], 'publications': [pid(k) for k in mpubs]})
    for cid, (name, obj) in CONDS.items():
        if cid in used_c:
            out['conditions'].append({'id': cid, 'verification': VER_CURATED, 'name': name, 'objectives': [obj]})
    for hid, (name, kind, rs, desc, dev) in HW.items():
        if hid in used_h or dev or hid in R4.HW:
            h = {'id': hid, 'verification': VER_CURATED, 'name': name, 'kind': kind, 'regions': rs, 'description': desc}
            if dev:
                h['device_profile'] = dev
            out['hardware'].append(h)

    # researchers
    pubkeys = set(pubs)
    for k, r in sorted(researchers.items()):
        rec = {'id': rid[r['name']], 'verification': dict(VER_SOURCE, note=clip(f'Role: {r.get("role")} ({r.get("role_basis")}).', 1000)), 'name': r['name']}
        if r.get('affiliation'):
            rec['affiliation'] = clip(r['affiliation'], 300)
        if r.get('specialization'):
            rec['specialization'] = r['specialization']
        if r.get('profile_url') and str(r['profile_url']).startswith('https://'):
            rec['profile_url'] = r['profile_url']
        kp = [pid(x) for x in r.get('key_publications', []) if x in pubkeys]
        if kp:
            rec['publications'] = kp
        rs = regions_of(r.get('regions'))
        if rs:
            rec['regions'] = rs
        role = r.get('role') or ''
        if k == 'ZIMMERMAN':
            rec['verification']['note'] = 'Role: author of a hypothesis paper (optical engineering, company affiliation); no experimental study by him was verified here, and no institutional profile was found.'
            rec['tags'] = ['hypothesis author']
            out['researchers'].append(rec)
            continue
        rec['tags'] = ['communicator'] if 'communicator' in role and 'both' not in role else (['researcher', 'communicator'] if role == 'both' else ['researcher'])
        out['researchers'].append(rec)
    # publication -> researcher links also from researcher records
    by_pub = {}
    for r in out['researchers']:
        for pp in r.get('publications', []):
            by_pub.setdefault(pp, set()).add(r['id'])
    for p in out['publications']:
        ids = list(dict.fromkeys((p.get('researchers') or []) + sorted(by_pub.get(p['id'], []))))
        if ids:
            p['researchers'] = ids

    # round 4 (v0.5.2): interactions, exposure sources, mechanism status, enrichment
    R4.apply(out, ROOT, L, r4_enrich, pid)
    R4.reference_audit(ROOT, out, pid, L)

    ds = {'schema': 'vlp-knowledge/1',
          'dataset': {'id': 'light-biology', 'title': 'Light and human biology: verified publications, effects and exposure protocols', 'version': DATASET_VERSION, 'kind': 'full', 'synthetic': False,
                      'created_at': TODAY, 'license': 'CC BY 4.0 (dataset compilation; cited works keep their own copyright)',
                      'provenance': {'prepared_by': PROV['prepared_by'], 'source': 'Publications fetched from PubMed, PubMed Central, publishers, guideline bodies and institutional repositories; extraction files in research/light-biology/extraction',
                                     'method': 'Values copied only where the source states them, with location and quoted text; missing values unavailable; derived values marked; no scientific review yet', 'note': 'Reviewed practical recommendations: none yet. Recommendations are proposed, pending scientific review.'},
                      'description': 'Representative coverage of ultraviolet, visible, near-infrared and longer-wave infrared effects on human biology for prevention, optimization and therapy. Published protocols and recommendations are separate; feasibility is not efficacy.'},
          }
    for k, v in out.items():
        ds[k] = v
    with open(OUT, 'w', encoding='utf-8') as fh:
        json.dump(ds, fh, ensure_ascii=False, indent=1)
        fh.write('\n')
    counts = {k: len(v) for k, v in out.items()}
    with open(LOG, 'w', encoding='utf-8') as fh:
        fh.write('# Conversion log (generated by scripts/build-light-biology.py)\n\n')
        fh.write('Counts: ' + ', '.join(f'{k} {v}' for k, v in counts.items()) + '\n\n')
        fh.write('\n'.join(log) + '\n')
    with open(os.path.join(ROOT, 'research', 'light-biology', 'round3-audit.json'), 'w', encoding='utf-8') as fh:
        json.dump({'note': 'Generated by scripts/build-light-biology.py from extraction/round3; read by scripts/science-report.py for the audit matrix and conflict list.',
                   'rows': audit_rows, 'conflicts': audit_conflicts, 'corrections': audit_corrections}, fh, ensure_ascii=False, indent=1)
        fh.write('\n')
    print(json.dumps(counts))


if __name__ == '__main__':
    main()
