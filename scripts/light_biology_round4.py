"""Round 4 (v0.5.2, dataset 1.2.0): Veto P. "Daylighting: why infra-red should
be explored" (Lighting Res Technol 2020;52(3):443-447) and its 53 references.

Inputs: research/light-biology/extraction/round4/*.json (one file per research
worker, brief BRIEF-VETO.md on top of extraction/BRIEF.md). This module
1. decides which extracted publications become records (EXCLUDE lists the
   references left out and why; EXISTING the ones already in the dataset,
   which are enriched instead of duplicated),
2. supplies the target, mechanism, condition and hardware mappings the
   builder needs for the new effects and protocols,
3. turns each new protocol's extracted parameters into a round-3 style audit
   entry (every one of the 17 fields classified, with a reason for each gap),
4. after the build, adds the v0.5.2 fields: effect interactions
   (complementary, antagonistic, additive), exposure-source applicability on
   every effect and protocol, mechanism status and alternative views, and the
   enrichment of existing records.
Rules: nothing is estimated; a value is stored only where the source states
it (or derived with its formula); quotes and locations come from the
extraction files; preclinical work stays labelled as such; no protocol is
written for a display that the display cannot physically reproduce.
"""
import glob
import json
import os
import re

STAMP = '2026-12-24 (round 4 source extraction)'
PREPARED = 'Claude (AI assistant) for Virtual Light Panel v0.5.2'
VIS = ['violet_blue', 'green', 'yellow_amber', 'red']
FIELDS = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'melanopic_edi', 'duration', 'energy_density',
          'area', 'distance', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population']
WFIELD = {'wavelength': 'wavelength_nm', 'bandwidth': 'bandwidth_nm', 'spd': 'spd_description', 'irradiance': 'irradiance', 'illuminance': 'illuminance_lx',
          'luminance': 'luminance_cd_m2', 'melanopic_edi': 'melanopic_edi', 'duration': 'duration', 'energy_density': 'energy_density', 'area': 'area',
          'distance': 'distance', 'orientation': 'orientation', 'anatomical_location': 'anatomical_location', 'time_of_day': 'time_of_day',
          'frequency': 'frequency', 'period': 'study_period', 'population': 'population'}

# ---------------------------------------------------------------- audit of the 53 references
# Excluded references: verified to exist (or not), but not stored as records.
EXCLUDE = {
    'BOYCE2004': (2, 'Commentary on interior lighting research; no biological effect of light exposure (verified record: Lighting Res Technol 36(4):283-293).'),
    'NEEMAN1976': (4, 'Social survey of attitudes to sunlight in buildings; no physiological measurement.'),
    'HEERWAGEN2005': (12, 'Post-occupancy satisfaction survey of one building; no biological effect of light exposure.'),
    'CHAUVEL1982': (13, 'Review of window glare and visual discomfort; lighting design, not light biology.'),
    'CHINAZZO2018': (14, 'Light level and thermal perception; the authors attribute the effect to expectation (psychological), not physiology.'),
    'KAHN2009': (15, 'Psychology essay on nature and technological nature; no light exposure.'),
    'KAHN2008': (16, 'Real window view versus a plasma-screen view versus a blank wall; compares views, not light exposure.'),
    'REIMCHEN1987': (10, 'Correlates colour-deficiency frequencies with twilight length across populations; no light-exposure data.'),
    'PIAZENA2010': (38, 'Could not be verified from an accessible source: the PubMed page for the id found was a different paper, the Wiley page failed, and Europe PMC was rate-limited; the existence of the article was seen only on a library catalogue page. Because of this, the letter\'s claim that therapeutic red and near-infrared levels overlap the range of daylight near-infrared irradiance is recorded as unverified, and no irradiance figure from it was stored.'),
    'SHUI2015': (39, 'Retracted in 2020 for duplicate publication (retraction notice PMC7437375); not used as evidence.'),
}
# Extra sources found during the audit but not stored (not part of the 53).
EXTRA_NOT_STORED = {
    'DOE2010LIGHTING': 'US Department of Energy consumer lighting guide (2010): states incandescent bulbs waste 90% of their energy as heat, but has no spectral or infrared measurement; not a scientific source for the database.',
}
# References already in the dataset: enriched, not duplicated.
EXISTING = {'BARRETT2013': 26, 'VATANSEVER2012': 40, 'JEFFERY2025': None}
# Protocols extracted but not stored, with the reason (logged).
SKIP_PROTOCOLS = {
    'ALBARRACIN2011:P1': 'the bright white light damage model is the harm being prevented, not an exposure protocol (kept as effect EFF-ALBARRACIN2011-2)',
    'QU2010:P0': 'parameters came from a summary of the chapter abstract without verbatim quotes; not stored as numbers',
    'ROJAS2011:P0': 'summarises Eells 2003 methanol model, already stored as PRO-EELLS2003-1',
    'DESMET2006:P1': 'summarises Eells 2003 methanol model, already stored as PRO-EELLS2003-1',
    'ROBERT2015:P0': 'in vitro study: no exposure parameters in the abstract that could be read (Karger page refused automated access)',
}
# eye-targeted delivery (device aimed at the eye); everything else keeps ocular false
OCULAR_DIRECT = {'KAYNEZHAD2016:P0', 'IVANDIC2008:P0', 'IVANDIC2012:P0', 'MERRY2017:P0'}

# PubMed ids confirmed by the repository's own reference check (scripts/check-references.mjs,
# run in GitHub Actions because this environment cannot reach NCBI): the DOI was looked up in
# PubMed (esearch by DOI, one hit) and the PubMed title matched the record's title.
PMIDS = {
    'ALBARRACIN2011': '21421867',
    'ALBARRACIN2012': '22372425',
    'DIFFEY2016': '26846677',
    'FRENCH2013': '23644222',
    'GAWNE2017': '27979713',
    'GKOTSI2014': '24631333',
    'HOBDAY2016': '25800796',
    'HOLICK1980': '6251551',
    'IVANDIC2012': '22235969',
    'KAYNEZHAD2016': '27664904',
    'LAENG2007': '17451775',
    'LAGREZE2017': '28927495',
    'LIMA2014': '23873594',
    'OBRADOVIC2009': '18566853',
    'ODINOKOV2018': '29227581',
    'QU2010': '20238037',
    'SANDERSON2018': '29472564',
    'SIVAPATHASUNTHARAM2019': '31181197',
    'VATANSEVER2012': '23833705',
}
PMID_SOURCE = 'PubMed id confirmed by the repository reference check (NCBI esearch by DOI, single hit, title matched); see docs/science/REFERENCE-AUDIT.md.'

# ---------------------------------------------------------------- new classification records
TARGETS = {
    'TGT-RETINA-GLIA': ('Retinal glia (Müller cells and microglia)', 'visual', 'Supporting cells of the retina; in the cited rat light-damage studies they are the cells whose stress and activation are measured.', ['red']),
    'TGT-MACULA': ('Macula (age-related macular degeneration, drusen)', 'visual', 'Central retina affected in age-related macular degeneration; the cited studies are uncontrolled case series with eye-directed light.', ['yellow_amber', 'red', 'NIR_IRA']),
    'TGT-VISUAL-PATHWAY': ('Visual pathway in amblyopia', 'visual', 'Visual acuity of the amblyopic eye; the cited study aimed a laser at the macula.', ['NIR_IRA']),
    'TGT-BRAIN-ISCHEMIA': ('Brain tissue after ischaemia and reperfusion (animal models)', 'nervous', 'Hippocampal and cortical neurons in rat models of cardiac-arrest-like global ischaemia and of stroke; light delivered through the scalp.', ['NIR_IRA']),
    'TGT-SKELETAL-MUSCLE': ('Skeletal muscle (performance, fatigue and repair)', 'musculoskeletal', 'Skeletal muscle exposed to red or near-infrared light before or after exercise or injury.', ['red', 'NIR_IRA']),
    'TGT-JOINT-INFLAMMATION': ('Inflamed joints and periarticular tissue', 'musculoskeletal', 'Joints and surrounding tissue in inflammatory and rheumatic disease models and trials.', ['red', 'NIR_IRA']),
    'TGT-BONE-IMPLANT': ('Alveolar bone and the bone-implant interface', 'musculoskeletal', 'Bone healing around dental implants and biomaterials.', ['red', 'NIR_IRA']),
    'TGT-SUBCUTANEOUS-FAT': ('Subcutaneous fat (body contour)', 'skin', 'Subcutaneous adipose tissue in body-contouring studies of red light.', ['red']),
    'TGT-THYMUS-IMMUNE': ('Thymus and bone marrow (immune ageing)', 'immune', 'Lymphoid organs whose age-related decline a hypothesis paper proposes light could reverse; untested.', ['red', 'NIR_IRA']),
    'TGT-THERMAL-COMFORT': ('Thermal sensation and comfort', 'other', 'How warm a person feels; daylight infrared adds radiant heat.', ['NIR_IRA', 'longwave_IR']),
    'TGT-DAYLIGHT-NONVISUAL': ('Non-visual effects of daylight (eye and skin, unexplained part)', 'other', 'Benefits attributed to daylight that the cited letter says lack a physiological explanation; the infrared hypothesis is untested.', VIS + ['NIR_IRA']),
}
MECHS = {
    'MEC-COX-WAVELENGTH-MODULATION': ('Wavelength-specific modulation of cytochrome c oxidase (activation or inhibition)',
        'Near-infrared wavelengths can change cytochrome c oxidase activity in opposite directions: in isolated enzyme and mitochondria 810 nm raised activity while 750 nm and 950 nm lowered it, and 750 + 950 nm together lowered it more (Sanderson 2018). The authors propose that brief COX inhibition at reperfusion limits the burst of reactive oxygen species. Cellular and animal evidence only.',
        ['TGT-MITOCHONDRIA-CCO', 'TGT-BRAIN-ISCHEMIA'], ['SANDERSON2018', 'STRUBAKOS2020']),
    'MEC-NO-PHOTORELEASE': ('Light-driven nitric oxide release (from haem proteins and nitrite)',
        'Quirk and Whelan (2020) argue that no reliable demonstration of a light-induced mechanistic effect on cytochrome c oxidase exists, and propose that nitric oxide production by cytochrome c oxidase (nitrite reduction) and by haemoglobin and myoglobin, with photorelease of nitric oxide, may be the core of photobiomodulation. A hypothesis from a review.',
        ['TGT-MITOCHONDRIA-CCO'], ['QUIRK2020']),
    'MEC-CHROMATIC-DEFOCUS': ('Chromatic cues in eye growth (longitudinal chromatic aberration)',
        'The eye focuses short and long wavelengths at different depths, and animal studies show the eye can use this chromatic difference to tell the sign of defocus and adjust its growth. The direction of the effect of red or blue narrow-band light differs between species (chick and guinea pig versus tree shrew and rhesus monkey).',
        ['TGT-EYE-GROWTH'], ['RUCKER2013', 'GAWNE2017', 'CHAKRABORTY2018', 'TROILO2019']),
    'MEC-OUTDOOR-DOPAMINE': ('Bright outdoor light and retinal dopamine (proposed basis of myopia protection)',
        'Reviews propose that the higher light levels outdoors raise retinal dopamine release, which slows eye growth; the association of time outdoors with less myopia is better established than the mechanism.',
        ['TGT-EYE-GROWTH'], ['FRENCH2013', 'LAGREZE2017']),
    'MEC-RETINAL-PRECONDITIONING': ('Red light preconditioning of the retina against light damage',
        'In albino rats, 670 nm light given before, during or after a damaging bright white light exposure reduced photoreceptor death and glial stress; proposed to act through mitochondrial cytochrome c oxidase. Animal evidence only; the damaging light was broadband white, not narrow-band blue.',
        ['TGT-RETINA-PHOTORECEPTOR-MITO', 'TGT-RETINA-GLIA'], ['ALBARRACIN2011', 'ALBARRACIN2012', 'QU2010']),
    'MEC-DOSE-RATE': ('Dose rate and reciprocity: equal radiant exposure need not give equal effects',
        'Radiant exposure H = E x t (J/cm2 = W/cm2 x s). Reviews of photobiomodulation state that reciprocity between irradiance and time may not hold, so the same J/cm2 delivered at a different irradiance can give a different effect, and that both irradiance and time have lower and upper limits (biphasic response). Doses should be reported as irradiance and time, not J/cm2 alone.',
        ['TGT-MITOCHONDRIA-CCO'], ['CHUNG2012', 'ROJAS2011', 'HUANG2009']),
    'MEC-DAYLIGHT-IR-HYPOTHESIS': ('Daylight infrared as a contributor to the non-visual benefits of daylight (hypothesis)',
        'Veto (2020) proposes that the infrared part of daylight, which common fluorescent and LED lamps lack, may explain some benefits of daylight that have no physiological explanation yet. The letter calls the link theoretical and untested, and says most evidence on long wavelengths comes from animal studies.',
        ['TGT-DAYLIGHT-NONVISUAL'], ['VETO2020']),
}
CONDS = {
    'CON-AMD': ('Age-related macular degeneration', 'OBJ-THERAPEUTIC'),
    'CON-AMBLYOPIA': ('Amblyopia in adolescents and adults', 'OBJ-THERAPEUTIC'),
    'CON-BRAIN-ISCHEMIA': ('Stroke and brain ischaemia-reperfusion injury (animal models)', 'OBJ-THERAPEUTIC'),
    'CON-MUSCLE': ('Muscle performance, fatigue and repair', 'OBJ-OPTIMIZATION'),
    'CON-RHEUMATIC': ('Inflammatory and rheumatic joint disease', 'OBJ-THERAPEUTIC'),
    'CON-DENTAL': ('Oral and dental disorders and implant healing', 'OBJ-THERAPEUTIC'),
    'CON-BODY-CONTOUR': ('Subcutaneous fat and body contour', 'OBJ-OPTIMIZATION'),
    'CON-IMMUNE-AGEING': ('Age-related thymic involution (hypothesis)', 'OBJ-PREVENTION'),
    'CON-THERMAL-COMFORT': ('Thermal comfort under daylight', 'OBJ-OPTIMIZATION'),
}
HW = {
    'HW-INCANDESCENT': ('Incandescent and halogen lamps', 'lamp', VIS + ['NIR_IRA', 'longwave_IR'],
        'Thermal lamps. Jeffery et al. (2025) state that light from older incandescent lighting has significant longer-wavelength components, unlike white LEDs. Not used as a light-therapy device in the cited studies.', None),
    'HW-LED-GENERAL': ('White LED and fluorescent general lighting', 'lamp', VIS,
        'Typical electric general lighting covers about 380-780 nm (Knoop et al. 2020, Table 1). Veto (2020) states that the infrared portion is insignificant in the most commonly used fluorescent and LED lamps, and that adding infrared to them would greatly decrease their energy efficiency; Jeffery et al. (2025) state that white LED lighting, warm or cool, has few if any wavelengths over 650 nm.', None),
}
# effect -> (target, mechanism, conditions, None, modes); protocol -> (target, None, conditions, hardware, modes)
M = {
    'KAYNEZHAD2016:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, []),
    'KAYNEZHAD2016:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], []),
    'SIVAPATHASUNTHARAM2019:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, []),
    'SIVAPATHASUNTHARAM2019:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], []),
    'KOKKINOPOULOS2013:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, []),
    'KOKKINOPOULOS2013:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], []),
    'GKOTSI2014:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AGEING-VISION'], None, []),
    'GKOTSI2014:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-AGEING-VISION'], ['HW-RED-LED'], []),
    'GENEVA2016:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AMD'], None, []),
    'IVANDIC2008:E0': ('TGT-MACULA', None, ['CON-AMD'], None, []),
    'IVANDIC2008:P0': ('TGT-MACULA', None, ['CON-AMD'], ['HW-PBM-LASER'], []),
    'MERRY2017:E0': ('TGT-MACULA', 'MEC-CCO-PHOTOACCEPTOR', ['CON-AMD'], None, []),
    'MERRY2017:P0': ('TGT-MACULA', None, ['CON-AMD'], ['HW-RED-LED', 'HW-NIR-LED'], []),
    'EELLS2004:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-RETINAL-TOXICITY'], None, []),
    'IVANDIC2012:E0': ('TGT-VISUAL-PATHWAY', None, ['CON-AMBLYOPIA'], None, []),
    'IVANDIC2012:P0': ('TGT-VISUAL-PATHWAY', None, ['CON-AMBLYOPIA'], ['HW-PBM-LASER'], []),
    'ALBARRACIN2011:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-RETINAL-PRECONDITIONING', ['CON-RETINAL-INJURY'], None, []),
    'ALBARRACIN2011:E1': ('TGT-RETINA-HAZARD', None, ['CON-RETINAL-INJURY'], None, []),
    'ALBARRACIN2011:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-RETINAL-INJURY'], ['HW-RED-LED'], []),
    'QU2010:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-RETINAL-PRECONDITIONING', ['CON-RETINAL-INJURY'], None, []),
    'EELLS2008:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-RETINAL-INJURY'], None, []),
    'EELLS2008:P0': ('TGT-RETINA-PHOTORECEPTOR-MITO', None, ['CON-RETINAL-INJURY'], ['HW-RED-LED'], []),
    'ALBARRACIN2012:E0': ('TGT-RETINA-GLIA', 'MEC-RETINAL-PRECONDITIONING', ['CON-RETINAL-INJURY'], None, []),
    'ALBARRACIN2012:P0': ('TGT-RETINA-GLIA', None, ['CON-RETINAL-INJURY'], ['HW-RED-LED'], []),
    'RUCKER2013:E0': ('TGT-EYE-GROWTH', 'MEC-CHROMATIC-DEFOCUS', ['CON-MYOPIA'], None, []),
    'GAWNE2017:E0': ('TGT-EYE-GROWTH', 'MEC-CHROMATIC-DEFOCUS', ['CON-MYOPIA'], None, []),
    'GAWNE2017:E1': ('TGT-EYE-GROWTH', 'MEC-CHROMATIC-DEFOCUS', ['CON-MYOPIA'], None, []),
    'GAWNE2017:P0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], ['HW-RED-LED'], []),
    'GAWNE2017:P1': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], [], []),
    'CHAKRABORTY2018:E0': ('TGT-EYE-GROWTH', 'MEC-CHROMATIC-DEFOCUS', ['CON-MYOPIA'], None, []),
    'FRENCH2013:E0': ('TGT-EYE-GROWTH', 'MEC-OUTDOOR-DOPAMINE', ['CON-MYOPIA'], None, []),
    'CUI2013:E0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], None, []),
    'LAGREZE2017:P0': ('TGT-EYE-GROWTH', None, ['CON-MYOPIA'], ['HW-DAYLIGHT'], []),
    'LAENG2007:E0': ('TGT-RETINA-CONES', None, [], None, []),
    'SANDERSON2018:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-COX-WAVELENGTH-MODULATION', [], None, []),
    'SANDERSON2018:E1': ('TGT-MITOCHONDRIA-CCO', 'MEC-COX-WAVELENGTH-MODULATION', [], None, []),
    'SANDERSON2018:E2': ('TGT-MITOCHONDRIA-CCO', 'MEC-COX-WAVELENGTH-MODULATION', [], None, []),
    'SANDERSON2018:E3': ('TGT-MITOCHONDRIA-CCO', 'MEC-COX-WAVELENGTH-MODULATION', [], None, []),
    'SANDERSON2018:E4': ('TGT-BRAIN-ISCHEMIA', 'MEC-COX-WAVELENGTH-MODULATION', ['CON-BRAIN-ISCHEMIA'], None, []),
    'SANDERSON2018:P0': ('TGT-BRAIN-ISCHEMIA', None, ['CON-BRAIN-ISCHEMIA'], ['HW-NIR-LED'], []),
    'SANDERSON2018:P1': ('TGT-MITOCHONDRIA-CCO', None, [], ['HW-NIR-LED'], []),
    'STRUBAKOS2020:E0': ('TGT-BRAIN-ISCHEMIA', 'MEC-COX-WAVELENGTH-MODULATION', ['CON-BRAIN-ISCHEMIA'], None, []),
    'STRUBAKOS2020:P0': ('TGT-BRAIN-ISCHEMIA', None, ['CON-BRAIN-ISCHEMIA'], ['HW-NIR-LED'], []),
    'CHUNG2012:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-DOSE-RATE', [], None, []),
    'ENWEMEKA2000:E0': ('TGT-BODY-OPTICS', 'MEC-NIR-PENETRATION', [], None, []),
    'ROJAS2011:E0': ('TGT-RETINA-PHOTORECEPTOR-MITO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-RETINAL-INJURY'], None, []),
    'QUIRK2020:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-NO-PHOTORELEASE', [], None, []),
    'SCHIFFER2009:E0': ('TGT-CORTEX', None, ['CON-MDD'], None, []),
    'SCHIFFER2009:P0': ('TGT-CORTEX', None, ['CON-MDD'], ['HW-TRANSCRANIAL-LED'], []),
    'FERRARESI2012:E0': ('TGT-SKELETAL-MUSCLE', 'MEC-CCO-PHOTOACCEPTOR', ['CON-MUSCLE'], None, []),
    'BJORDAL2011:E0': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], None, []),
    'AVCI2013FAT:E0': ('TGT-SUBCUTANEOUS-FAT', None, ['CON-BODY-CONTOUR'], None, []),
    'LOPESMARTINS2007:E0': ('TGT-JOINT-INFLAMMATION', None, ['CON-RHEUMATIC'], None, []),
    'CARROLL2014:E0': ('TGT-ORAL-MUCOSA', None, ['CON-DENTAL'], None, []),
    'OBRADOVIC2009:E0': ('TGT-BONE-IMPLANT', None, ['CON-DENTAL'], None, []),
    'ODINOKOV2018:E0': ('TGT-THYMUS-IMMUNE', None, ['CON-IMMUNE-AGEING'], None, []),
    'DESMET2006:E0': ('TGT-MITOCHONDRIA-CCO', 'MEC-CCO-PHOTOACCEPTOR', ['CON-ORAL-MUCOSITIS', 'CON-RETINAL-TOXICITY'], None, []),
    'DESMET2006:P0': ('TGT-ORAL-MUCOSA', None, ['CON-ORAL-MUCOSITIS'], ['HW-RED-LED'], []),
    'LIMA2014:E0': ('TGT-WOUND', None, [], None, []),
    'LIMA2014:P0': ('TGT-WOUND', None, [], ['HW-PBM-LASER'], []),
    'VETO2020:E0': ('TGT-DAYLIGHT-NONVISUAL', 'MEC-DAYLIGHT-IR-HYPOTHESIS', [], None, []),
    'KNOOP2020:E0': ('TGT-CIRCADIAN-CLOCK', 'MEC-CIRCADIAN-PHASE', ['CON-SLEEP-QUALITY'], None, ['L.01']),
    'KNOOP2020:E1': ('TGT-THERMAL-COMFORT', 'MEC-THERMAL-INJURY', ['CON-THERMAL-COMFORT'], None, []),
    'HOLICK1980:E0': ('TGT-SKIN-EPIDERMIS', 'MEC-PREVITAMIN-D3', ['CON-VITAMIN-D'], None, []),
    'ROBERT2015:E0': ('TGT-SKIN-DERMIS', 'MEC-IRA-MITO-RETROGRADE', ['CON-PHOTOAGING'], None, []),
    'DIFFEY2016:E0': ('TGT-SKIN-DERMIS', None, ['CON-PHOTOAGING'], None, []),
    'BAROLET2016:E0': ('TGT-SKIN-DERMIS', 'MEC-THERMAL-INJURY', [], None, []),
}

# Curated effects replacing the extracted ones where one extracted effect mixed
# several wavelengths, or where the harm being prevented needs its own record.
CURATED_EFFECTS = {
    'SANDERSON2018': [
        dict(title='750 nm near-infrared inhibits cytochrome c oxidase (isolated enzyme and mitochondria)', regions=['NIR_IRA'],
             wavelength_nm={'value': 750, 'unit': 'nm', 'where': 'Abstract', 'quote': 'two NIR wavelengths (750 nm and 950 nm) that reduced the activity of isolated COX'},
             target='COX', mechanism='Light interaction with COX lowering its activity (authors\' model)',
             response='Isolated COX activity reduced by about 5-6%; isolated mitochondria respiration reduced 24-25% (750 or 950 nm)', direction='context_dependent', evidence='cellular_or_laboratory',
             uncertainties=['In vitro only (bovine liver COX, rat liver mitochondria)', 'Small effect on isolated enzyme', 'Wavelength scan bandwidth 8 nm; LEDs about +/-30 nm',
                            '750 nm sits on the boundary between the red and near-infrared bands used here (red 620-750 nm, near-infrared 750-1400 nm); it is filed under near-infrared, as the authors describe it']),
        dict(title='810 nm near-infrared activates cytochrome c oxidase (isolated enzyme and mitochondria)', regions=['NIR_IRA'],
             wavelength_nm={'value': 810, 'unit': 'nm', 'where': 'Abstract; Results', 'quote': '810 nm'},
             target='COX', mechanism='COX activation',
             response='810 nm increased COX activity and mitochondrial oxygen consumption; it gave no protection in the cell and rat injury models', direction='context_dependent', evidence='cellular_or_laboratory',
             uncertainties=['In vitro only for the activation', 'No neuroprotection (OGD cells, rat global ischaemia)']),
        dict(title='950 nm near-infrared inhibits cytochrome c oxidase and lowers mitochondrial membrane potential', regions=['NIR_IRA'],
             wavelength_nm={'value': 950, 'unit': 'nm', 'where': 'Abstract', 'quote': 'two NIR wavelengths (750 nm and 950 nm) that reduced the activity of isolated COX'},
             target='COX', mechanism='Light interaction with COX lowering its activity (authors\' model)',
             response='COX activity and respiration reduced; transiently lower mitochondrial membrane potential in HT22 neurons during irradiation (only 950 nm could be tested by fluorescence)', direction='context_dependent', evidence='cellular_or_laboratory',
             uncertainties=['In vitro only', 'Membrane potential assay possible for 950 nm only']),
        dict(title='750 + 950 nm together: additive inhibition of cytochrome c oxidase', regions=['NIR_IRA'],
             wavelength_nm=None, target='COX', mechanism='Additive COX inhibition by two wavelengths',
             response='Combined 750 + 950 nm gave a 10% reduction in COX-specific oxygen consumption (versus about 5-6% for either alone) and a 34% reduction in mitochondrial respiration (versus 24-25%)', direction='context_dependent', evidence='cellular_or_laboratory',
             uncertainties=['In vitro, under the study\'s experimental conditions only']),
        dict(title='COX-inhibitory near-infrared through the scalp at reperfusion reduces hippocampal neuron loss (rat)', regions=['NIR_IRA'],
             wavelength_nm=None, target='brain', mechanism='Transient COX inhibition limiting the reperfusion burst of reactive oxygen species (authors\' model)',
             response='Untreated ischaemia/reperfusion: 86% CA1 neuron loss (abstract; 88% in the Results text); 750 and/or 950 nm groups: 11% to 35% loss; 810 nm gave no neuroprotection; no measurable brain temperature rise (<0.1 C)', direction='beneficial', evidence='animal',
             uncertainties=['Preclinical: rat model of global brain ischaemia; no human data', 'Irradiance stated inconsistently (200 mW/cm2 arrays, 50 mW/cm2 at the scalp)', 'Light reaching the brain not measured']),
    ],
}
# The damaging exposure in Albarracin 2011, kept as an effect so that the protective
# 670 nm effect can point to it.
EXTRA_EFFECTS = {
    'ALBARRACIN2011': [
        dict(title='Bright white fluorescent light damages photoreceptors in albino rats (light-damage model)', regions=VIS,
             wavelength_nm=None, target='retina', mechanism='Light-induced photoreceptor degeneration (damage model)',
             response='24 h of 1000 lux white fluorescent light at the cage floor in rats reared in dim (5 lux) light caused photoreceptor death', direction='harmful', evidence='animal',
             uncertainties=['Albino rats reared in dim light are unusually sensitive; this is a damage model, not a human exposure level', 'Broadband white fluorescent light, not narrow-band blue']),
    ],
}

# ---------------------------------------------------------------- protocol audit overrides
PROFILE = {
    'GAWNE2017:P0': 'narrowband_visible', 'GAWNE2017:P1': 'narrowband_visible', 'LAGREZE2017:P0': 'observational_or_review',
}
BASIS = {'LAGREZE2017:P0': 'evidence_synthesis', 'DESMET2006:P0': 'evidence_synthesis', 'EELLS2008:P0': 'evidence_synthesis'}
# field overrides: protocol -> field -> round-3 style entry
OVERRIDE = {
    'SANDERSON2018:P0': {
        'wavelength': {'status': 'not_applicable', 'reason': 'Two discrete LED bands (750 nm and 950 nm) given alone or together; see channels.'},
        'bandwidth': {'status': 'not_applicable', 'reason': 'Per channel; the paper describes the LEDs as having a broader bandwidth (about +/-30 nm) than the 8 nm scan.'},
        'irradiance': {'status': 'conflicting', 'value': 50, 'unit': 'mW/cm2', 'location': 'Methods (Administration of NIR treatment)', 'quote': 'Power density at the scalp surface was 50 mW/cm2',
                       'reason': 'The same paper also says the arrays were operated with an energy density of 200 mW/cm2 (Methods, light-emitting diodes); not explained. Whether the value is per wavelength or for both arrays is not stated.'},
        'energy_density': {'status': 'conflicting', 'value': 360, 'unit': 'J/cm2', 'derivation': 'H = E x t = 0.050 W/cm2 x 7200 s at the scalp surface (both inputs reported); with the 200 mW/cm2 array figure it would be 1440 J/cm2',
                           'reason': 'Derived from a conflicting irradiance; the paper states no J/cm2.'},
    },
    'STRUBAKOS2020:P0': {
        'wavelength': {'status': 'not_applicable', 'reason': 'Two discrete LED bands (750 nm and 950 nm) given together; see channels.'},
        'duration': {'status': 'not_applicable', 'reason': 'Differs per arm (120 min in Protocol 1, 240 min in Protocol 2); see arms.'},
        'energy_density': {'status': 'not_applicable', 'reason': 'Differs per arm; derived H = 0.2 W/cm2 x 7200 s = 1440 J/cm2 (2 h) and x 14400 s = 2880 J/cm2 (4 h) at the LED rating, not at the brain; see arms.'},
    },
    'MERRY2017:P0': {
        'wavelength': {'status': 'not_applicable', 'reason': 'Three discrete bands from two devices (670 nm; 590 nm and 790 nm); see channels.'},
        'bandwidth': {'status': 'not_applicable', 'reason': 'Per channel; see channels.'},
        'irradiance': {'status': 'not_applicable', 'reason': 'Given for the 670 nm device only; see channels.'},
        'energy_density': {'status': 'not_applicable', 'reason': 'Given per device (670 nm: 4-7.68 J/cm2; 590/790 nm: 0.1 J/cm2 per treatment); see channels.'},
        'duration': {'status': 'not_applicable', 'reason': 'Per device: 670 nm 88 +/- 8 s; 590/790 nm 35 s; see channels.'},
    },
    'GAWNE2017:P0': {'illuminance': {'status': 'not_applicable', 'reason': 'Differs per arm (steady 527 lux, flickering 329 lux); see arms.'},
                     'bandwidth': {'status': 'reported', 'value': 20, 'unit': 'nm', 'quote': 'long-wavelength (red, 626 ± 10 nm)', 'location': 'Abstract', 'derivation': 'Printed as 626 +/- 10 nm: a 20 nm band (10 nm either side of the peak)'}},
    'GAWNE2017:P1': {'illuminance': {'status': 'not_applicable', 'reason': 'Differs per arm (steady 601 lux, flickering 252 lux); see arms.'},
                     'bandwidth': {'status': 'reported', 'value': 20, 'unit': 'nm', 'quote': 'short-wavelength (blue, 464 ± 10 nm) light-emitting diodes', 'location': 'Abstract', 'derivation': 'Printed as 464 +/- 10 nm: a 20 nm band (10 nm either side of the peak)'}},
    'LIMA2014:P0': {'irradiance': {'status': 'derived', 'value': 31, 'unit': 'mW/cm2', 'quote': 'semiconductor diode AsGaAl, continuous emission, 9 mW, 670 nm, 0.031 W/cm(2)', 'location': 'Abstract',
                                   'derivation': '0.031 W/cm2 as printed = 31 mW/cm2 (unit scaling only)', 'original': '0.031 W/cm2'}},
    'ALBARRACIN2011:P0': {
        'energy_density': {'status': 'conflicting', 'value': 9, 'unit': 'J/cm2', 'location': 'Methods (author manuscript)', 'quote': 'This treatment protocol produced an energy fluence of 9J/cm2 at eye level.',
                           'reason': 'The printed fluence does not follow from the printed irradiance and time: 60 mW/cm2 x 180 s = 10.8 J/cm2, not 9 J/cm2. The paper\'s own figure is kept; the difference is recorded, not corrected.'},
    },
    'SANDERSON2018:P1': {'duration': {'status': 'reported', 'value': [2, 3], 'unit': 'min', 'location': 'Methods', 'quote': 'over a 3-min interval of irradiation',
                                      'note': '3 min for the COX assay, 2 min for respiration and membrane potential (Methods).'}},
}
CHANNELS = {
    'SANDERSON2018:P0': [
        {'label': '750 nm LED array', 'wavelength': {'status': 'reported', 'value': 750, 'unit': 'nm', 'location': 'Methods', 'quote': '750 nm, LED750-66-60'}},
        {'label': '950 nm LED array', 'wavelength': {'status': 'reported', 'value': 950, 'unit': 'nm', 'location': 'Methods', 'quote': '950 nm, LED950-66-60'}},
    ],
    'STRUBAKOS2020:P0': [
        {'label': '750 nm LED array', 'wavelength': {'status': 'reported', 'value': 750, 'unit': 'nm', 'location': 'Methods', 'quote': 'LED750-66-60 and LED950-66-60'}},
        {'label': '950 nm LED array', 'wavelength': {'status': 'reported', 'value': 950, 'unit': 'nm', 'location': 'Methods', 'quote': 'LED750-66-60 and LED950-66-60'}},
    ],
    'MERRY2017:P0': [
        {'label': '670 nm device (Warp10)', 'wavelength': {'status': 'reported', 'value': 670, 'unit': 'nm', 'location': 'Methods', 'quote': 'wavelength 670 ± 15 nm delivering 50–80 mW/cm2 (4–7.68 J/cm2)'},
         'bandwidth': {'status': 'derived', 'value': 30, 'unit': 'nm', 'location': 'Methods', 'quote': 'wavelength 670 ± 15 nm delivering 50–80 mW/cm2 (4–7.68 J/cm2)', 'derivation': 'Printed as 670 +/- 15 nm: a 30 nm band'},
         'irradiance': {'status': 'reported', 'value': [50, 80], 'unit': 'mW/cm2', 'location': 'Methods', 'quote': 'wavelength 670 ± 15 nm delivering 50–80 mW/cm2 (4–7.68 J/cm2)'},
         'energy_density': {'status': 'reported', 'value': [4, 7.68], 'unit': 'J/cm2', 'location': 'Methods', 'quote': 'wavelength 670 ± 15 nm delivering 50–80 mW/cm2 (4–7.68 J/cm2)'},
         'note': '88 +/- 8 s per treatment (Methods).'},
        {'label': '590 nm channel (Gentlewaves, pulsed 2.5 Hz)', 'wavelength': {'status': 'reported', 'value': 590, 'unit': 'nm', 'location': 'Methods', 'quote': 'wavelengths of 590 ±8 nm at 4 mW and 790 ± 60 nm at 0.6 mW'},
         'optical_power': {'status': 'reported', 'value': 4, 'unit': 'mW', 'location': 'Methods', 'quote': 'wavelengths of 590 ±8 nm at 4 mW and 790 ± 60 nm at 0.6 mW'},
         'note': '35 s per treatment with the 790 nm channel; 0.1 J/cm2 per treatment for the device (Methods).'},
        {'label': '790 nm channel (Gentlewaves, pulsed 2.5 Hz)', 'wavelength': {'status': 'reported', 'value': 790, 'unit': 'nm', 'location': 'Methods', 'quote': 'wavelengths of 590 ±8 nm at 4 mW and 790 ± 60 nm at 0.6 mW'},
         'optical_power': {'status': 'reported', 'value': 0.6, 'unit': 'mW', 'location': 'Methods', 'quote': 'wavelengths of 590 ±8 nm at 4 mW and 790 ± 60 nm at 0.6 mW'}},
    ],
}
CONFLICTS = {
    'ALBARRACIN2011:P0': [{'what': 'radiant exposure of the 670 nm treatment', 'values': ['9 J/cm2 (printed)', '10.8 J/cm2 (60 mW/cm2 x 180 s)'],
                           'where': ['Methods (author manuscript)', 'computed from the same sentence'], 'kind': 'arithmetic',
                           'note': 'The printed fluence is kept; the arithmetic difference is flagged, not corrected.'}],
    'SANDERSON2018:P0': [{'what': 'irradiance of the transcranial near-infrared treatment', 'values': ['200 mW/cm2 (LED arrays)', '50 mW/cm2 (at the scalp surface)'],
                          'where': ['Methods, light-emitting diodes', 'Methods, administration of NIR treatment'], 'kind': 'substantive',
                          'note': 'The paper gives both without explaining the difference, and does not say whether a value is per wavelength or for both arrays. The scalp-surface value is stored; the array value is in the reason.'}],
    'MERRY2017:P0': [{'what': 'publication year', 'values': ['2017 (as cited in the letter and the journal issue)', '2016 Dec 18 (online, as PubMed Central shows)'],
                      'where': ['Acta Ophthalmol 95(4)', 'PMC record'], 'kind': 'rounding', 'note': 'Online ahead of the issue; the issue year is stored.'}],
}
ARMS = {
    'SANDERSON2018:P0': [
        {'label': 'Ischaemia/reperfusion, untreated', 'role': 'control', 'light_condition': 'No light', 'note': '86% CA1 neuron loss (abstract; 88% in the Results text). n 7-12 per group (Methods).'},
        {'label': 'Sham operated', 'role': 'control', 'light_condition': 'No ischaemia'},
        {'label': '750 nm, 950 nm, or 750 + 950 nm through the scalp for 120 min from reperfusion', 'role': 'intervention', 'light_condition': 'COX-inhibitory near-infrared', 'note': '11% to 35% CA1 neuron loss across the inhibitory groups.'},
        {'label': '810 nm through the scalp', 'role': 'comparator', 'light_condition': 'COX-activating near-infrared', 'note': 'No neuroprotection.'},
    ],
    'STRUBAKOS2020:P0': [
        {'label': 'Protocol 1: 750 + 950 nm for 120 min from reperfusion', 'role': 'intervention', 'light_condition': '200 mW/cm2 LEDs 1.5 cm from the shaved scalp, 120 min', 'note': 'Infarct 21% smaller at 24 h, 25% at 7 days (p < 0.05). Derived H = 1440 J/cm2 at the LED rating.'},
        {'label': 'Protocol 2: 750 + 950 nm for 240 min from reperfusion', 'role': 'intervention', 'light_condition': '200 mW/cm2 LEDs 1.5 cm from the shaved scalp, 240 min', 'note': 'Chronic T2 infarct 52% smaller at 7 and 14 days. Derived H = 2880 J/cm2 at the LED rating.'},
        {'label': 'Untreated stroke (transient MCAO)', 'role': 'control', 'light_condition': 'No light'},
    ],
    'GAWNE2017:P0': [
        {'label': 'Steady red 626 nm', 'role': 'intervention', 'light_condition': 'Steady narrow-band red ambient light, 527 lux, 13 days'},
        {'label': 'Flickering red 626 nm', 'role': 'intervention', 'light_condition': 'Pseudo-random step flicker, 329 lux, 13 days'},
        {'label': 'Broadband colony lighting', 'role': 'control', 'light_condition': 'Normal colony fluorescent lighting'},
    ],
    'GAWNE2017:P1': [
        {'label': 'Steady blue 464 nm', 'role': 'intervention', 'light_condition': 'Steady narrow-band blue ambient light, 601 lux, 13 days'},
        {'label': 'Flickering blue 464 nm', 'role': 'intervention', 'light_condition': 'Pseudo-random step flicker, 252 lux, 13 days'},
        {'label': 'Broadband colony lighting', 'role': 'control', 'light_condition': 'Normal colony fluorescent lighting'},
    ],
}
NOT_APPLICABLE = {
    'tissue_pbm': {'illuminance': 'Photometric illuminance does not describe a red or near-infrared tissue exposure.',
                   'luminance': 'Luminance does not describe a red or near-infrared tissue exposure.',
                   'melanopic_edi': 'Melanopic EDI does not apply to red or near-infrared photobiomodulation.'},
    'narrowband_visible': {'melanopic_edi': 'Not reported for a narrow-band ambient LED study; melanopic EDI is not the measure used.', 'luminance': 'Ambient lighting study measured by illuminance, not luminance.'},
    'observational_or_review': {},
}
IN_VITRO = {'SANDERSON2018:P1'}
AMBIENT = {'GAWNE2017:P0', 'GAWNE2017:P1', 'LAGREZE2017:P0'}


def round4_files(root):
    return sorted(f for f in glob.glob(os.path.join(root, 'research', 'light-biology', 'extraction', 'round4', '*.json')))


def load(root, log):
    """Publications to add (key -> extracted record) and enrichments for existing ones."""
    add, enrich, audit = {}, {}, []
    for f in round4_files(root):
        d = json.load(open(f, encoding='utf-8'))
        w = 'round4/' + d['worker']
        for a in (d.get('audit') or {}).get('refs', []):
            audit.append(dict(a, worker=d['worker']))
        for p in d.get('publications', []):
            k = p['key']
            p['_worker'] = w
            if k in EXCLUDE or k in EXTRA_NOT_STORED:
                continue
            if k in EXISTING:
                enrich[k] = p
                continue
            if k in CURATED_EFFECTS:
                p['effects'] = CURATED_EFFECTS[k]
            if k in EXTRA_EFFECTS:
                p['effects'] = list(p.get('effects') or []) + EXTRA_EFFECTS[k]
            for i, pr in enumerate(p.get('protocols') or []):
                if pr.get('regions'):
                    pr['regions'] = [r for r in pr['regions'] if r != 'broadband'] + (['broadband'] if 'broadband' in pr['regions'] else [])
            add[k] = p
        log(f'- round 4: {os.path.relpath(f, root)} read ({len(d.get("publications", []))} publications)')
    return add, enrich, audit


def researchers(root):
    out = []
    for f in round4_files(root):
        d = json.load(open(f, encoding='utf-8'))
        for r in d.get('researchers', []) or []:
            out.append(r)
    return out


def _w(params, f):
    v = params.get(WFIELD[f])
    return v if isinstance(v, dict) and v.get('status') in ('reported', 'derived') else None


def protocol_audit(mk, prid, pr, pub, profile):
    """Round-3 style audit entry for one new protocol (every field classified)."""
    params = pr.get('params') or {}
    read = pub.get('read') or 'abstract'
    src = pub.get('url')
    fields = {}
    ov = OVERRIDE.get(mk, {})
    for f in FIELDS:
        if f in ov:
            e = dict(ov[f])
            e.setdefault('source_url', src)
            fields[f] = e
            continue
        w = _w(params, f)
        if w is not None:
            e = {'status': w.get('status', 'reported'), 'value': w.get('value'), 'unit': w.get('unit'), 'location': w.get('where'), 'quote': w.get('quote') or None, 'source_url': src}
            if f == 'spd':
                e = {'status': 'reported', 'description': w.get('value') if isinstance(w.get('value'), str) else None, 'location': w.get('where'), 'quote': w.get('quote') or None, 'source_url': src}
            if w.get('formula'):
                e['derivation'] = w['formula']
                e['status'] = 'derived'
            if isinstance(w.get('value'), str) and f not in ('spd', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population'):
                e['original'] = w['value']
            fields[f] = e
            continue
        na = NOT_APPLICABLE.get(profile, {}).get(f)
        if na:
            fields[f] = {'status': 'not_applicable', 'reason': na}
        elif mk in IN_VITRO and f in ('orientation', 'anatomical_location', 'time_of_day', 'distance', 'area', 'period'):
            fields[f] = {'status': 'not_applicable', 'reason': 'In vitro experiment (isolated enzyme, mitochondria and cultured cells): no body site, viewing geometry or time of day.'}
        elif mk in AMBIENT and f in ('distance', 'orientation', 'anatomical_location', 'area', 'irradiance', 'energy_density'):
            fields[f] = {'status': 'not_applicable' if f in ('distance', 'orientation', 'anatomical_location', 'area') else 'not_reported',
                         'reason': 'Ambient lighting viewed normally; no device distance or body site.' if f in ('distance', 'orientation', 'anatomical_location', 'area') else 'Ambient study reported in lux, not irradiance.'}
        elif read == 'full text':
            fields[f] = {'status': 'not_reported', 'reason': 'Not stated in the full text that was read (round 4).'}
        else:
            fields[f] = {'status': 'source_inaccessible', 'reason': 'Only the abstract could be read (round 4); the Methods that would give it were not reachable from allowed sources.'}
    entry = {'protocol_id': prid, 'parameter_profile': profile, 'exposure_basis': BASIS.get(mk, 'trial_arm' if pr.get('protocol_type') == 'clinical' and 'controlled' in (pub.get('evidence') or '') else 'experimental_condition'),
             'fields': fields, 'sources_read': [{'url': u, 'what': read} for u in (pub.get('verified_via') or [])[:4]]}
    if mk in CHANNELS:
        entry['channels'] = [dict(c, **{k: dict(v, source_url=src) for k, v in c.items() if isinstance(v, dict)}) for c in CHANNELS[mk]]
    if mk in ARMS:
        entry['arms'] = ARMS[mk]
    if pr.get('hardware'):
        entry['hardware_used'] = {'description': pr['hardware'], 'source_url': src}
    if mk in CONFLICTS:
        entry['conflicts'] = CONFLICTS[mk]
    return entry


def profile_of(mk, rec):
    if mk in PROFILE:
        return PROFILE[mk]
    rs = set(rec['regions'])
    if rs & {'NIR_IRA', 'red'} and not rs & {'UVA', 'UVB', 'UVC'}:
        return 'tissue_pbm'
    return 'observational_or_review'


# ---------------------------------------------------------------- after the build
DISPLAYS = ['HW-DISPLAY-TAB-A9-PLUS', 'HW-DISPLAY-ONEPLUS-8-PRO', 'HW-DISPLAY-GALAXY-S26', 'HW-DISPLAY-MONITOR']
CAL_NOTE = ('Bundled device profiles (Galaxy Tab A9+, OnePlus 8 Pro, Galaxy S26, generic monitor): calibration pending, no measured spectrum, '
            'irradiance or illuminance yet, so no display can be shown to reach a study level.')
RED_HW = {'HW-RED-LED', 'HW-SKIN-LIGHT', 'HW-TRANSCRANIAL-LED', 'HW-RLRL-DEVICE', 'HW-ACNE-LIGHT'}
NIR_HW = {'HW-NIR-LED', 'HW-SKIN-LIGHT', 'HW-TRANSCRANIAL-LED'}
SPECIAL_KINDS = {'laser', 'optical_instrument', 'ultraviolet_source', 'other'}


def _wl_range(q):
    if not isinstance(q, dict) or q.get('status') == 'unavailable':
        return None
    v = q.get('value')
    if isinstance(v, (int, float)):
        return (v, v)
    if isinstance(v, list) and len(v) == 2:
        return (min(v), max(v))
    return None


def exposure_sources(rec, hw_kind):
    rs = set(rec.get('regions') or [])
    eq = set(rec.get('equipment') or [])
    wls = [x for x in [_wl_range(rec.get('wavelength'))] + [_wl_range(c.get('wavelength')) for c in rec.get('channels') or []] if x]
    narrow = bool(wls) and all(hi - lo <= 100 for lo, hi in wls)
    vis = rs & set(VIS)
    out = []
    # displays
    if eq & set(DISPLAYS) or 'HW-TABLET-STUDY' in eq:
        out.append({'source': 'electronic_display', 'applicability': 'used_in_study', 'reason': 'The study used self-luminous screens; its light levels apply only to the devices and settings it used.', 'calibration': CAL_NOTE})
    elif not vis:
        out.append({'source': 'electronic_display', 'applicability': 'cannot_emit_the_band', 'reason': 'Phones, tablets and monitors emit only visible light (about 400-750 nm); the study\'s ' + ', '.join(sorted(rs)) + ' exposure cannot come from a screen.', 'calibration': CAL_NOTE})
    elif rs - set(VIS):
        out.append({'source': 'electronic_display', 'applicability': 'partial', 'reason': 'A screen can give only the visible part of this exposure, not its ' + ', '.join(sorted(rs - set(VIS))) + ' part.', 'calibration': CAL_NOTE})
    elif narrow:
        nm = ', '.join(f'{lo:g}' if lo == hi else f'{lo:g}-{hi:g}' for lo, hi in wls)
        out.append({'source': 'electronic_display', 'applicability': 'partial', 'reason': f'A screen\'s red, green and blue primaries are broad bands whose peaks and output are not measured for the bundled devices; whether one reaches {nm} nm at the study\'s level is unknown.', 'calibration': CAL_NOTE})
    else:
        out.append({'source': 'electronic_display', 'applicability': 'emits_the_band', 'reason': 'Screens emit broadband visible light; whether a screen reaches the study\'s light level at the eye has to be measured.', 'calibration': CAL_NOTE})
    # dedicated red and near-infrared devices
    for src, code, hws, name in [('dedicated_red_device', 'red', RED_HW, 'Red LED and laser devices (620-750 nm)'), ('dedicated_nir_device', 'NIR_IRA', NIR_HW, 'Near-infrared LED and laser devices (750-1400 nm)')]:
        if code in rs and eq & hws:
            out.append({'source': src, 'applicability': 'used_in_study', 'reason': f'{name} were used in the study; a different device must match its wavelength and output to be comparable.'})
        elif code in rs and rs <= {code}:
            out.append({'source': src, 'applicability': 'emits_the_band', 'reason': f'{name} emit this region; the device\'s wavelength and measured output must match the study, and that never shows efficacy or safety.'})
        elif code in rs:
            out.append({'source': src, 'applicability': 'partial', 'reason': f'{name} cover only the {code.replace("_", " ")} part of this exposure.'})
        else:
            out.append({'source': src, 'applicability': 'cannot_emit_the_band', 'reason': f'{name} do not emit ' + ', '.join(sorted(rs)) + '.'})
    # daylight
    if 'HW-DAYLIGHT' in eq:
        out.append({'source': 'natural_daylight', 'applicability': 'used_in_study', 'reason': 'Daylight (outdoors) was the exposure studied; its level varies with time, season, weather and place.'})
    elif rs & {'UVC'}:
        out.append({'source': 'natural_daylight', 'applicability': 'cannot_emit_the_band', 'reason': 'The daylight record covers UVB to longer-wave infrared; UVC does not reach the ground.'})
    elif narrow:
        out.append({'source': 'natural_daylight', 'applicability': 'partial', 'reason': 'Daylight contains this band but always together with the rest of the solar spectrum, at a level that varies; it cannot give a narrow-band exposure.'})
    else:
        out.append({'source': 'natural_daylight', 'applicability': 'emits_the_band', 'reason': 'Daylight is broadband (about 290-2600 nm outdoors, Knoop et al. 2020) and contains this region; its level varies with time, season, weather and glazing.'})
    # other equipment
    special = sorted(h for h in eq if hw_kind.get(h) in SPECIAL_KINDS or h in ('HW-FIR-SAUNA', 'HW-FIR-EMITTER', 'HW-LIGHT-BOX', 'HW-DAWN-SIMULATOR', 'HW-NEONATAL-PHOTOTHERAPY', 'HW-405-DECONTAMINATION', 'HW-GREEN-LED-STRIP'))
    if special:
        out.append({'source': 'specialized_equipment', 'applicability': 'used_in_study', 'reason': 'The study used specialised equipment (' + ', '.join(special) + ').'})
    else:
        out.append({'source': 'specialized_equipment', 'applicability': 'not_assessed', 'reason': 'Laboratory or clinical equipment was not assessed for this record.'})
    return out


def interaction(effect, pubs, evidence, context, finding):
    return {'effect': effect, 'publications': pubs, 'evidence': evidence, 'context': context, 'finding': finding}


INTERACTIONS = [
    # (from effect, field, to effect, publications, evidence, context, finding)
    ('EFF-SANDERSON2018-1', 'antagonistic_to', 'EFF-SANDERSON2018-2', ['PUB-SANDERSON2018'], 'cellular_or_laboratory',
     'Isolated bovine liver cytochrome c oxidase and isolated rat liver mitochondria, LED irradiation for 2-3 min (in vitro).',
     '750 nm lowered and 810 nm raised cytochrome c oxidase activity: nearby near-infrared wavelengths acted in opposite directions.'),
    ('EFF-SANDERSON2018-3', 'antagonistic_to', 'EFF-SANDERSON2018-2', ['PUB-SANDERSON2018'], 'cellular_or_laboratory',
     'Isolated enzyme and mitochondria (in vitro).', '950 nm lowered and 810 nm raised cytochrome c oxidase activity.'),
    ('EFF-SANDERSON2018-1', 'additive_with', 'EFF-SANDERSON2018-3', ['PUB-SANDERSON2018'], 'cellular_or_laboratory',
     'Isolated enzyme and mitochondria (in vitro), under the study\'s conditions only.',
     '750 + 950 nm together reduced COX-specific oxygen consumption by 10% (about 5-6% each) and mitochondrial respiration by 34% (24-25% each); see EFF-SANDERSON2018-4.'),
    ('EFF-SANDERSON2018-3', 'additive_with', 'EFF-SANDERSON2018-1', ['PUB-SANDERSON2018'], 'cellular_or_laboratory',
     'Isolated enzyme and mitochondria (in vitro), under the study\'s conditions only.', 'Same additive result, seen from the 950 nm effect.'),
    ('EFF-ALBARRACIN2011-1', 'complementary_with', 'EFF-ALBARRACIN2011-2', ['PUB-ALBARRACIN2011'], 'animal',
     'Albino Sprague-Dawley rats reared in dim light; 670 nm LED 60 mW/cm2 for 3 min (9 J/cm2 stated) before, during or after 24 h of 1000 lux white fluorescent light.',
     '670 nm light reduced the photoreceptor loss caused by bright white light (protection against shorter-wavelength damage in an animal model).'),
    ('EFF-ALBARRACIN2012-1', 'complementary_with', 'EFF-ALBARRACIN2011-2', ['PUB-ALBARRACIN2012', 'PUB-ALBARRACIN2011'], 'animal',
     'Adult albino rats; 670 nm LED preconditioning before 24 h of 1000 lux white light (abstract; dose not stated).',
     '670 nm preconditioning supported Müller glia function under the same white-light damage model.'),
    ('EFF-QU2010-1', 'complementary_with', 'EFF-ALBARRACIN2011-2', ['PUB-QU2010'], 'animal',
     'Rats, 670 nm LED before and after 3 h of constant damaging light (chapter abstract; values not verbatim).',
     '670 nm light limited moderate light damage in the rat retina. Same kind of white-light damage model; not the same experiment as Albarracin 2011.'),
    ('EFF-GAWNE2017-1', 'antagonistic_to', 'EFF-GAWNE2017-2', ['PUB-GAWNE2017'], 'animal',
     'Infant tree shrews, 13 days of narrow-band ambient LED light (red 626 nm, blue 464 nm, steady or flickering).',
     'Red light kept eyes hyperopic (slower growth) while flickering blue light produced myopia; steady blue had little effect. The direction of red-light effects differs between species (see EFF-CHAKRABORTY2018-1).'),
]


def reference_audit(root, out, pid, log):
    """The reference audit report (PRD section 11): one row per reference of the letter."""
    rows, seen = {}, {}
    for f in round4_files(root):
        d = json.load(open(f, encoding='utf-8'))
        for a in (d.get('audit') or {}).get('refs', []):
            n = a.get('veto_ref')
            if isinstance(n, int) and 1 <= n <= 53:
                rows[n] = dict(a, worker=d['worker'])
        for p in d.get('publications', []):
            if isinstance(p.get('veto_ref'), int):
                seen[p['veto_ref']] = p
    ids = {r['id'] for t in out for r in out[t]}
    refs = []
    for n in range(1, 54):
        a = rows.get(n) or {}
        p = seen.get(n)
        key = p['key'] if p else None
        if key in EXCLUDE or (key is None and n in {v[0] for v in EXCLUDE.values()}):
            k = key or next(k for k, v in EXCLUDE.items() if v[0] == n)
            outcome, reason, record = 'excluded', EXCLUDE[k][1], None
        elif key in EXISTING:
            outcome, reason, record = 'already_in_dataset', 'Already in the dataset before this round; enriched with the reference number and a re-confirmed identifier, not duplicated.', pid(key)
        elif key and pid(key) in ids:
            outcome, reason, record = 'added', (a.get('reason') or 'Added from the round 4 extraction.'), pid(key)
        else:
            raise SystemExit(f'round4: reference {n} has no outcome (key {key})')
        refs.append({'ref': n, 'key': key, 'record': record, 'outcome': outcome, 'reason': reason,
                     'verified_url': a.get('verified_url') or (p or {}).get('url'), 'read': (p or {}).get('read'),
                     'evidence': (p or {}).get('evidence'), 'study_design': (p or {}).get('study_design'),
                     'citation_discrepancy': (p or {}).get('citation_discrepancy'), 'audited_by': a.get('worker')})
    summary = {k: sum(1 for r in refs if r['outcome'] == k) for k in ('added', 'already_in_dataset', 'excluded')}
    chk = os.path.join(root, 'research', 'light-biology', 'reference-check.json')
    doi_check = {'checked_at': None, 'dois': 0, 'dois_registered': 0, 'unregistered': [], 'note': 'scripts/check-references.mjs has not been run yet.'}
    if os.path.exists(chk):
        c = json.load(open(chk, encoding='utf-8'))
        doi_check = {'checked_at': c.get('checked_at'), 'runner': c.get('runner'), 'dois': c['summary']['dois'], 'dois_registered': c['summary']['dois_registered'],
                     'unregistered': [i['key'] for i in c['items'] if i.get('doi') and not i['doi'].get('registered')],
                     'title_mismatch': c['summary'].get('doi_title_mismatch', []), 'pmid_doi_mismatch': c['summary'].get('pmid_doi_mismatch', []),
                     'urls': c['summary'].get('urls'), 'url_states': c['summary'].get('url_states'),
                     'note': 'Every DOI was resolved at doi.org and compared with Crossref metadata; every PubMed id was compared with the NCBI record. Run by GitHub Actions (.github/workflows/refcheck.yml); the full report is research/light-biology/reference-check.json.'}
    unresolved = []
    for f in round4_files(root):
        d = json.load(open(f, encoding='utf-8'))
        unresolved += [{'worker': d['worker'], 'item': x} for x in (d.get('unresolved') or [])]
    report = {'about': 'Reference audit of Peter Veto, "Daylighting: why infra-red should be explored" (Lighting Res Technol 2020;52(3):443-447, DOI 10.1177/1477153519887520) and its 53 references, for Virtual Light Panel v0.5.2. Generated by scripts/build-light-biology.py.',
              'source': {'title': 'Daylighting: why infra-red should be explored', 'author': 'Veto P', 'journal': 'Lighting Research & Technology', 'year': 2020, 'volume': '52', 'issue': '3', 'pages': '443-447',
                         'doi': '10.1177/1477153519887520', 'record': pid('VETO2020'), 'manuscript_read': 'https://d-nb.info/1202849350/34',
                         'note': 'The letter is stored as a hypothesis publication: it proposes that the infrared part of daylight may explain some benefits of daylight, and says itself that the link "remains theoretical".'},
              'summary': summary, 'doi_check': doi_check, 'references': refs, 'unresolved': unresolved,
              'excluded_extra_sources': [{'key': k, 'reason': v} for k, v in sorted(EXTRA_NOT_STORED.items())],
              'protocols_not_stored': [{'extraction': k, 'reason': v} for k, v in sorted(SKIP_PROTOCOLS.items())]}
    with open(os.path.join(root, 'research', 'light-biology', 'veto-reference-audit.json'), 'w', encoding='utf-8') as fh:
        json.dump(report, fh, ensure_ascii=False, indent=1)
        fh.write('\n')
    log(f'- round 4 reference audit: added {summary["added"]}, already in the dataset {summary["already_in_dataset"]}, excluded {summary["excluded"]} of 53 references')
    return report


def apply(out, root, log, enrich, pid):
    recs = {r['id']: r for t in out for r in out[t]}
    hw_kind = {h['id']: h['kind'] for h in out['hardware']}
    new_ids = set()
    for t in out:
        for r in out[t]:
            if (r.get('provenance') or {}).get('source', '').startswith('research/light-biology/extraction/round4/') or (r.get('publications') and any(
                    str((recs.get(p, {}).get('provenance') or {}).get('source', '')).startswith('research/light-biology/extraction/round4/') for p in r['publications'])):
                new_ids.add(r['id'])
    # provenance and audit stamp of round-4 records
    for i in new_ids:
        r = recs[i]
        if isinstance(r.get('provenance'), dict):
            r['provenance']['prepared_by'] = PREPARED
        for f in FIELDS + ['spectral_irradiance', 'optical_power', 'total_energy']:
            q = r.get(f)
            if isinstance(q, dict) and isinstance(q.get('provenance'), dict) and q['provenance'].get('checked_at'):
                q['provenance']['checked_at'] = STAMP
        for c in r.get('channels') or []:
            for q in c.values():
                if isinstance(q, dict) and isinstance(q.get('provenance'), dict) and q['provenance'].get('checked_at'):
                    q['provenance']['checked_at'] = STAMP
    # interactions
    for a, field, b, pubs, ev, ctx, finding in INTERACTIONS:
        if a not in recs or b not in recs:
            raise SystemExit(f'round4: interaction {a} -> {b}: unknown effect')
        recs[a].setdefault(field, []).append(interaction(b, pubs, ev, ctx, finding))
    # exposure sources: every effect and protocol
    for t in ('effects', 'protocols'):
        for r in out[t]:
            if t == 'effects':
                # an effect takes the equipment of the protocols of its publications
                eq = sorted({h for p in out['protocols'] if set(p['publications']) & set(r['publications']) for h in p.get('equipment') or []})
                r['exposure_sources'] = exposure_sources(dict(r, equipment=eq), hw_kind)
            else:
                r['exposure_sources'] = exposure_sources(r, hw_kind)
    # mechanism status and competing views
    mech = {m['id']: m for m in out['mechanisms']}
    cco = mech['MEC-CCO-PHOTOACCEPTOR']
    cco['status'] = 'contested'
    cco['alternatives'] = ['MEC-NO-PHOTORELEASE', 'MEC-COX-WAVELENGTH-MODULATION']
    cco['contested_by'] = [pid('QUIRK2020')]
    cco['publications'] = list(dict.fromkeys(cco['publications'] + [pid('CHUNG2012'), pid('ROJAS2011'), pid('SANDERSON2018')]))
    cco['evidence_note'] = ('Competing interpretations. Chung et al. 2012 call cytochrome c oxidase the key chromophore from action spectra but say how light affects it is not known; '
                            'Rojas and Gonzalez-Lima 2011 describe it as currently accepted; Quirk and Whelan 2020 state that no reliable demonstration of a light-induced mechanistic effect on it has been reported and propose nitric oxide photorelease instead; '
                            'Sanderson et al. 2018 show that some near-infrared wavelengths inhibit rather than activate it. Not settled science.')
    for k, st in [('MEC-NO-PHOTORELEASE', 'hypothesis'), ('MEC-COX-WAVELENGTH-MODULATION', 'proposed'), ('MEC-CHROMATIC-DEFOCUS', 'proposed'), ('MEC-OUTDOOR-DOPAMINE', 'hypothesis'),
                  ('MEC-RETINAL-PRECONDITIONING', 'proposed'), ('MEC-DOSE-RATE', 'proposed'), ('MEC-DAYLIGHT-IR-HYPOTHESIS', 'hypothesis'), ('MEC-BIPHASIC-DOSE', 'proposed'),
                  ('MEC-MITO-MELATONIN-HYPOTHESIS', 'hypothesis')]:
        if k in mech:
            mech[k]['status'] = st
    mech['MEC-NO-PHOTORELEASE']['alternatives'] = ['MEC-CCO-PHOTOACCEPTOR']
    mech['MEC-COX-WAVELENGTH-MODULATION']['alternatives'] = ['MEC-CCO-PHOTOACCEPTOR']
    mech['MEC-DOSE-RATE']['alternatives'] = ['MEC-BIPHASIC-DOSE']
    mech['MEC-BIPHASIC-DOSE']['publications'] = list(dict.fromkeys(mech['MEC-BIPHASIC-DOSE']['publications'] + [pid('CHUNG2012'), pid('ROJAS2011')]))
    mech['MEC-BIPHASIC-DOSE']['contested_by'] = [pid('QUIRK2020')]
    mech['MEC-BIPHASIC-DOSE']['evidence_note'] = 'Chung et al. 2012 and Rojas and Gonzalez-Lima 2011 describe a biphasic (hormetic) dose response; Quirk and Whelan 2020 say the "best dose" idea lacks a solid mechanistic basis.'
    mech['MEC-DAYLIGHT-IR-HYPOTHESIS']['evidence_note'] = 'Untested hypothesis from a letter; the letter itself says the link "remains theoretical" and that most evidence comes from animal studies.'
    # enrichment of existing records
    for k, p in enrich.items():
        r = recs.get(pid(k))
        if not r:
            raise SystemExit(f'round4: existing publication {k} not found')
        note = f'Round 4 (2026-12-24): cited by Veto 2020 as reference {EXISTING[k]}; DOI re-confirmed via {", ".join((p.get("verified_via") or [])[:2])}.' if EXISTING[k] else \
            f'Round 4 (2026-12-24): re-read for the daylight versus electric lighting comparison ({", ".join((p.get("verified_via") or [])[:1])}).'
        r['notes'] = (r.get('notes', '') + ' ' + note).strip()
        tags = r.get('tags') or []
        if EXISTING[k] and 'veto-2020-reference' not in tags:
            r['tags'] = tags + ['veto-2020-reference']
    j = recs.get(pid('JEFFERY2025'))
    if j:
        add = ['States that white LED lighting, warm or cool, has few if any wavelengths over 650 nm, while older incandescent lighting has significant longer-wavelength components (Discussion).']
        j['findings'] = list(dict.fromkeys(j.get('findings', []) + add))
    v = recs.get(pid('VATANSEVER2012'))
    if v:
        v['findings'] = list(dict.fromkeys(v.get('findings', []) + ['Cited by Veto 2020 for far infrared having possibly similar effects to near-infrared over longer timeframes (the letter\'s wording; a hypothesis, not a finding of this review).']))
    # PubMed ids confirmed by the CI reference check
    for k, v in PMIDS.items():
        rec = recs.get(pid(k))
        if rec is None:
            continue
        if rec.get('pmid') and rec['pmid'] != v:
            raise SystemExit(f'round4: {k} pmid {rec["pmid"]} differs from the confirmed {v}')
        if not rec.get('pmid'):
            rec['pmid'] = v
            rec['notes'] = ((rec.get('notes') or '') + ' ' + PMID_SOURCE).strip()
    # tag every round-4 publication with its Veto reference number
    for k in [x for x in recs if x.startswith('PUB-')]:
        r = recs[k]
        src = (r.get('provenance') or {}).get('source', '')
        if src.startswith('research/light-biology/extraction/round4/') and 'veto-2020-reference' not in (r.get('tags') or []) and k not in (pid('VETO2020'), pid('QUIRK2020'), pid('BAROLET2016')):
            r['tags'] = (r.get('tags') or []) + ['veto-2020-reference']
        if k == pid('VETO2020'):
            r['tags'] = list(dict.fromkeys((r.get('tags') or []) + ['hypothesis', 'veto-2020']))
    log(f'- round 4: {len(new_ids)} records from round 4; {len(INTERACTIONS)} effect interactions; exposure sources on {len(out["effects"])} effects and {len(out["protocols"])} protocols')
    return new_ids
