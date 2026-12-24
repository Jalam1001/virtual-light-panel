// Writes the SYNTHETIC knowledge test fixtures in tests/fixtures/knowledge/.
//
// SYNTHETIC: every record here is invented for software testing. None of it is
// a real publication, researcher, measurement, result or recommendation.
// Every record is labelled (synthetic: true, id PREFIX-SYN-..., title starting
// SYNTHETIC), carries no DOI or PubMed id, and points only at example.org.
// The two devices are fictional ("synthetic-..."). Run:
//   node scripts/make-kb-fixtures.mjs
import { writeFileSync, mkdirSync } from 'node:fs';

const DIR = new URL('../tests/fixtures/knowledge/', import.meta.url);
mkdirSync(DIR, { recursive: true });
const write = (name, obj) => writeFileSync(new URL(name, DIR), `${JSON.stringify(obj, null, 2)}\n`);

const U = 'https://example.org/synthetic/';
const ver = { status: 'unreviewed', note: 'SYNTHETIC test record' };
const base = (id, extra = {}) => ({ id, synthetic: true, verification: ver, provenance: { source: 'scripts/make-kb-fixtures.mjs', prepared_by: 'SYNTHETIC fixture generator', note: 'Invented for software testing. Not scientific evidence.' }, ...extra });
const NA = (unit) => ({ status: 'unavailable', value: null, unit });
const NT = { status: 'unavailable', value: null };
const q = (value, unit, pub = 'PUB-SYN-A', location = 'SYNTHETIC table 1') => ({ status: 'reported', value, unit, provenance: { publication: pub, location } });
const t = (value, pub = 'PUB-SYN-A') => ({ status: 'reported', value, provenance: { publication: pub, location: 'SYNTHETIC methods' } });
const header = (id, version, title, extra = {}) => ({ id, title, version, kind: 'full', synthetic: true, created_at: '2026-12-23', license: 'MIT (test fixture)', provenance: { prepared_by: 'SYNTHETIC fixture generator', source: 'scripts/make-kb-fixtures.mjs', note: 'Software test fixture. Not scientific data.' }, ...extra });

const pub = (id, letter, design, evidence, extra = {}) => base(id, {
  title: `SYNTHETIC publication ${letter} (software test record, not a real study)`,
  authors: [`Synthetic Author ${letter}1`, `Synthetic Author ${letter}2`], year: 2001, journal: 'SYNTHETIC Journal of Test Fixtures', doi: null, pmid: null,
  url: `${U}publication-${letter.toLowerCase()}`, study_design: design, population: 'SYNTHETIC population', sample_size: q(20, 'count', id, 'SYNTHETIC abstract'),
  findings: [`SYNTHETIC finding ${letter}`], limitations: ['SYNTHETIC: not a real study'], evidence, certainty: 'not_assessed', ...extra,
});

const protocol = (id, title, o) => base(id, {
  title: `SYNTHETIC protocol: ${title}`, protocol_type: 'experimental', objective: 'OBJ-OPTIMIZATION', conditions: [], target: 'TGT-SYN-RETINA',
  publications: ['PUB-SYN-A'], regions: ['red'],
  wavelength: NA('nm'), bandwidth: NA('nm'), spd: { status: 'unavailable', value: null }, irradiance: NA('mW/cm2'), illuminance: NA('lx'), luminance: NA('cd/m2'),
  duration: NA('s'), energy_density: NA('J/cm2'), area: NA('cm2'), distance: NA('cm'),
  orientation: NT, anatomical_location: NT, time_of_day: NT, frequency: NT, period: NT, population: NT,
  ocular: false, outcomes: ['SYNTHETIC outcome'], adverse_effects: [], contraindications: [], equipment: ['HW-SYN-DISPLAY'],
  evidence: 'controlled_human', certainty: 'not_assessed', consumer_display_feasibility: 'unknown', related_modes: [], ...o,
});

const demo = {
  schema: 'vlp-knowledge/1',
  dataset: header('synthetic-demo', '1.0.0', 'SYNTHETIC demonstration dataset (software test fixture)', { description: 'Invented records that exercise every record type, relationship and feasibility outcome. Not scientific evidence.' }),
  publications: [
    pub('PUB-SYN-A', 'A', 'randomized_controlled_trial', 'controlled_human', { researchers: ['RES-SYN-ONE'], regions: ['red'] }),
    pub('PUB-SYN-B', 'B', 'animal_in_vivo', 'animal', { researchers: ['RES-SYN-TWO'], regions: ['violet_blue'] }),
    pub('PUB-SYN-C', 'C', 'systematic_review', 'systematic_review_human', { researchers: ['RES-SYN-ONE', 'RES-SYN-TWO'], regions: ['green', 'red'] }),
    pub('PUB-SYN-D', 'D', 'in_vitro', 'cellular_or_laboratory', { year: 2002, regions: ['UVB'] }),
  ],
  researchers: [
    base('RES-SYN-ONE', { name: 'SYNTHETIC Researcher One', affiliation: 'SYNTHETIC Institute', specialization: ['SYNTHETIC photobiology'], profile_url: `${U}researcher-one`, publications: ['PUB-SYN-A', 'PUB-SYN-C'], mechanisms: ['MEC-SYN-ABSORB'], regions: ['red'] }),
    base('RES-SYN-TWO', { name: 'SYNTHETIC Researcher Two', affiliation: null, specialization: [], profile_url: null, publications: ['PUB-SYN-B'], mechanisms: [], regions: ['violet_blue'] }),
  ],
  targets: [
    base('TGT-SYN-RETINA', { name: 'SYNTHETIC retinal target', system: 'circadian_neuroendocrine', description: 'SYNTHETIC', regions: ['violet_blue'] }),
    base('TGT-SYN-SKIN', { name: 'SYNTHETIC skin target', system: 'skin', description: 'SYNTHETIC', regions: ['red', 'NIR_IRA'] }),
  ],
  mechanisms: [
    base('MEC-SYN-ABSORB', { name: 'SYNTHETIC absorption mechanism', description: 'SYNTHETIC', targets: ['TGT-SYN-SKIN'], publications: ['PUB-SYN-A'] }),
  ],
  objectives: [
    base('OBJ-SYN-SLEEP', { name: 'SYNTHETIC sub-objective', kind: 'optimization', parent: 'OBJ-OPTIMIZATION', description: 'SYNTHETIC' }),
  ],
  conditions: [
    base('CON-SYN-X', { name: 'SYNTHETIC condition X', description: 'SYNTHETIC', objectives: ['OBJ-THERAPEUTIC'] }),
  ],
  effects: [
    base('EFF-SYN-RED', { title: 'SYNTHETIC red-light effect', regions: ['red'], wavelength: q(630, 'nm'), target: 'TGT-SYN-SKIN', mechanism: 'MEC-SYN-ABSORB', response: 'SYNTHETIC response for software testing', direction: 'beneficial', objectives: ['OBJ-THERAPEUTIC'], conditions: ['CON-SYN-X'], publications: ['PUB-SYN-A', 'PUB-SYN-C'], evidence: 'controlled_human', certainty: 'not_assessed', uncertainties: ['SYNTHETIC uncertainty'], related_modes: ['L.06'] }),
    base('EFF-SYN-BLUE', { title: 'SYNTHETIC blue-light effect', regions: ['violet_blue'], wavelength: q([460, 490], 'nm', 'PUB-SYN-B'), target: 'TGT-SYN-RETINA', mechanism: null, response: 'SYNTHETIC response', direction: 'context_dependent', objectives: ['OBJ-OPTIMIZATION', 'OBJ-SYN-SLEEP'], conditions: [], publications: ['PUB-SYN-B'], evidence: 'animal', certainty: 'not_assessed', uncertainties: [], related_modes: ['L.02', 'L.04'] }),
    base('EFF-SYN-UVB', { title: 'SYNTHETIC ultraviolet harm', regions: ['UVB'], wavelength: q(300, 'nm', 'PUB-SYN-D'), target: 'TGT-SYN-SKIN', mechanism: null, response: 'SYNTHETIC harmful response', direction: 'harmful', objectives: ['OBJ-PREVENTION'], conditions: [], publications: ['PUB-SYN-D'], evidence: 'cellular_or_laboratory', certainty: 'not_assessed', uncertainties: [], related_modes: [] }),
  ],
  protocols: [
    protocol('PRO-SYN-RED', 'red, met on the validated synthetic panel', { verification: { status: 'source_verified', note: 'SYNTHETIC: status set only to test the display rule' }, wavelength: q(630, 'nm'), irradiance: q(0.04, 'mW/cm2'), duration: q(10, 'min'), energy_density: q(0.024, 'J/cm2'), distance: q(100, 'mm'), time_of_day: t('SYNTHETIC morning'), frequency: t('SYNTHETIC daily'), related_modes: ['L.06'], anatomical_location: t('SYNTHETIC forearm'), population: t('SYNTHETIC adults') }),
    protocol('PRO-SYN-AREA', 'red, area larger than the panel', { wavelength: q(630, 'nm'), irradiance: q(0.04, 'mW/cm2'), duration: q(600, 's'), energy_density: q(0.024, 'J/cm2'), area: q(2000, 'cm2') }),
    protocol('PRO-SYN-HIGH', 'red, irradiance far above a display', { verification: { status: 'scientifically_reviewed', note: 'SYNTHETIC: status set only to test the display rule' }, protocol_type: 'clinical', evidence: 'established_clinical_or_guideline', wavelength: q(630, 'nm'), irradiance: q(50, 'mW/cm2'), duration: q(600, 's'), energy_density: q(30, 'J/cm2'), publications: ['PUB-SYN-C'] }),
    protocol('PRO-SYN-UVB', 'ultraviolet B', { regions: ['UVB'], wavelength: q(311, 'nm', 'PUB-SYN-D'), irradiance: q(1, 'mW/cm2', 'PUB-SYN-D'), duration: q(60, 's', 'PUB-SYN-D'), publications: ['PUB-SYN-D'], target: 'TGT-SYN-SKIN', objective: 'OBJ-PREVENTION', equipment: ['HW-SYN-UV'], contraindications: ['CI-SYN-UV'] }),
    protocol('PRO-SYN-NIR', 'near-infrared', { regions: ['NIR_IRA'], wavelength: q(850, 'nm'), irradiance: q(5, 'mW/cm2'), duration: q(300, 's'), target: 'TGT-SYN-SKIN' }),
    protocol('PRO-SYN-NOAMOUNT', 'green, no amount of light reported', { regions: ['green'], wavelength: q(530, 'nm'), duration: q(1800, 's') }),
    protocol('PRO-SYN-DERIVED', 'red, irradiance derived from energy density', { wavelength: q(630, 'nm'), bandwidth: NA('nm'), duration: q(1000, 's'), energy_density: q(30, 'mJ/cm2') }),
    protocol('PRO-SYN-AMBER', 'amber peak a display lacks', { regions: ['yellow_amber'], wavelength: q([590, 610], 'nm'), illuminance: q(100, 'lx'), duration: q(30, 'min'), related_modes: ['L.04'] }),
    protocol('PRO-SYN-OCULAR', 'ocular, never offered for execution', { ocular: true, wavelength: q(650, 'nm'), irradiance: q(0.01, 'mW/cm2'), duration: q(180, 's') }),
  ],
  recommendations: [
    base('REC-SYN-DRAFT', { title: 'SYNTHETIC draft recommendation', objective: 'OBJ-OPTIMIZATION', conditions: [], population: 'SYNTHETIC population', supporting_publications: ['PUB-SYN-B'], supporting_protocols: [], supporting_effects: ['EFF-SYN-BLUE'], evidence_summary: 'SYNTHETIC summary', regions: ['yellow_amber'], wavelength: NA('nm'), irradiance: NA('mW/cm2'), illuminance: NA('lx'), duration: NA('s'), energy_density: NA('J/cm2'), distance: NA('cm'), time_of_day: t('SYNTHETIC evening', 'PUB-SYN-B'), frequency: NT, hardware: ['HW-SYN-DISPLAY'], precautions: ['SYNTHETIC precaution'], contraindications: [], ocular: false, status: 'draft', related_modes: ['L.04'] }),
    base('REC-SYN-APPROVED', { verification: { status: 'approved_for_guidance', note: 'SYNTHETIC: review status set only to test the display rule' }, title: 'SYNTHETIC approved recommendation (test of the display rule)', objective: 'OBJ-OPTIMIZATION', conditions: [], population: 'SYNTHETIC population', supporting_publications: ['PUB-SYN-C'], supporting_protocols: ['PRO-SYN-RED'], supporting_effects: ['EFF-SYN-RED'], evidence_summary: 'SYNTHETIC summary', regions: ['red'], wavelength: q(630, 'nm', 'PUB-SYN-C'), irradiance: NA('mW/cm2'), illuminance: NA('lx'), duration: NA('s'), energy_density: NA('J/cm2'), distance: NA('cm'), time_of_day: NT, frequency: NT, hardware: ['HW-SYN-DISPLAY'], precautions: ['SYNTHETIC precaution'], contraindications: [], ocular: false, status: 'approved', related_modes: ['L.06'] }),
  ],
  contraindications: [
    base('CI-SYN-UV', { title: 'SYNTHETIC ultraviolet contraindication', description: 'SYNTHETIC', conditions: ['CON-SYN-X'], regions: ['UVB'], publications: ['PUB-SYN-D'] }),
  ],
  hardware: [
    base('HW-SYN-DISPLAY', { name: 'SYNTHETIC consumer display', kind: 'consumer_display', regions: ['violet_blue', 'green', 'red'], description: 'SYNTHETIC', device_profile: 'synthetic-validated-panel', publications: [] }),
    base('HW-SYN-UV', { name: 'SYNTHETIC ultraviolet source', kind: 'ultraviolet_source', regions: ['UVB'], description: 'SYNTHETIC', device_profile: null, publications: ['PUB-SYN-D'] }),
  ],
};
write('knowledge.synthetic.json', demo);

// An update to synthetic-demo 1.0.0: replaces one record, adds one, deletes one.
write('patch.synthetic.json', {
  schema: 'vlp-knowledge/1',
  dataset: { ...header('synthetic-demo', '1.1.0', 'SYNTHETIC demonstration dataset update'), kind: 'patch', base_version: '1.0.0' },
  delete: ['PRO-SYN-NOAMOUNT'],
  publications: [pub('PUB-SYN-E', 'E', 'cohort', 'preliminary_or_observational_human', { year: 2003 })],
  effects: [{ ...demo.effects[1], uncertainties: ['SYNTHETIC uncertainty added by the update'], publications: ['PUB-SYN-B', 'PUB-SYN-E'] }],
});

// A second, separate synthetic dataset that refers to records of the first.
write('second.synthetic.json', {
  schema: 'vlp-knowledge/1',
  dataset: header('synthetic-second', '1.0.0', 'SYNTHETIC second dataset (cross-dataset references)'),
  effects: [base('EFF-SYN-SECOND', { title: 'SYNTHETIC effect in a second dataset', regions: ['green'], wavelength: q([520, 540], 'nm', 'PUB-SYN-C'), target: 'TGT-SYN-RETINA', mechanism: null, response: 'SYNTHETIC response', direction: 'beneficial', objectives: ['OBJ-OPTIMIZATION'], conditions: [], publications: ['PUB-SYN-C'], evidence: 'systematic_review_human', certainty: 'not_assessed', uncertainties: [], related_modes: ['L.05'] })],
});

// ---------- invalid cases: each must be rejected with these codes ----------
const clone = (o) => JSON.parse(JSON.stringify(o));
const one = (type, rec) => ({ schema: 'vlp-knowledge/1', dataset: header('synthetic-bad', '1.0.0', 'SYNTHETIC invalid case'), [type]: [rec] });
const goodPub = { ...demo.publications[0], id: 'PUB-SYN-BAD' };
const goodPro = { ...demo.protocols[0], id: 'PRO-SYN-BAD' };
const goodTgt = { ...demo.targets[0], id: 'TGT-SYN-BAD' };
const cases = [];
const add = (name, dataset, note) => cases.push({ name, note, dataset });
add('zero stored for an unknown value', one('protocols', { ...clone(goodPro), irradiance: { status: 'unavailable', value: 0, unit: 'mW/cm2' }}), 'unknown must stay null, never 0');
add('reported value without a unit', one('protocols', { ...clone(goodPro), irradiance: { status: 'reported', value: 0.04, provenance: { location: 'SYNTHETIC' } }}));
add('reported value without provenance', one('protocols', { ...clone(goodPro), duration: { status: 'reported', value: 600, unit: 's' }}));
add('unsupported unit', one('protocols', { ...clone(goodPro), irradiance: { status: 'reported', value: 4, unit: 'lumens', provenance: { note: 'SYNTHETIC' } }}));
add('range low above high', one('protocols', { ...clone(goodPro), wavelength: { status: 'reported', value: [640, 620], unit: 'nm', provenance: { note: 'SYNTHETIC' } }}));
add('missing required fields', one('publications', { id: 'PUB-SYN-BAD', synthetic: true, verification: ver }));
add('bad identifier', one('publications', { ...clone(goodPub), id: 'pub-syn-a', researchers: [] }));
add('identifier used twice', { ...one('publications', null), publications: [{ ...clone(goodPub), researchers: [] }, { ...clone(goodPub), researchers: [] }] });
add('identifier already used by another dataset', one('publications', { ...clone(demo.publications[1]) }));
add('reference to a missing record', one('effects', { ...clone(demo.effects[0]), id: 'EFF-SYN-BAD', publications: ['PUB-SYN-NOPE'], target: 'TGT-SYN-NOPE', mechanism: null, conditions: [] }));
add('reference to a record of the wrong kind', { ...one('targets', clone(goodTgt)), mechanisms: [base('MEC-SYN-BAD', { name: 'SYNTHETIC', targets: ['OBJ-PREVENTION'], publications: [] })] });
add('value not in the allowed list', one('targets', { ...clone(goodTgt), system: 'astral' }));
add('synthetic record without labels', one('targets', { ...clone(goodTgt), id: 'TGT-RETINA', name: 'A retinal target' }));
add('synthetic record with a real identifier', one('publications', { ...clone(goodPub), doi: '10.5555/synthetic.1', url: 'https://doi.org/10.5555/synthetic.1', researchers: [] }));
add('duplicate publication by DOI', { ...one('publications', null), publications: [{ ...clone(goodPub), doi: '10.5555/synthetic.dup', researchers: [] }, { ...clone(goodPub), id: 'PUB-SYN-BAD2', doi: '10.5555/SYNTHETIC.DUP', researchers: [] }] });
add('genuine dataset holding a synthetic record', { ...one('targets', clone(goodTgt)), dataset: { ...header('genuine-bad', '1.0.0', 'Invalid case: genuine header'), synthetic: false } });
add('protocol marked as a recommendation', one('protocols', { ...clone(goodPro), recommended: true}));
add('approved recommendation without review', one('recommendations', { ...clone(demo.recommendations[0]), id: 'REC-SYN-BAD', status: 'approved', supporting_publications: [], supporting_effects: [], hardware: [], time_of_day: NT }));
add('not a dataset', { schema: 'vlp-measurements/1', measurements: [] });
add('bad dataset header', { schema: 'vlp-knowledge/1', dataset: { id: 'Bad Id', title: '', version: '1.0', synthetic: 'yes', provenance: {} } });
// v0.5.1 field states, channels, arms and hardware assessment.
add('not applicable given for a reported value', one('protocols', { ...clone(goodPro), wavelength: { ...q(630, 'nm'), reason: 'not_applicable' } }), 'not_reported, source_inaccessible and not_applicable go only with unavailable');
add('unknown reason', one('protocols', { ...clone(goodPro), bandwidth: { ...NA('nm'), reason: 'forgotten' } }));
add('malformed uncertainty', one('protocols', { ...clone(goodPro), irradiance: { ...q(0.04, 'mW/cm2'), uncertainty: { kind: 'guess', value: [2, 1] } } }));
add('bad source address', one('protocols', { ...clone(goodPro), duration: { ...q(10, 'min'), provenance: { publication: 'PUB-SYN-A', location: 'SYNTHETIC', source_url: 'ftp://example.org/synthetic/x' } } }));
add('physically compatible without a measurement', one('recommendations', { ...clone(demo.recommendations[0]), id: 'REC-SYN-BAD', hardware_assessment: [{ hardware: 'HW-SYN-DISPLAY', class: 'physically_compatible', protocols: ['PRO-SYN-RED'], reason: 'SYNTHETIC' }] }));
add('channel without a wavelength', one('protocols', { ...clone(goodPro), channels: [{ label: 'SYNTHETIC blue' }] }));
add('empty channel list', one('protocols', { ...clone(goodPro), channels: [] }));
add('arm with an unknown role', one('protocols', { ...clone(goodPro), arms: [{ label: 'SYNTHETIC arm', role: 'spectator', n: 0 }] }));
add('spectral irradiance in an unsupported unit', one('protocols', { ...clone(goodPro), spectral_irradiance: { status: 'reported', value: 30, unit: 'mW/cm2', provenance: { publication: 'PUB-SYN-A', location: 'SYNTHETIC' } } }));
// v0.5.2 interactions, exposure sources and mechanism status.
add('interaction without a supporting publication', one('effects', { ...clone(demo.effects[0]), id: 'EFF-SYN-BAD', antagonistic_to: [{ effect: 'EFF-SYN-A', publications: [], evidence: 'animal', context: 'SYNTHETIC' }] }));
add('interaction pointing at a missing effect', one('effects', { ...clone(demo.effects[0]), id: 'EFF-SYN-BAD', additive_with: [{ effect: 'EFF-SYN-NOPE', publications: ['PUB-SYN-A'], evidence: 'animal', context: 'SYNTHETIC' }] }));
add('exposure source with an unknown applicability', one('protocols', { ...clone(goodPro), exposure_sources: [{ source: 'electronic_display', applicability: 'maybe', reason: 'SYNTHETIC' }] }));
add('exposure source without a reason', one('protocols', { ...clone(goodPro), exposure_sources: [{ source: 'natural_daylight', applicability: 'emits_the_band' }] }));
add('mechanism with an unknown status', { ...one('targets', clone(goodTgt)), mechanisms: [base('MEC-SYN-BAD', { name: 'SYNTHETIC', targets: ['TGT-SYN-BAD'], publications: [], status: 'settled' })] });
add('reference to a missing arm protocol', one('protocols', { ...clone(goodPro), arms: [{ label: 'SYNTHETIC arm', role: 'control', protocol: 'PRO-SYN-NOPE' }], split_from: 'PRO-SYN-NOPE2' }));
for (const c of cases) if (c.dataset.publications === null || (Array.isArray(c.dataset.publications) && c.dataset.publications[0] === null)) delete c.dataset.publications;
write('invalid-cases.json', { about: 'SYNTHETIC invalid datasets for the validators, each checked against a library holding knowledge.synthetic.json. Each must be rejected; expected.json lists the codes.', cases });

// ---------- v0.5.1 feature fixtures (field states, channels, arms, hardware assessment) ----------
// A separate SYNTHETIC dataset that refers to records of synthetic-demo, so the demo stays as it was.
const FP = 'PUB-SYN-F';
const fq = (value, unit, extra = {}) => ({ status: 'reported', value, unit, provenance: { publication: FP, location: 'SYNTHETIC table 2' }, ...extra });
const ft = (value) => ({ status: 'reported', value, provenance: { publication: FP, location: 'SYNTHETIC methods' } });
const why = (reason, note, unit) => ({ status: 'unavailable', value: null, ...(unit ? { unit } : {}), reason, reason_note: note });
const fpro = (id, title, o) => protocol(id, title, { verification: { status: 'source_verified', note: 'SYNTHETIC: status set only to test the display rules' }, publications: [FP], ...o });
const features = {
  schema: 'vlp-knowledge/1',
  dataset: header('synthetic-features', '1.0.0', 'SYNTHETIC v0.5.1 and v0.5.2 feature fixtures (field states, channels, arms, hardware assessment, interactions, exposure sources)'),
  publications: [pub(FP, 'F', 'randomized_controlled_trial', 'controlled_human')],
  effects: [
    base('EFF-SYN-DETAIL', { title: 'SYNTHETIC effect with study details', regions: ['red'], target: 'TGT-SYN-SKIN', response: 'SYNTHETIC response', direction: 'beneficial', objectives: ['OBJ-THERAPEUTIC'], publications: [FP], evidence: 'controlled_human', certainty: 'not_assessed',
      population: 'SYNTHETIC adults', sample_size: q(40, 'count', FP, 'SYNTHETIC abstract'), control: 'SYNTHETIC sham light', endpoint: 'SYNTHETIC score at week 4', result: 'SYNTHETIC 12 versus 9 points', result_uncertainty: 'SYNTHETIC 95% CI 1 to 5', result_type: 'positive',
      limitations: ['SYNTHETIC small sample'], adverse_findings: ['SYNTHETIC mild warmth'], attributed_certainty: 'SYNTHETIC GRADE low (the review\'s own rating)',
      complementary_with: [{ effect: 'EFF-SYN-NULL', publications: [FP], evidence: 'animal', context: 'SYNTHETIC animal model, 670 nm before a damaging exposure', finding: 'SYNTHETIC: one exposure limits the damage of the other' }],
      antagonistic_to: [{ effect: 'EFF-SYN-INHIBIT', publications: [FP], evidence: 'cellular_or_laboratory', context: 'SYNTHETIC isolated enzyme', finding: 'SYNTHETIC: opposite direction at a nearby wavelength' }],
      additive_with: [{ effect: 'EFF-SYN-INHIBIT', publications: [FP], evidence: 'cellular_or_laboratory', context: 'SYNTHETIC isolated enzyme, both bands together', finding: 'SYNTHETIC: combined effect larger than either alone' }],
      exposure_sources: [
        { source: 'electronic_display', applicability: 'partial', reason: 'SYNTHETIC: a screen gives only the visible part', calibration: 'SYNTHETIC: profile not calibrated' },
        { source: 'dedicated_red_device', applicability: 'used_in_study', reason: 'SYNTHETIC: the study used a red LED panel' },
        { source: 'dedicated_nir_device', applicability: 'cannot_emit_the_band', reason: 'SYNTHETIC: no near-infrared in this exposure' },
        { source: 'natural_daylight', applicability: 'partial', reason: 'SYNTHETIC: daylight carries the band only with the rest of the spectrum' },
        { source: 'specialized_equipment', applicability: 'not_assessed', reason: 'SYNTHETIC: not assessed' },
      ] }),
    base('EFF-SYN-INHIBIT', { title: 'SYNTHETIC opposite-direction effect', regions: ['NIR_IRA'], target: 'TGT-SYN-SKIN', response: 'SYNTHETIC inhibition', direction: 'context_dependent', objectives: ['OBJ-OPTIMIZATION'], publications: [FP], evidence: 'cellular_or_laboratory', certainty: 'not_assessed',
      exposure_sources: [{ source: 'electronic_display', applicability: 'cannot_emit_the_band', reason: 'SYNTHETIC: screens emit no near-infrared', calibration: 'SYNTHETIC: profile not calibrated' }] }),
    base('EFF-SYN-NULL', { title: 'SYNTHETIC null result', regions: ['green'], target: 'TGT-SYN-RETINA', response: 'SYNTHETIC no difference', direction: 'context_dependent', objectives: ['OBJ-OPTIMIZATION'], publications: [FP], evidence: 'controlled_human', certainty: 'not_assessed', result: 'SYNTHETIC no difference', result_type: 'null' }),
  ],
  protocols: [
    fpro('PRO-SYN-BLUERED', 'blue and red channels on tissue', { regions: ['violet_blue', 'red'], target: 'TGT-SYN-SKIN', parameter_profile: 'tissue_pbm', exposure_basis: 'trial_arm',
      wavelength: why('not_applicable', 'SYNTHETIC: two discrete channels, see channels', 'nm'),
      channels: [{ label: 'SYNTHETIC blue', wavelength: fq(450, 'nm'), bandwidth: fq(20, 'nm') }, { label: 'SYNTHETIC red', wavelength: fq(630, 'nm'), bandwidth: fq(20, 'nm'), irradiance: fq(0.04, 'mW/cm2') }],
      irradiance: fq(0.04, 'mW/cm2', { measurement_location: 'SYNTHETIC skin surface', uncertainty: { kind: 'sd', value: 0.005, note: 'SYNTHETIC' } }), duration: fq(10, 'min'), distance: fq(100, 'mm'), area: why('not_reported', 'SYNTHETIC: area not given', 'cm2'),
      anatomical_location: ft('SYNTHETIC forearm'), frequency: ft('SYNTHETIC daily'), source_dimensions: ft('SYNTHETIC 10 x 10 cm panel'), pulsing: ft('SYNTHETIC continuous'),
      arms: [{ label: 'SYNTHETIC light arm', role: 'intervention', n: 20, description: 'SYNTHETIC blue and red' }, { label: 'SYNTHETIC sham arm', role: 'placebo', n: 20, protocol: 'PRO-SYN-670' }] }),
    fpro('PRO-SYN-670', 'single 670 nm band on tissue', { regions: ['red'], exposure_sources: [{ source: 'electronic_display', applicability: 'partial', reason: 'SYNTHETIC: a screen\'s red primary is a broad band, output unmeasured', calibration: 'SYNTHETIC: profile not calibrated' }, { source: 'dedicated_red_device', applicability: 'emits_the_band', reason: 'SYNTHETIC: red devices emit 620 to 750 nm' }], target: 'TGT-SYN-SKIN', parameter_profile: 'tissue_pbm', exposure_basis: 'experimental_condition', split_from: 'PRO-SYN-RED',
      wavelength: fq(670, 'nm'), irradiance: fq(0.04, 'mW/cm2'), energy_density: fq(0.024, 'J/cm2', { reason: 'conflicting', reason_note: 'SYNTHETIC: table and text differ', original: 'SYNTHETIC 24 mJ/cm2' }), duration: fq(600, 's'),
      area: fq(800, 'cm2'), anatomical_location: ft('SYNTHETIC upper back'), period: ft('SYNTHETIC one session'), optical_power: fq(32, 'mW'), total_energy: fq(19.2, 'J') }),
    fpro('PRO-SYN-BROADBAND', 'broadband white light at the eye', { regions: ['violet_blue', 'green', 'yellow_amber', 'red'], parameter_profile: 'broadband_circadian', exposure_basis: 'experimental_condition', tags: ['broadband'],
      wavelength: why('not_applicable', 'SYNTHETIC: broadband white light has no single wavelength', 'nm'), bandwidth: why('not_applicable', 'SYNTHETIC: broadband', 'nm'),
      spd: { status: 'reported', description: 'SYNTHETIC 4000 K white LED, spectrum in figure 1', provenance: { publication: FP, location: 'SYNTHETIC figure 1' } },
      illuminance: fq(100, 'lx', { measurement_location: 'SYNTHETIC eye level, vertical plane' }), melanopic_edi: fq(60, 'lx'), duration: fq(2, 'h'), time_of_day: ft('SYNTHETIC 2 h before bedtime'), frequency: ft('SYNTHETIC one evening'),
      irradiance: why('not_applicable', 'SYNTHETIC: reported photometrically', 'mW/cm2'), measurement_location: ft('SYNTHETIC corneal plane') }),
    fpro('PRO-SYN-NARROW', 'narrowband green without an amount', { regions: ['green'], parameter_profile: 'narrowband_visible', exposure_basis: 'experimental_condition',
      wavelength: fq(530, 'nm'), duration: fq(30, 'min'), distance: fq(50, 'cm'), time_of_day: ft('SYNTHETIC evening'),
      irradiance: { ...why('source_inaccessible', 'SYNTHETIC: table behind a paywall', 'mW/cm2'), provenance: { publication: FP, location: 'SYNTHETIC table 3', source_url: 'https://example.org/synthetic/table-3' } }, illuminance: why('not_reported', 'SYNTHETIC: not given', 'lx') }),
    fpro('PRO-SYN-REVIEW', 'pooled review, not one protocol', { regions: ['red'], parameter_profile: 'observational_or_review', exposure_basis: 'evidence_synthesis', wavelength: fq([620, 680], 'nm'), irradiance: fq(0.04, 'mW/cm2'), duration: fq(10, 'min') }),
    fpro('PRO-SYN-UVDOSE', 'ultraviolet weighted dose', { regions: ['UVB'], target: 'TGT-SYN-SKIN', protocol_type: 'clinical', parameter_profile: 'uv', exposure_basis: 'clinical_guideline_protocol', equipment: ['HW-SYN-UV'],
      wavelength: fq(311, 'nm'), weighted_dose: ft('SYNTHETIC 1.3 standard erythema doses'), spectral_irradiance: fq(30, 'uW/cm2/nm', { original: 'SYNTHETIC 30 µW/cm²/nm' }),
      anatomical_location: ft('SYNTHETIC whole body'), frequency: ft('SYNTHETIC three times a week') }),
    fpro('PRO-SYN-HEAT', 'far-infrared heat', { regions: ['longwave_IR'], target: 'TGT-SYN-SKIN', protocol_type: 'clinical', parameter_profile: 'thermal_ir', exposure_basis: 'experimental_condition',
      wavelength: why('not_reported', 'SYNTHETIC: heater band not given', 'nm'), thermal_condition: ft('SYNTHETIC 60 C dry sauna'), duration: fq(15, 'min'), frequency: ft('SYNTHETIC five days a week') }),
  ],
  recommendations: [
    base('REC-SYN-APP', { title: 'SYNTHETIC application with a hardware assessment', objective: 'OBJ-OPTIMIZATION', conditions: [], population: 'SYNTHETIC population', supporting_publications: [FP], supporting_protocols: ['PRO-SYN-BLUERED', 'PRO-SYN-670'], supporting_effects: ['EFF-SYN-DETAIL'], evidence_summary: 'SYNTHETIC summary', regions: ['violet_blue', 'red', 'NIR_IRA'],
      wavelength: NA('nm'), irradiance: NA('mW/cm2'), illuminance: NA('lx'), duration: NA('s'), energy_density: NA('J/cm2'), distance: NA('cm'), time_of_day: NT, frequency: NT,
      hardware: ['HW-SYN-DISPLAY', 'HW-SYN-RED-ONLY', 'HW-SYN-NIR', 'HW-SYN-UNCAL', 'HW-SYN-UV'], precautions: ['SYNTHETIC precaution'], contraindications: [], ocular: false, status: 'proposed', tags: ['application'],
      hardware_assessment: [
        { hardware: 'HW-SYN-DISPLAY', class: 'physically_compatible', protocols: ['PRO-SYN-BLUERED'], reason: 'SYNTHETIC: both channels measured', measurement: 'SYNTHETIC validated fixture measurements' },
        { hardware: 'HW-SYN-RED-ONLY', class: 'physically_compatible', protocols: ['PRO-SYN-BLUERED'], reason: 'SYNTHETIC: claimed, but it has no blue channel', measurement: 'SYNTHETIC red measurement only' },
        { hardware: 'HW-SYN-UNCAL', class: 'physically_compatible', protocols: ['PRO-SYN-BLUERED'], reason: 'SYNTHETIC: claimed without validation', measurement: 'SYNTHETIC unvalidated readings' },
        { hardware: 'HW-SYN-NIR', class: 'partial_or_incompatible', protocols: ['PRO-SYN-670'], reason: 'SYNTHETIC: 850 nm cannot match a 670 nm requirement' },
        { hardware: 'HW-SYN-DISPLAY', class: 'candidate_unverified', protocols: ['PRO-SYN-670'], reason: 'SYNTHETIC: red band plausible, output unmeasured at 670 nm' },
        { hardware: 'HW-SYN-UV', class: 'clinical_only', protocols: ['PRO-SYN-UVDOSE'], reason: 'SYNTHETIC: ultraviolet, clinical only' },
      ] }),
  ],
  mechanisms: [
    base('MEC-SYN-CONTESTED', { name: 'SYNTHETIC contested mechanism', description: 'SYNTHETIC', targets: ['TGT-SYN-SKIN'], publications: [FP], status: 'contested', alternatives: ['MEC-SYN-ALTERNATIVE'], contested_by: [FP], evidence_note: 'SYNTHETIC: two reviews disagree' }),
    base('MEC-SYN-ALTERNATIVE', { name: 'SYNTHETIC alternative mechanism', description: 'SYNTHETIC', targets: ['TGT-SYN-SKIN'], publications: [FP], status: 'hypothesis', alternatives: ['MEC-SYN-CONTESTED'] }),
  ],
  hardware: [
    base('HW-SYN-RED-ONLY', { name: 'SYNTHETIC red-only display', kind: 'consumer_display', regions: ['red'], description: 'SYNTHETIC', device_profile: 'synthetic-red-only-panel', publications: [] }),
    base('HW-SYN-UNCAL', { name: 'SYNTHETIC uncalibrated display', kind: 'consumer_display', regions: ['violet_blue', 'green', 'red'], description: 'SYNTHETIC', device_profile: 'synthetic-unvalidated-panel', publications: [] }),
    base('HW-SYN-NIR', { name: 'SYNTHETIC 850 nm panel', kind: 'led_panel', regions: ['NIR_IRA'], description: 'SYNTHETIC', publications: [] }),
  ],
};
write('features.synthetic.json', features);

// ---------- synthetic devices for feasibility ----------
const src = 'SYNTHETIC fixture';
const val = (value, unit, provenance = 'measured') => ({ value, unit, provenance, source: src });
const profile = (id, validated) => ({
  schema: 'vlp-device-profile/2', id, manufacturer: 'SYNTHETIC', model: `Synthetic panel (${validated ? 'validated' : 'not validated'}; not a real device)`, model_number: null, kind: 'tablet', role: 'Software test fixture only',
  display: { active_area_width: val(150, 'mm'), active_area_height: val(100, 'mm') },
  optical: { peak_wavelengths: val([450, 530, 630], 'nm') },
  calibration: validated ? { status: 'validated', validated_by: 'SYNTHETIC fixture', validated_at: '2026-12-23', method: 'SYNTHETIC: no real validation', note: 'Fixture profile. Not a device.' } : { status: 'collected', note: 'Fixture profile. Not a device.' },
  notes: 'SYNTHETIC TEST FIXTURE. Not a measurement of any device.',
});
const radiometer = { type: 'radiometer', make: 'SYNTHETIC', model: 'fixture radiometer', serial: 'FX-R', calibration_status: 'traceable', calibration_date: '2026-06-01', calibration_reference: 'fixture certificate' };
const luxMeter = { type: 'lux-meter', make: 'SYNTHETIC', model: 'fixture lux meter', serial: 'FX-L', calibration_status: 'factory', calibration_date: '2026-01-01', calibration_reference: 'fixture' };
let n = 0;
const meas = (pid, d, target, instrument, reading) => {
  const when = new Date(Date.parse('2026-12-23T12:00:00Z') + 60000 * n++).toISOString();
  return {
    id: `fxk-${pid}-${target}-${d}cm-${reading.quantity}`, profile_id: pid, created_at: when, synthetic: true, entry: 'fixture', app: { platform: 'import', version: '0.4.0' },
    environment: { measured_at: when, room: 'synthetic', ambient_lux: 0.2, temperature_c: 21, humidity_pct: 40 }, notes: 'SYNTHETIC fixture',
    stimulus: { target, rgb: { red: [255, 0, 0], white: [255, 255, 255] }[target], software_intensity: 1, hardware_brightness: 1, hardware_brightness_source: 'android-window', duration_s: 30, full_screen: true },
    geometry: { distance_cm: d, orientation: 'detector facing screen centre, normal incidence', angle_deg: 0, position: 'centre' },
    instrument, readings: [{ ...reading, provenance: 'measured', data_level: 'synthetic', uncertainty: null, uncertainty_basis: 'fixture' }],
  };
};
const measurements = [];
for (const pid of ['synthetic-validated-panel', 'synthetic-unvalidated-panel']) {
  measurements.push(meas(pid, 5, 'red', radiometer, { quantity: 'irradiance', unit: 'W/m2', values: [0.81, 0.79, 0.8] }));
  measurements.push(meas(pid, 10, 'red', radiometer, { quantity: 'irradiance', unit: 'W/m2', values: [0.5, 0.51, 0.49] }));
  measurements.push(meas(pid, 10, 'white', luxMeter, { quantity: 'illuminance', unit: 'lx', values: [380, 382, 381] }));
}
write('devices.synthetic.json', { schema: 'vlp-measurements/1', exported_at: '2026-12-23T12:00:00.000Z', app: { platform: 'import', version: '0.4.0' }, note: 'SYNTHETIC devices and measurements for the feasibility tests. Not real devices or measurements.', profiles: [profile('synthetic-validated-panel', true), profile('synthetic-unvalidated-panel', false)], measurements });
// v0.5.1: a validated display with a red primary only, and a validated source whose only peak is 850 nm.
const measF = [];
for (const pid of ['synthetic-red-only-panel', 'synthetic-850-panel']) {
  measF.push(meas(pid, 5, 'red', radiometer, { quantity: 'irradiance', unit: 'W/m2', values: [0.81, 0.79, 0.8] }));
  measF.push(meas(pid, 10, 'red', radiometer, { quantity: 'irradiance', unit: 'W/m2', values: [0.5, 0.51, 0.49] }));
}
write('devices-features.synthetic.json', { schema: 'vlp-measurements/1', exported_at: '2026-12-23T12:00:00.000Z', app: { platform: 'import', version: '0.5.1' }, note: 'SYNTHETIC devices for the v0.5.1 channel and hardware tests. Not real devices or measurements.',
  profiles: [{ ...profile('synthetic-red-only-panel', true), optical: { peak_wavelengths: val([630], 'nm') } }, { ...profile('synthetic-850-panel', true), optical: { peak_wavelengths: val([850], 'nm') } }], measurements: measF });
console.log('wrote tests/fixtures/knowledge/');
