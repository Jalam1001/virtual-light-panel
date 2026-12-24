"""Round 3 (v0.5.1, dataset 1.1.0): applies the source audit in
research/light-biology/extraction/round3/*.json to the records built by
scripts/build-light-biology.py.

Format of the audit files: research/light-biology/extraction/round3/BRIEF.md.
Rules applied here, so that nothing is invented:
- Each of the 17 audited protocol fields gets the auditor's classification:
  reported / derived values are stored with their location, verbatim quote and
  source address; everything else is "unavailable" with a reason
  (not_reported, source_inaccessible, not_applicable, conflicting) and the
  auditor's explanation.
- A "reported" number that does not appear in its quoted text is stored as
  derived, as in rounds 1 and 2.
- A value the format cannot hold (another unit or metric, a list of values,
  words) is never stored as a number: the field becomes unavailable with
  reason "conflicting" (shown as "Conflicting or unresolved") and the source
  notation is kept in `original`. When the protocol holds discrete channels
  that carry the values, the top-level field is "not applicable: see channels".
- Nothing is converted between quantities (no lux to irradiance, no power to
  irradiance without an area).
"""
import glob
import json
import os
import re

FIELDS = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'melanopic_edi', 'duration', 'energy_density',
          'area', 'distance', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population']
NUMERIC = {'wavelength': 'wavelength', 'bandwidth': 'bandwidth', 'irradiance': 'irradiance', 'illuminance': 'illuminance', 'luminance': 'luminance',
           'melanopic_edi': 'melanopic_edi', 'duration': 'duration', 'energy_density': 'energy_density', 'area': 'area', 'distance': 'distance',
           'spectral_irradiance': 'spectral_irradiance', 'optical_power': 'power', 'total_energy': 'energy'}
UNITS = {'wavelength': {'nm'}, 'bandwidth': {'nm'}, 'irradiance': {'mW/cm2', 'W/m2', 'uW/cm2'}, 'illuminance': {'lx'}, 'luminance': {'cd/m2'},
         'melanopic_edi': {'lx'}, 'duration': {'s', 'min', 'h'}, 'energy_density': {'J/cm2', 'mJ/cm2', 'J/m2'}, 'area': {'cm2', 'mm2', 'm2'},
         'distance': {'cm', 'mm', 'm'}, 'spectral_irradiance': {'uW/cm2/nm', 'mW/cm2/nm', 'W/m2/nm'}, 'power': {'mW', 'W'}, 'energy': {'J', 'mJ', 'kJ'}}
CANON = {'wavelength': 'nm', 'bandwidth': 'nm', 'irradiance': 'mW/cm2', 'illuminance': 'lx', 'luminance': 'cd/m2', 'melanopic_edi': 'lx', 'duration': 's',
         'energy_density': 'J/cm2', 'area': 'cm2', 'distance': 'cm', 'spectral_irradiance': 'uW/cm2/nm', 'power': 'mW', 'energy': 'J'}
TEXT_EXTRA = ['source_dimensions', 'measurement_location', 'pulsing', 'weighted_dose', 'thermal_condition']
NUM_EXTRA = ['spectral_irradiance', 'optical_power', 'total_energy']
REASONS = {'not_reported', 'source_inaccessible', 'not_applicable', 'conflicting'}
CHANNEL_PROFILES = {'narrowband_visible', 'tissue_pbm', 'uv'}
CERT_KINDS = {'sd', 'sem', 'ci95', 'range', 'tolerance', 'other'}
UNIT_ALIASES = {'µW/cm2/nm': 'uW/cm2/nm', 'μW/cm2/nm': 'uW/cm2/nm', 'µW/cm2': 'uW/cm2', 'μW/cm2': 'uW/cm2', 'lux': 'lx', 'mW/cm²': 'mW/cm2',
                'J/cm²': 'J/cm2', 'cm²': 'cm2', 'mm²': 'mm2', 'W/m²': 'W/m2', 'J/m²': 'J/m2', 'mJ/cm²': 'mJ/cm2', 'sec': 's', 'minutes': 'min', 'hours': 'h'}


def clip(s, n):
    s = str(s)
    return s if len(s) <= n else s[:n - 1] + '…'


def num_forms(x):
    out = {('%g' % x)}
    if float(x).is_integer():
        i = int(x)
        out |= {str(i), f'{i:,}', f'{i:,}'.replace(',', ' '), f'{i:,}'.replace(',', '\u2009'), f'{i:,}'.replace(',', '.')}
    else:
        out |= {str(x), ('%g' % x).replace('.', '·'), ('%g' % x).replace('.', ',')}
    return out


def in_text(v, text):
    q = (text or '').replace('\u00a0', ' ')
    for x in (v if isinstance(v, list) else [v]):
        if not any(re.search(r'(?<![\d.])' + re.escape(f) + r'(?![\d])', q) for f in num_forms(x)):
            return False
    return True


def is_num(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool)


def num_value(v):
    if is_num(v):
        return v
    if isinstance(v, list) and len(v) == 2 and all(is_num(a) for a in v):
        return [min(v), max(v)]
    return None


def text_of(a):
    if a is None:
        return ''
    if isinstance(a, str):
        return a
    return json.dumps(a, ensure_ascii=False)


def provenance(pub, a, extra_note=None):
    p = {'publication': pub}
    if a.get('location'):
        p['location'] = clip(a['location'], 300)
    if isinstance(a.get('source_url'), str) and re.match(r'^https?://\S+$', a['source_url']):
        p['source_url'] = a['source_url']
    bits = []
    if a.get('quote'):
        bits.append(f'Source text: "{text_of(a["quote"])}"')
    if a.get('note'):
        bits.append(text_of(a['note']))
    if extra_note:
        bits.append(extra_note)
    if bits:
        p['note'] = clip(' '.join(bits), 1500)
    if a.get('derivation'):
        p['derivation'] = clip(text_of(a['derivation']), 1000)
    p['checked_at'] = '2026-12-24 (round 3 source audit)'
    return p


def uncertainty(a):
    u = a.get('uncertainty')
    if u in (None, '', [], {}):
        return None
    if isinstance(u, dict) and u.get('kind') in CERT_KINDS:
        out = {'kind': u['kind']}
        v = num_value(u.get('value'))
        if v is not None:
            out['value'] = v
        if u.get('note'):
            out['note'] = clip(text_of(u['note']), 500)
        return out
    return {'kind': 'other', 'note': clip(text_of(u), 500)}


def reason_note(a):
    bits = [text_of(a.get(k)) for k in ('reason', 'note') if a.get(k)]
    if a.get('values'):
        bits.append('Values: ' + text_of(a['values']))
    if a.get('band_values'):
        bits.append('Band values: ' + text_of(a['band_values']))
    if a.get('value_text'):
        bits.append(text_of(a['value_text']))
    return clip(' '.join(bits), 1500) if bits else None


def add_common(q, a):
    if a.get('original'):
        q['original'] = clip(text_of(a['original']), 500)
    ml = a.get('measurement_location')
    if ml:
        q['measurement_location'] = clip(text_of(ml), 300)
    u = uncertainty(a)
    if u:
        q['uncertainty'] = u
    return q


def unavailable(cls, reason, note, a):
    q = {'status': 'unavailable', 'value': None}
    if cls in CANON:
        q['unit'] = CANON[cls]
    q['reason'] = reason
    if note:
        q['reason_note'] = note
    add_common(q, a)
    src = {k: a[k] for k in ('location', 'source_url') if a.get(k)}
    if src:
        q['provenance'] = provenance(None, a)
        q['provenance'].pop('publication', None)
        q['provenance'].pop('note', None)
    return q


def norm_unit(u):
    if not isinstance(u, str):
        return None
    u = u.strip()
    return UNIT_ALIASES.get(u, u)


def quantity(cls, a, pub, log, ctx, channels_hold=False):
    """Audited field -> dataset quantity (numeric unit class cls, or 'text' / 'spd')."""
    if not isinstance(a, dict):
        return unavailable(cls, 'not_reported', 'No audit entry; nothing stated.', {})
    st = a.get('status')
    if st in ('not_reported', 'source_inaccessible', 'not_applicable'):
        return unavailable(cls, st, reason_note(a), a)
    if st not in ('reported', 'derived', 'conflicting'):
        log(f'- {ctx}: unknown status {st!r}, stored as not reported')
        return unavailable(cls, 'not_reported', reason_note(a), a)
    if cls == 'text':
        v = a.get('value')
        if not isinstance(v, str) or not v.strip():
            v = a.get('original') if isinstance(a.get('original'), str) else (text_of(v) if v not in (None, '', []) else None)
        if not v:
            return unavailable(cls, 'conflicting' if st == 'conflicting' else 'not_reported', reason_note(a), a)
        q = {'status': 'reported', 'value': clip(v, 500), 'provenance': provenance(pub, a)}
        if st == 'conflicting':
            q['reason'] = 'conflicting'
            q['reason_note'] = reason_note(a) or 'Sources disagree.'
        return add_common(q, a)
    if cls == 'spd':
        pairs = a.get('value')
        if isinstance(pairs, list) and len(pairs) >= 2 and all(isinstance(p, list) and len(p) == 2 and all(is_num(x) for x in p) for p in pairs):
            q = {'status': 'reported', 'value': pairs, 'unit': a.get('unit') or 'relative', 'provenance': provenance(pub, a)}
        else:
            d = a.get('description') or (a.get('value') if isinstance(a.get('value'), str) else None) or a.get('original')
            if not d:
                return unavailable(cls, 'conflicting' if st == 'conflicting' else 'not_reported', reason_note(a), a)
            q = {'status': 'reported', 'description': clip(text_of(d), 500), 'provenance': provenance(pub, a)}
        if st == 'conflicting':
            q['reason'] = 'conflicting'
            q['reason_note'] = reason_note(a) or 'Sources disagree.'
        return add_common(q, a)
    v = num_value(a.get('value'))
    unit = norm_unit(a.get('unit'))
    if v is None or unit not in UNITS[cls] or (is_num(v) and v == 0) or (isinstance(v, list) and v[0] < 0) or (is_num(v) and v < 0):
        if channels_hold:
            return unavailable(cls, 'not_applicable', clip('Given per spectral channel; see channels. ' + (reason_note(a) or ''), 1500), a)
        note = 'Reported in a form this field cannot store as one number in an accepted unit: ' + (text_of(a.get('original')) or text_of(a.get('value')))
        rn = reason_note(a)
        log(f'- {ctx}: {st} value {a.get("value")!r} unit {a.get("unit")!r} kept as text (unresolved)')
        return unavailable(cls, 'conflicting', clip(note + ('. ' + rn if rn else ''), 1500), a)
    status = 'derived' if st == 'derived' else 'reported'
    extra = None
    if status == 'reported' and not in_text(v, a.get('quote')):
        status = 'derived'
        extra = 'The figure is not written in the quoted text itself; it was read from a table cell, converted or computed by the auditor.'
        log(f'- {ctx}: {v} {unit} stored as derived (not literally in quote)')
    q = {'status': status, 'value': v, 'unit': unit, 'provenance': provenance(pub, a, extra)}
    if status == 'derived' and not q['provenance'].get('note'):
        q['provenance']['note'] = a.get('derivation') or 'Derived by the auditor.'
    if st == 'conflicting':
        q['reason'] = 'conflicting'
        q['reason_note'] = reason_note(a) or 'Sources disagree.'
    return add_common(q, a)


def is_value(q):
    return isinstance(q, dict) and q.get('status') in ('reported', 'derived')


def channel_records(p, pub, log):
    out = []
    for ch in p.get('channels') or []:
        wl = ch.get('wavelength') or {}
        vals = wl.get('value')
        labels = [(ch.get('label') or 'channel', wl)]
        if isinstance(vals, list) and len(vals) > 2:
            labels = [(f'{ch.get("label")} peak {x} nm', dict(wl, value=x)) for x in vals]
        for label, w in labels:
            rec = {'label': clip(label, 100), 'wavelength': quantity('wavelength', w, pub, log, f'{p["protocol_id"]} channel {label} wavelength')}
            for k, cls in [('bandwidth', 'bandwidth'), ('irradiance', 'irradiance'), ('spectral_irradiance', 'spectral_irradiance'),
                           ('energy_density', 'energy_density'), ('optical_power', 'power')]:
                if isinstance(ch.get(k), dict):
                    rec[k] = quantity(cls, ch[k], pub, log, f'{p["protocol_id"]} channel {label} {k}')
            other = {k: v for k, v in ch.items() if k not in ('label', 'wavelength', 'bandwidth', 'irradiance', 'spectral_irradiance', 'energy_density', 'optical_power', 'note')}
            note = ' '.join(x for x in [text_of(ch.get('note')) if ch.get('note') else '', ('Other values: ' + text_of(other)) if other else ''] if x)
            if note:
                rec['note'] = clip(note, 2000)
            out.append(rec)
    return out


def arm_records(p, protocol_ids):
    out = []
    av = p.get('arm_values') or {}
    for a in p.get('arms') or []:
        label = a.get('label') or 'arm'
        role = a.get('role') if a.get('role') in ('intervention', 'control', 'placebo', 'comparator') else 'comparator'
        rec = {'label': clip(label, 200), 'role': role}
        desc = a.get('light_condition') or a.get('description')
        if label in av:
            desc = (text_of(desc) + ' ' if desc else '') + 'Condition values: ' + text_of(av[label])
        if desc:
            rec['description'] = clip(text_of(desc), 2000)
        n = a.get('n')
        if isinstance(n, int) and not isinstance(n, bool) and n >= 1:
            rec['n'] = n
        if isinstance(a.get('maps_to'), str) and a['maps_to'] in protocol_ids:
            rec['protocol'] = a['maps_to']
        note = ' '.join(x for x in [text_of(a.get('note')) if a.get('note') else '', f'n source: "{a["n_quote"]}"' if a.get('n_quote') else '',
                                    f'({a["location"]})' if a.get('location') else ''] if x)
        if note:
            rec['note'] = clip(note, 2000)
        out.append(rec)
    return out


def load(root):
    files = sorted(glob.glob(os.path.join(root, 'research', 'light-biology', 'extraction', 'round3', '*.json')))
    return [(os.path.relpath(f, root), json.load(open(f, encoding='utf-8'))) for f in files]


def apply(out, root, log, extra=None):
    """Returns the audit rows for the before/after matrix and the conflict list.
    extra: further (name, audit) pairs in the same format (round 4 builds them in memory)."""
    audits = load(root) + list(extra or [])
    prot = {r['id']: r for r in out['protocols']}
    effs = {r['id']: r for r in out['effects']}
    pubs = {r['id']: r for r in out['publications']}
    audit_rows, conflicts, corrections = [], [], []
    seen = set()
    for rel, d in audits:
        for p in d['protocols']:
            pid = p['protocol_id']
            rec = prot.get(pid)
            if rec is None:
                raise SystemExit(f'round3: unknown protocol {pid} in {rel}')
            seen.add(pid)
            pub = rec['publications'][0]
            profile = p.get('parameter_profile')
            basis = p.get('exposure_basis')
            rec['parameter_profile'] = profile
            rec['exposure_basis'] = basis
            chans = channel_records(p, pub, log) if profile in CHANNEL_PROFILES else []
            folded = [] if profile in CHANNEL_PROFILES else (p.get('channels') or [])
            if chans:
                rec['channels'] = chans
            channel_fields = {k for c in chans for k in c if k != 'label' and is_value(c.get(k))}
            if any(is_value(c['wavelength']) for c in chans):
                channel_fields.add('wavelength')
            for f in FIELDS:
                a = p['fields'].get(f)
                cls = 'spd' if f == 'spd' else (NUMERIC.get(f) or 'text')
                before = rec.get(f)
                q = quantity(cls, a, pub, log, f'{pid} {f}', channels_hold=f in channel_fields)
                rec[f] = q
                audit_rows.append({'protocol': pid, 'field': f, 'before': before, 'after': q, 'audit': a or {}, 'file': rel})
            ex = p.get('extra') or {}
            notes_extra = []
            for k in NUM_EXTRA:
                a = ex.get(k)
                if isinstance(a, dict) and a.get('status') in ('reported', 'derived', 'conflicting', 'source_inaccessible'):
                    rec[k] = quantity(NUMERIC[k], a, pub, log, f'{pid} {k}')
                    audit_rows.append({'protocol': pid, 'field': k, 'before': None, 'after': rec[k], 'audit': a, 'file': rel})
            for k in TEXT_EXTRA:
                a = ex.get(k)
                if isinstance(a, dict) and a.get('status') in ('reported', 'derived', 'conflicting', 'source_inaccessible'):
                    rec[k] = quantity('text', a, pub, log, f'{pid} {k}')
                    audit_rows.append({'protocol': pid, 'field': k, 'before': None, 'after': rec[k], 'audit': a, 'file': rel})
            for k, a in ex.items():
                if k in NUM_EXTRA or k in TEXT_EXTRA or not isinstance(a, dict) or a.get('status') not in ('reported', 'derived'):
                    continue
                notes_extra.append(f'{k.replace("_", " ")}: {text_of(a.get("value") or a.get("original"))}' + (f' ({a["location"]})' if a.get('location') else ''))
            for c in folded:
                notes_extra.append(f'Spectral primaries of the source ({text_of(c.get("label"))}): ' + text_of((c.get('wavelength') or {}).get('original') or (c.get('wavelength') or {}).get('value')) + ' nm. These describe the source design, not separate exposures.')
            arms = arm_records(p, prot)
            if arms:
                rec['arms'] = arms
            hu = p.get('hardware_used') or {}
            if hu.get('description'):
                rec['equipment_note'] = clip('As described by the source: ' + text_of(hu['description']) + (f' ({hu["location"]})' if hu.get('location') else ''), 2000)
            extra_notes = []
            if notes_extra:
                extra_notes.append('Other source details: ' + '; '.join(notes_extra) + '.')
            if p.get('notes'):
                extra_notes.append('Audit note (2026-12-24): ' + text_of(p['notes']))
            if extra_notes:
                rec['notes'] = clip(((rec.get('notes') or '') + ' ' + ' '.join(extra_notes)).strip(), 4000)
            for c in p.get('conflicts') or []:
                conflicts.append(dict(c, protocol=pid, file=rel))
            for c in p.get('corrections') or []:
                corrections.append(dict(c, protocol=pid, file=rel))
            rec['verification'] = dict(rec['verification'], reviewed_at='2026-12-24',
                                       note='Round 3 (2026-12-24): every parameter re-checked against the source where it could be read; each missing parameter carries a reason. Source verified means checked against the source, not scientifically approved.')
        for e in d.get('effects') or []:
            rec = effs.get(e['effect_id'])
            if rec is None:
                raise SystemExit(f'round3: unknown effect {e["effect_id"]} in {rel}')
            pub = rec['publications'][0] if rec.get('publications') else None
            for k in ('population', 'control', 'endpoint', 'result', 'attributed_certainty'):
                if isinstance(e.get(k), str) and e[k].strip():
                    rec[k] = clip(e[k], 3000)
            if isinstance(e.get('uncertainty'), str) and e['uncertainty'].strip():
                rec['result_uncertainty'] = clip(e['uncertainty'], 2000)
            ss = e.get('sample_size') or {}
            if isinstance(ss, dict) and isinstance(ss.get('value'), int) and not isinstance(ss.get('value'), bool) and ss['value'] > 0:
                st = 'reported' if in_text(ss['value'], ss.get('quote')) else 'derived'
                rec['sample_size'] = {'status': st, 'value': ss['value'], 'unit': 'count',
                                      'provenance': provenance(pub, ss, None if st == 'reported' else 'Count read from the source but not written as digits in the quoted text (for example spelled out, or summed by the auditor).')}
            for k in ('limitations', 'adverse_findings'):
                xs = [clip(text_of(x), 1500) for x in (e.get(k) or []) if x]
                if xs:
                    rec[k] = xs
            dirn = e.get('direction')
            if dirn == 'null_result':
                rec['result_type'] = 'null'
            elif dirn in ('beneficial', 'harmful', 'context_dependent'):
                if dirn != rec['direction']:
                    log(f'- {rec["id"]}: direction {rec["direction"]} -> {dirn} (round 3 audit)')
                    corrections.append({'protocol': rec['id'], 'field': 'direction', 'previous': rec['direction'], 'updated': dirn, 'reason': text_of(e.get('notes')), 'file': rel})
                    rec['direction'] = dirn
                rec['result_type'] = 'adverse' if dirn == 'harmful' else ('positive' if dirn == 'beneficial' else 'mixed')
            if e.get('notes'):
                rec['notes'] = clip(((rec.get('notes') or '') + ' Audit note (2026-12-24): ' + text_of(e['notes'])).strip(), 2000)
        for pb in d.get('publications') or []:
            rec = pubs.get(pb['id'])
            if rec is None:
                raise SystemExit(f'round3: unknown publication {pb["id"]} in {rel}')
            for k, pat in (('pmid', r'^[1-9]\d{0,8}$'), ('doi', r'^10\.\d{4,9}/\S+$')):
                v = pb.get(k)
                conf = pb.get(f'{k}_confirmed_at')
                if isinstance(v, str) and re.match(pat, v) and isinstance(conf, str) and conf.startswith('http'):
                    if rec.get(k) and rec[k] != v:
                        conflicts.append({'what': f'{pb["id"]} {k}', 'values': [rec[k], v], 'where': ['v0.5.0 record', conf], 'kind': 'substantive', 'note': 'Identifier differs from the earlier record; the confirmed one is kept.', 'file': rel})
                    if rec.get(k) != v:
                        log(f'- {pb["id"]}: {k} set to {v} (confirmed at {conf})')
                    rec[k] = v
            if pb.get('access') or pb.get('corrections'):
                bits = ([f'Access in round 3: {text_of(pb["access"])}'] if pb.get('access') else []) + [text_of(x) for x in pb.get('corrections') or []]
                rec['notes'] = clip(((rec.get('notes') or '') + ' ' + ' | '.join(bits)).strip(), 4000)
    missing = sorted(set(prot) - seen)
    if missing:
        raise SystemExit(f'round3: protocols not audited: {missing}')
    return audit_rows, conflicts, corrections
