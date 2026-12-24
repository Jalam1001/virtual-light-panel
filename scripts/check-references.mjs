#!/usr/bin/env node
// Checks every publication DOI, PMID and URL against their registries.
// Runs in CI (the agent environment cannot reach doi.org, Crossref or NCBI).
//
//   node scripts/check-references.mjs <out.json> <dataset.json> [extraction.json ...]
//
// For each DOI: doi.org must answer with a redirect (the DOI is registered);
// Crossref metadata (title, first author, year, journal) is recorded and
// compared with the record. For each PMID: NCBI esummary title and DOI are
// compared. For a DOI without a PMID, NCBI is asked which PMID carries it.
// For each URL: the HTTP status after redirects (many publishers refuse
// automated requests; that is recorded as "refused", not as a broken link).
// Nothing is changed in the dataset; the report is evidence for review.
import { readFileSync, writeFileSync } from 'node:fs';

const [out, ...inputs] = process.argv.slice(2);
if (!out || !inputs.length) { console.error('usage: check-references.mjs <out.json> <dataset.json> [extraction.json ...]'); process.exit(2); }
const UA = 'vlp-reference-check/1 (GitHub Actions; https://github.com/Jalam1001/virtual-light-panel)';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const norm = (s) => String(s || '').toLowerCase().normalize('NFKD').replace(/[\u0300-\u036f]/g, '').replace(/<[^>]+>/g, '').replace(/[^a-z0-9]+/g, ' ').trim();

function items() {
  const seen = new Map();
  const add = (src, p) => {
    const key = p.id || p.key;
    const it = { key, source: src, title: p.title || null, year: p.year || null, first_author: Array.isArray(p.authors) ? p.authors[0] : null, doi: p.doi || null, pmid: p.pmid ? String(p.pmid) : null, urls: [...new Set([p.url, ...(Array.isArray(p.verified_via) ? p.verified_via : [])].filter((u) => typeof u === 'string' && /^https?:\/\//.test(u)))] };
    seen.set(`${src}|${key}`, it);
  };
  for (const f of inputs) {
    const d = JSON.parse(readFileSync(f, 'utf8'));
    for (const p of d.publications || []) add(f, p);
  }
  return [...seen.values()];
}

async function get(url, opts = {}) {
  for (let i = 0; i < 3; i++) {
    try {
      const r = await fetch(url, { headers: { 'user-agent': UA, accept: opts.accept || '*/*' }, redirect: opts.redirect || 'follow', signal: AbortSignal.timeout(30000) });
      if (r.status === 429) { await sleep(3000 * (i + 1)); continue; }
      return r;
    } catch (e) { if (i === 2) return { status: 0, error: String(e.message || e) }; await sleep(2000); }
  }
  return { status: 429 };
}

async function checkDoi(doi) {
  const res = { doi };
  const r = await get(`https://doi.org/${encodeURI(doi)}`, { redirect: 'manual' });
  res.doi_org_status = r.status;
  res.resolves_to = r.headers?.get?.('location') || null;
  res.registered = r.status >= 300 && r.status < 400;
  await sleep(300);
  const c = await get(`https://api.crossref.org/works/${encodeURIComponent(doi)}`, { accept: 'application/json' });
  res.crossref_status = c.status;
  if (c.status === 200) {
    const m = (await c.json()).message;
    res.crossref = { title: (m.title || [])[0] || null, first_author: m.author?.[0]?.family || m.author?.[0]?.name || null, year: (m.issued?.['date-parts']?.[0] || [])[0] || null, journal: (m['container-title'] || [])[0] || null, volume: m.volume || null, page: m.page || m['article-number'] || null, type: m.type || null, relation: m.relation ? Object.keys(m.relation) : [], update_to: m['update-to'] || null };
  }
  await sleep(300);
  return res;
}

async function ncbi(path) {
  const r = await get(`https://eutils.ncbi.nlm.nih.gov/entrez/eutils/${path}&tool=vlp-reference-check`, { accept: 'application/json' });
  await sleep(400);
  return r.status === 200 ? r.json() : null;
}

async function checkPmid(pmid) {
  const j = await ncbi(`esummary.fcgi?db=pubmed&retmode=json&id=${encodeURIComponent(pmid)}`);
  const s = j?.result?.[pmid];
  if (!s || s.error) return { pmid, found: false };
  const doi = (s.articleids || []).find((a) => a.idtype === 'doi')?.value || null;
  return { pmid, found: true, title: s.title, first_author: s.sortfirstauthor || null, year: Number(String(s.pubdate || '').slice(0, 4)) || null, journal: s.source, doi, pubtype: s.pubtype || [] };
}

async function pmidForDoi(doi) {
  const j = await ncbi(`esearch.fcgi?db=pubmed&retmode=json&term=${encodeURIComponent(`${doi}[doi]`)}`);
  const ids = j?.esearchresult?.idlist || [];
  return ids.length === 1 ? ids[0] : null;
}

async function checkUrl(url) {
  const r = await get(url);
  await sleep(300);
  const s = r.status;
  return { url, status: s, state: s >= 200 && s < 300 ? 'ok' : s === 401 || s === 403 || s === 429 || s === 451 ? 'refused' : s === 0 ? 'no_answer' : s === 404 || s === 410 ? 'missing' : 'other' };
}

const titleMatch = (a, b) => { const x = norm(a); const y = norm(b); if (!x || !y) return null; return x === y || x.includes(y) || y.includes(x) || (x.slice(0, 40) === y.slice(0, 40)); };

const report = { checked_at: new Date().toISOString(), runner: 'GitHub Actions', items: [] };
const doiCache = new Map(); const pmidCache = new Map(); const urlCache = new Map();
for (const it of items()) {
  const row = { key: it.key, source: it.source, title: it.title, year: it.year };
  if (it.doi) {
    if (!doiCache.has(it.doi.toLowerCase())) doiCache.set(it.doi.toLowerCase(), await checkDoi(it.doi));
    row.doi = doiCache.get(it.doi.toLowerCase());
    row.doi_title_match = titleMatch(it.title, row.doi.crossref?.title);
    row.doi_year_match = row.doi.crossref?.year != null && it.year != null ? Math.abs(row.doi.crossref.year - it.year) <= 1 : null;
    if (!it.pmid) row.pmid_found_by_doi = await pmidForDoi(it.doi);
  }
  const pmid = it.pmid || row.pmid_found_by_doi;
  if (pmid) {
    if (!pmidCache.has(pmid)) pmidCache.set(pmid, await checkPmid(pmid));
    row.pmid = pmidCache.get(pmid);
    row.pmid_title_match = titleMatch(it.title, row.pmid.title);
    row.pmid_doi_match = it.doi && row.pmid.doi ? it.doi.toLowerCase() === row.pmid.doi.toLowerCase() : null;
  }
  row.urls = [];
  for (const u of it.urls) { if (!urlCache.has(u)) urlCache.set(u, await checkUrl(u)); row.urls.push(urlCache.get(u)); }
  report.items.push(row);
  console.log(`${it.key}: doi ${row.doi ? (row.doi.registered ? 'registered' : `NOT registered (${row.doi.doi_org_status})`) : '-'}, title ${row.doi_title_match ?? '-'}, pmid ${row.pmid ? (row.pmid.found ? row.pmid.pmid : 'not found') : '-'}, urls ${row.urls.map((u) => u.state).join(',') || '-'}`);
}
report.summary = {
  items: report.items.length,
  dois: report.items.filter((r) => r.doi).length,
  dois_registered: report.items.filter((r) => r.doi?.registered).length,
  doi_title_mismatch: report.items.filter((r) => r.doi_title_match === false).map((r) => r.key),
  pmids_checked: report.items.filter((r) => r.pmid).length,
  pmid_doi_mismatch: report.items.filter((r) => r.pmid_doi_match === false).map((r) => r.key),
  urls: urlCache.size,
  url_states: [...urlCache.values()].reduce((a, u) => ({ ...a, [u.state]: (a[u.state] || 0) + 1 }), {}),
};
writeFileSync(out, JSON.stringify(report, null, 1));
console.log(JSON.stringify(report.summary, null, 1));
