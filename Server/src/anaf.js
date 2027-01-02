// Legătura cu RO e-Factura: legarea contului cu semnătura electronică, trimiterea facturilor și sigiliul ANAF.
// Reguli: o factură nu pleacă de două ori; dacă nu știm dacă a ajuns, o căutăm la ANAF înainte să mai încercăm.
// Cheile de acces stau criptate, cu cheia contului. Documentația: static.anaf.ro (OAuth) și mfinante.gov.ro/efactura (API).
import { lipsaXml, xmlFactura } from "./efactura.js";
import { EMAILURI } from "./emailuri.js";

const OAUTH = "https://logincert.anaf.ro/anaf-oauth2/v1", API = "https://api.anaf.ro", PUBLIC = "https://webservicesp.anaf.ro/prod/FCTEL/rest/validare/FACT1", DIRECT = "https://webserviceapl.anaf.ro";
const ZI = 86400, PRELUNGIRE = 15 * ZI, LAG = 1200, SIGUR = ZI;
/** Fazele în care factura a plecat și încă nu știm răspunsul. */
export const IN_DRUM = ["trimite", "prelucrare", "nesigur"];
/** Până o probăm pe viu, legătura o vede doar administratorul. */
export const disponibil = (env, admin) => !!(env.ANAF_CLIENT && env.ANAF_SECRET && (admin || env.ANAF_PORNIT));
const intors = (origine) => `${origine}/api/spv/gata`;
/** Documentele care merg în e-Factura: facturi și storno către clienți din România. */
export const mergeLaAnaf = (tip, d) => ["factura", "storno"].includes(tip) && (d.client.tara ?? "RO") === "RO";
/** O factură respinsă și apoi stornată nu mai are ce căuta la ANAF, și nici storno-ul ei. */
export const laAnaf = (r, d, s) => mergeLaAnaf(r.tip, d) && !s.faraAnaf && !(r.anaf === "nok" && s.stornata);
/** Când omul poate bifa singur că factura e la ANAF, deși a plecat din aplicație: nu mai avem de unde afla răspunsul. */
export const manual = (r, s, legat, t) => IN_DRUM.includes(r.anaf) && (!legat || t - (s.anaf?.la ?? 0) > ZI);
/** Fără CUI, clientul e persoană fizică și factura merge pe drumul B2C. */
const b2c = (d) => { const c = String(d.client.cui ?? "").trim(); return !c || /^\d{13}$/.test(c); };
const simplu = (s) => s.replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n))).replace(/&amp;/g, "&");
const atribut = (x, n) => { const m = new RegExp(`\\b${n}\\s*=\\s*"([^"]*)"`, "i").exec(x); return m && simplu(m[1]); };
/** Trimiterea direct din browserul omului: ANAF îi cere semnătura pe loc, fără aplicație aprobată. Până e probată pe viu, o vede doar administratorul. */
export const direct = (env, admin) => !!(admin || env.SPV_DIRECT);
export const adresaDirecta = (d, test = false) => `${DIRECT}/${test ? "test" : "prod"}/FCTEL/rest/${b2c(d) ? "uploadb2c" : "upload"}?standard=UBL&cif=${String(d.furnizor.cui).replace(/\D/g, "")}`;
/** Ce a scris ANAF în filă, copiat de om. null dacă textul nu e un răspuns de la ANAF. */
export function citesteRaspuns(x) {
  const t = String(x ?? ""), index = atribut(t, "index_incarcare"), stare = atribut(t, "stare"), gresit = erori(t);
  if (index && /^\d{1,20}$/.test(index) && atribut(t, "ExecutionStatus") !== "1") return { fel: "primita", index, ora: atribut(t, "dateResponse") };
  if (stare === "ok" || stare === "nok") return { fel: stare }; if (/prelucrare/i.test(stare ?? "")) return { fel: "prelucrare" };
  return gresit || atribut(t, "ExecutionStatus") === "1" ? { fel: "refuzata", eroare: gresit } : null;
}
/** O factură fictivă, pentru serverul de test al ANAF. */
export const documentProba = (emitent) => { const azi = new Date().toISOString().slice(0, 10); return { tip: "factura", serie: "PROBA", numar: String(Math.floor(Date.now() / 1000)), emisa: azi, scadenta: azi, moneda: "RON", furnizor: emitent, client: { ...emitent, nume: emitent.denumire }, linii: [{ nume: "Factura de proba", um: "buc", cant: 1000, pret: 100, valoare: 100 }], total: 100, temei: "Neplătitor de TVA, scutit conform art. 310 din Codul fiscal." }; };
const erori = (x) => [...new Set([...x.matchAll(/\berrorMessage\s*=\s*"([^"]*)"/gi)].map((m) => simplu(m[1]).replace(/\s+/g, " ").trim()))].filter(Boolean).slice(0, 4).join(" ").slice(0, 600);

/** Fișierele dintr-un ZIP mic, cum trimite ANAF: factura sau erorile, plus sigiliul. */
export async function dezarhiveaza(b) {
  const v = new DataView(b.buffer, b.byteOffset, b.byteLength), t = new TextDecoder(), r = {}; let e = b.length - 22; while (e >= 0 && v.getUint32(e, true) !== 0x06054b50) e--; if (e < 0) throw new Error("zip");
  let p = v.getUint32(e + 16, true); const n = Math.min(v.getUint16(e + 10, true), 20);
  for (let i = 0; i < n; i++) {
    if (v.getUint32(p, true) !== 0x02014b50) throw new Error("zip"); const met = v.getUint16(p + 10, true), m = v.getUint32(p + 20, true), ln = v.getUint16(p + 28, true), nume = t.decode(b.subarray(p + 46, p + 46 + ln)), l = v.getUint32(p + 42, true), d = l + 30 + v.getUint16(l + 26, true) + v.getUint16(l + 28, true), c = b.subarray(d, d + m);
    if (v.getUint32(p + 24, true) > 5_000_000) throw new Error("zip mare"); r[nume] = met === 0 ? t.decode(c) : await new Response(new Blob([c]).stream().pipeThrough(new DecompressionStream("deflate-raw"))).text(); p += 46 + ln + v.getUint16(p + 30, true) + v.getUint16(p + 32, true);
  }
  return r;
}

/** Tot ce ține de un cont: poate fi chemat și de om, și din oră în oră. */
export function anaf(env, id, k) {
  const { Eroare, acum, cripteaza, decripteaza, sha } = k, sql = (s, ...v) => env.DB.prepare(s).bind(...v), nu = (m, cod = 400, extra) => { throw new Eroare(cod, m, extra); };
  const pune = (x) => cripteaza(env, id, new TextEncoder().encode(JSON.stringify(x))), scoate = async (b) => JSON.parse(new TextDecoder().decode(await decripteaza(env, id, b)));
  const rand = () => sql("SELECT * FROM anaf WHERE cont = ?", id).first();
  const cheie = async (corp) => {
    const r = await fetch(`${OAUTH}/token`, { method: "POST", signal: AbortSignal.timeout(20_000), headers: { Authorization: `Basic ${btoa(`${env.ANAF_CLIENT.trim()}:${env.ANAF_SECRET.trim()}`)}`, "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" }, body: new URLSearchParams(corp) });
    let j; try { j = JSON.parse(await r.text()); } catch {} return { cod: r.status, j };
  };
  /** Când expiră cheia, citit din ea; dacă nu se poate, 90 de zile, ca în ghidul ANAF. */
  const expira = (j) => { try { const e = JSON.parse(atob(j.access_token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))).exp; if (Number.isSafeInteger(e) && e > acum()) return e; } catch {} return acum() + (Number(j.expires_in) > 0 ? Number(j.expires_in) : 90 * ZI); };
  const cere = async (acces, cale, o = {}) => fetch(API + cale, { ...o, signal: AbortSignal.timeout(25_000), headers: { Authorization: `Bearer ${acces}`, ...(o.headers ?? {}) } });

  // ---- legarea
  /** Variantele le poate încerca doar administratorul: 1 cere drepturile pe nume, 2 nu trimite stare, 3 le are pe amândouă, 4 are și adresa necodificată. */
  async function leaga(origine, varianta = 0) {
    const s = [...crypto.getRandomValues(new Uint8Array(24))].map((x) => x.toString(16).padStart(2, "0")).join("");
    await env.DB.batch([sql("DELETE FROM anaf_stari WHERE cont = ? OR expira < ?", id, acum()), sql("INSERT INTO anaf_stari (amprenta, cont, expira) VALUES (?, ?, ?)", await sha(s), id, acum() + 1800)]);
    const q = new URLSearchParams({ response_type: "code", client_id: env.ANAF_CLIENT.trim(), redirect_uri: intors(origine), token_content_type: "jwt", ...(varianta < 2 ? { state: s } : {}), ...(varianta % 2 ? { scope: "clientappid info issuer role serial" } : {}) }).toString().replaceAll("+", "%20");
    return { adresa: `${OAUTH}/authorize?${varianta === 4 ? q.replace(encodeURIComponent(intors(origine)), intors(origine)) : q}`, stare: s };
  }
  /** Codul de la ANAF se acceptă doar în contul care a pornit legarea. Altfel cineva și-ar putea lega firma altuia. */
  async function gata({ cod, stare }, origine, cui) {
    if (!/^[0-9a-f]{48}$/.test(stare ?? "") || typeof cod !== "string" || !cod || cod.length > 4000) nu("Conectarea nu s-a terminat. Încearcă din nou.");
    const s = await sql("DELETE FROM anaf_stari WHERE amprenta = ? AND cont = ? AND expira > ? RETURNING cont", await sha(stare), id, acum()).first(); if (!s) nu("Legarea a expirat sau a fost pornită din alt cont. Încearcă din nou.", 409);
    let r; try { r = await cheie({ grant_type: "authorization_code", code: cod, redirect_uri: intors(origine), token_content_type: "jwt" }); } catch { nu("ANAF nu răspunde acum. Încearcă din nou peste câteva minute.", 502); }
    if (r.cod !== 200 || !r.j?.access_token || !r.j?.refresh_token) { console.error("anaf legare", r.cod, r.j?.error); nu("ANAF nu a confirmat conectarea la SPV. Încearcă din nou.", 502); }
    // Semnătura trebuie să aibă drept în SPV pe firma de pe facturi.
    let l; try { const x = await cere(r.j.access_token, `/prod/FCTEL/rest/listaMesajeFactura?zile=1&cif=${cui}`); if (x.status === 403 || x.status === 401) l = "drept"; else l = String(JSON.parse(await x.text()).eroare ?? ""); } catch { l = ""; }
    if (/drept/i.test(l)) nu(`Semnătura aceasta nu are drept în SPV pentru CUI ${cui}. Înregistreaz-o întâi la ANAF pentru activitatea ta, apoi conectează din nou SPV.`, 409);
    await sql("INSERT INTO anaf (cont, date, expira, pana, stare, lacat) VALUES (?1, ?2, ?3, ?4, 'bun', 0) ON CONFLICT (cont) DO UPDATE SET date = ?2, expira = ?3, pana = ?4, stare = 'bun', lacat = 0, primite_la = 0, primite_pana = 0", id, await pune({ acces: r.j.access_token, reinnoire: r.j.refresh_token, cui }), expira(r.j), acum() + 365 * ZI).run();
  }
  /** Facturile care așteptau rămân așteptând: pleacă după ce leagă din nou. */
  async function dezleaga() { await env.DB.batch([sql("DELETE FROM anaf WHERE cont = ?", id), sql("DELETE FROM anaf_stari WHERE cont = ?", id)]); }
  const vedere = async (admin) => { const r = await rand(); return { cui: r ? (await scoate(r.date)).cui : null, disponibil: disponibil(env, admin), direct: direct(env, admin), legat: r?.stare === "bun", expirat: r?.stare === "expirat", pana: r?.pana ?? null }; };

  /**
   * Cheia de acces, prelungită din timp. ANAF dă și o cheie nouă de reînnoire la fiecare prelungire, deci o face un singur
   * lucrător odată; altfel a doua cerere ar folosi o cheie deja moartă.
   */
  async function acces(silit = false) {
    let r = await rand(); if (!r || r.stare !== "bun") nu(r ? "Legătura cu SPV a expirat. Conectează-te din nou, din Setări facturi." : "Conectează întâi SPV, din Setări facturi.", 409, { cereAnaf: true });
    let d = await scoate(r.date); if (!silit && r.expira > acum() + PRELUNGIRE) return d;
    const semn = acum() + 60, lacat = await sql("UPDATE anaf SET lacat = ? WHERE cont = ? AND lacat < ? AND expira = ?", semn, id, acum(), r.expira).run();
    if (!lacat.meta.changes) { r = await rand(); if (r?.stare === "bun" && r.expira > acum() + 60) return scoate(r.date); nu("ANAF nu răspunde acum. Încearcă din nou peste un minut.", 502); }
    let x; try { x = await cheie({ grant_type: "refresh_token", refresh_token: d.reinnoire }); } catch { x = { cod: 0 }; }
    // Se scrie doar peste legătura citită: dacă omul a legat din nou între timp, rămâne a lui.
    const scrie = async (ce, ...v) => (await sql(`UPDATE anaf SET ${ce} WHERE cont = ? AND lacat = ? AND expira = ?`, ...v, id, semn, r.expira).run()).meta.changes;
    if (x.cod === 200 && x.j?.access_token) { d = { ...d, acces: x.j.access_token, reinnoire: x.j.refresh_token ?? d.reinnoire }; return await scrie("date = ?, expira = ?, pana = ?, lacat = 0", await pune(d), expira(x.j), x.j.refresh_token ? acum() + 365 * ZI : r.pana) ? d : acces(); }
    console.error("anaf prelungire", x.cod, x.j?.error);
    // Doar un refuz limpede închide legătura; o pană la ANAF nu. Altfel, mai încercăm peste zece minute.
    const refuz = x.cod >= 400 && x.cod < 500 && x.cod !== 429 && x.j?.error && x.j.error !== "invalid_client", moarta = refuz && (silit || x.j.error === "invalid_grant" || r.expira <= acum() + 60);
    if (!await scrie("stare = ?, lacat = ?", moarta ? "expirat" : "bun", moarta ? 0 : acum() + 600)) return acces();
    if (moarta) nu("Legătura cu SPV a expirat. Conectează-te din nou, din Setări facturi.", 409, { cereAnaf: true });
    if (!silit && r.expira > acum() + 60) return d; nu("ANAF nu răspunde acum. Încearcă din nou mai târziu.", 502);
  }

  // ---- trimiterea
  const doc = async (fid) => { const r = await sql("SELECT * FROM facturi WHERE cont = ? AND id = ?", id, fid).first(); if (!r) nu("Documentul nu există.", 404); const d = await scoate(r.date); return { r, d: { ...d, tip: r.tip, serie: r.serie, numar: String(r.numar).padStart(d.cifre ?? 1, "0"), emisa: r.emisa }, s: await scoate(r.stare) }; };
  /** Schimbă doar partea ANAF din stare, peste orice plată trecută între timp. Întoarce false dacă faza nu mai e cea așteptată. */
  async function muta(fid, din, faza, f, cand) {
    for (let i = 0; i < 6; i++) { const x = await doc(fid); if (!din.includes(x.r.anaf ?? "") || cand && !cand(x.s)) return false; const s = f(x.s); const w = await sql("UPDATE facturi SET anaf = ?, stare = ?, rev = rev + 1 WHERE id = ? AND rev = ? AND anaf IS ?", faza, await pune(s), fid, x.r.rev, x.r.anaf).run(); if (w.meta.changes) return true; }
    throw new Error("factura se schimbă prea des");
  }
  const cu = (x) => (s) => ({ ...s, anaf: { ...s.anaf, ...x } });
  const LIBER = ["", "detrimis", "nok"];
  /** ANAF a respins-o. Dacă omul a stornat-o deja, nici storno-ul ei nu mai are ce căuta acolo. */
  async function respinge(fid, din, f) { if (!await muta(fid, din, "nok", f)) return; const s = (await doc(fid)).s.stornata; if (s) await muta(s, LIBER, null, (y) => ({ ...y, faraAnaf: true, anaf: undefined }), (y) => !y.spv?.la); }
  /** om: a apăsat el butonul, deci află pe loc de ce nu se poate. Altfel motivul rămâne scris pe factură. */
  async function trimite(fid, om = false) {
    let x = await doc(fid); if (!laAnaf(x.r, x.d, x.s)) nu("Documentul acesta nu merge în e-Factura.", 409); if (x.s.spv?.la || !LIBER.includes(x.r.anaf ?? "")) return;
    const opreste = async (m) => { await muta(fid, LIBER, x.r.anaf === "nok" ? "nok" : null, cu({ eroare: m })); if (om) nu(m, 409); };
    // Storno-ul pleacă doar după factura lui: ANAF nu trebuie să primească un minus pentru ceva ce nu are.
    const deLa = x.r.tip === "storno" && x.r.cheie.startsWith("storno-") ? await doc(x.r.cheie.slice(7)).catch(() => null) : null;
    if (deLa && !deLa.s.spv?.la && deLa.r.anaf !== "ok") {
      if (deLa.r.anaf === "nok") { await muta(fid, LIBER, null, (s) => ({ ...s, faraAnaf: true, anaf: undefined })); return; }
      if (!deLa.r.anaf) return opreste("Factura stornată nu e la ANAF. Trimite-o întâi pe ea, apoi storno-ul.");
      await muta(fid, LIBER, "detrimis", cu({ eroare: "Pleacă după ce ANAF răspunde pentru factura stornată." })); return;
    }
    const l = lipsaXml(x.d); if (l) return opreste(l); const a = await acces(); if (a.cui !== x.d.furnizor.cui) return opreste("Factura are alt CUI decât cel conectat la SPV. Conectează din nou SPV, din Setările facturilor, sau încarc-o tu.");
    // O factură care a mai plecat o dată fără răspuns se caută încă o dată, chiar înainte să plece din nou.
    if (x.s.anaf?.cautaIntai) { const g = await gaseste(fid, x, a); if (typeof g === "object") return gasita(fid, g); if (g !== "lipsa") { await muta(fid, LIBER, "nesigur", cu({ cautata: acum(), curate: undefined, cautaIntai: undefined, eroare: "" })); if (om) nu("ANAF nu ne arată acum facturile trimise. Verificăm singuri dacă a ajuns deja, ca să nu plece de două ori.", 409); return; } }
    const xml = xmlFactura(x.d); let v; try { v = JSON.parse(await (await fetch(PUBLIC, { method: "POST", headers: { "Content-Type": "text/plain" }, body: xml, signal: AbortSignal.timeout(15_000) })).text()); } catch {}
    if (v?.stare === "nok") { await respinge(fid, LIBER, cu({ la: acum(), prima: undefined, cautaIntai: undefined, eroare: (v.Messages ?? []).map((m) => /textEroare=([^;]*)/.exec(m.message)?.[1] ?? m.message).join(" ").replace(/\s+/g, " ").slice(0, 600) })); return; }
    // De aici încolo factura e „pe drum”: nimeni altcineva nu o mai poate trimite.
    if (!await muta(fid, LIBER, "trimite", (s) => ({ ...s, anaf: { la: acum(), prima: s.anaf?.prima ?? acum(), n: 0, incercari: om ? 1 : (s.anaf?.incercari ?? 0) + 1 } }), (s) => !s.spv?.la)) return;
    let r, t; try { r = await cere(a.acces, `/prod/FCTEL/rest/${b2c(x.d) ? "uploadb2c" : "upload"}?standard=UBL&cif=${a.cui}`, { method: "POST", headers: { "Content-Type": "text/plain" }, body: xml }); t = await r.text(); } catch (e) { console.error("anaf trimitere", e?.name); await muta(fid, ["trimite"], "nesigur", cu({})); return; }
    const index = atribut(t, "index_incarcare"), executie = atribut(t, "ExecutionStatus");
    if (r.status === 200 && executie === "0" && /^\d{1,20}$/.test(index ?? "")) { await muta(fid, ["trimite"], "prelucrare", cu({ index, eroare: "" })); return; }
    if (r.status === 200 && executie === "1") { await respinge(fid, ["trimite"], cu({ prima: undefined, eroare: erori(t) || "ANAF nu a primit factura." })); return; }
    if ([400, 401, 403, 404, 413, 429].includes(r.status)) {
      console.error("anaf refuz", r.status); const plin = r.status === 429, drept = r.status === 401 || r.status === 403;
      // După cinci refuzuri la rând nu mai insistăm singuri; omul vede de ce și hotărăște.
      const gata = !plin && ((await doc(fid)).s.anaf?.incercari ?? 0) >= 5;
      await muta(fid, ["trimite"], gata ? null : "detrimis", (y) => cu({ prima: undefined, incercari: (y.anaf?.incercari ?? 1) - (plin ? 1 : 0), eroare: gata ? `ANAF nu primește factura${drept ? ": nu mai recunoaște legătura. Conectează din nou SPV" : ""}. Trimite-o din nou de aici sau încarc-o tu în SPV.` : plin ? "ANAF e aglomerat. Încercăm din nou singuri." : drept ? "ANAF nu recunoaște legătura. Încercăm din nou singuri." : "ANAF nu a primit factura. Încercăm din nou singuri." })(y));
      if (r.status === 401) try { await acces(true); } catch {} return;
    }
    // Un răspuns de neînțeles nu spune dacă factura a ajuns.
    console.error("anaf răspuns neclar", r.status); await muta(fid, ["trimite"], "nesigur", cu({}));
  }
  const arhiva = async (a, did) => { const r = await cere(a.acces, `/prod/FCTEL/rest/descarcare?id=${did}`), b = new Uint8Array(await r.arrayBuffer()); if (r.status !== 200 || b[0] !== 0x50 || b[1] !== 0x4b || b.length > 8_000_000) throw Object.assign(new Error("fără arhivă"), { definitiv: b.length > 8_000_000 || r.status === 200 && b.length < 5000 && /nu mai (poate|e)|60 de zile/i.test(new TextDecoder().decode(b)) }); return b; };
  const pastreaza = async (fid, b) => b.length < 1_500_000 && sql("INSERT INTO sigilii (factura, cont, date) VALUES (?, ?, ?) ON CONFLICT (factura) DO UPDATE SET date = excluded.date", fid, id, await cripteaza(env, id, b)).run();
  /** Ce s-a întâmplat cu o factură trimisă. ANAF permite 100 de întrebări pe zi pentru fiecare, deci rărim. */
  async function verifica(fid) {
    const x = await doc(fid), s = x.s.anaf ?? {}, t = acum(); if (x.r.anaf === "trimite" && t - (s.la ?? 0) > 120) { await muta(fid, ["trimite"], "nesigur", cu({})); return; }
    if (x.r.anaf === "nesigur") return cauta(fid, x); if (x.r.anaf !== "prelucrare" || t - (s.verificata ?? 0) < ((s.n ?? 0) < 10 ? 15 : 1200)) return;
    const a = await acces(); if (a.cui !== x.d.furnizor.cui) return; await muta(fid, ["prelucrare"], "prelucrare", (y) => cu({ verificata: t, n: (y.anaf?.n ?? 0) + 1 })(y));
    const r = await cere(a.acces, `/prod/FCTEL/rest/stareMesaj?id_incarcare=${s.index}`), c = await r.text(), stare = (atribut(c, "stare") ?? "").toLowerCase(), did = atribut(c, "id_descarcare"); if (r.status !== 200) return;
    if (stare === "ok") { if (!/^\d{1,20}$/.test(did ?? "")) return; await muta(fid, ["prelucrare"], "ok", (y) => ({ ...cu({ descarcare: did, eroare: "" })(y), spv: { la: t } })); try { await pastreaza(fid, await arhiva(a, did)); } catch (e) { console.error("sigiliu", e?.name); } }
    else if (stare === "nok" || stare.startsWith("xml cu erori")) { let e = ""; if (/^\d{1,20}$/.test(did ?? "")) try { e = erori(Object.values(await dezarhiveaza(await arhiva(a, did))).join("\n")); } catch {} await respinge(fid, ["prelucrare"], cu({ prima: undefined, eroare: e || erori(c) || "ANAF a respins factura, fără să spună de ce." })); }
  }
  /** Factura din arhivă e chiar a noastră? Se uită doar la antetul ei: un storno pomenește și el numărul și data facturii stornate. */
  const eAceeasi = (c, d) => { const h = c.replace(/<(\w+:)?BillingReference>[\s\S]*?<\/(\w+:)?BillingReference>/g, ""), v = (n) => simplu((new RegExp(`<(?:\\w+:)?${n}(?:\\s[^>]*)?>\\s*([^<]*?)\\s*<`).exec(h) ?? [])[1] ?? ""); return v("ID") === `${d.serie} ${d.numar}` && v("IssueDate") === d.emisa && Number(v("PayableAmount")) === d.total / 100 && h.includes(`>${d.furnizor.cui}<`); };
  /** Caută factura printre mesajele de la ANAF. „lipsa” doar dacă le-am citit pe toate; dacă ceva nu s-a putut citi, „neclar”. */
  async function gaseste(fid, x, a) {
    const s = x.s.anaf ?? {}, t = acum(), prima = s.prima ?? s.la ?? t, vazute = new Set(s.vazute ?? []), esec = { ...s.esec }; if (prima < t - 59 * ZI) return "neclar"; let neclar = false, luate = 0, gasit = null, pagini = 1;
    try {
      for (let p = 1; p <= pagini && !gasit && luate < 10; p++) {
        if (p > 5) { neclar = true; break; }
        const j = await mesaje(a, prima - 300, t - 90, "T", p); if (!j || j.eroare) return "neclar"; pagini = j.pagini;
        for (const m of j.lista) {
          const i = String(m.id); if (!/^\d{1,20}$/.test(i) || vazute.has(i)) continue; const e0 = esec[i]; if (e0 && (e0.n >= 99 || e0.n >= 3 && t - e0.la < 6 * 3600)) { neclar = true; continue; } if (luate >= 10) { neclar = true; break; } luate++;
          try { const b = await arhiva(a, i), e = await dezarhiveaza(b); vazute.add(i); delete esec[i]; if (Object.entries(e).some(([n, c]) => !/^semnatura/i.test(n) && eAceeasi(c, x.d))) { gasit = { id: i, index: String(m.id_solicitare ?? ""), b }; break; } }
          // Un mesaj care nu se deschide nu ține pe loc căutarea, dar nici nu ne lasă să spunem că factura lipsește. Se reia mai rar.
          catch (er) { neclar = true; esec[i] = { n: er?.definitiv ? 99 : (e0?.n ?? 0) + 1, la: t }; }
        }
      }
    } catch { neclar = true; }
    if (gasit) return gasit; await muta(fid, [x.r.anaf ?? ""], x.r.anaf, cu({ vazute: [...vazute].slice(-400), esec })); return neclar ? "neclar" : "lipsa";
  }
  async function gasita(fid, g) { await muta(fid, ["nesigur", "detrimis", "nok", ""], "ok", (y) => ({ ...cu({ index: g.index, descarcare: g.id, eroare: "", vazute: undefined, esec: undefined, cautaIntai: undefined })(y), spv: { la: acum() } })); await pastreaza(fid, g.b); }
  /** Nu știm dacă factura a ajuns. O căutăm o zi întreagă; abia dacă sigur nu e acolo pleacă din nou. */
  async function cauta(fid, x) {
    const s = x.s.anaf ?? {}, t = acum(), vechi = t - (s.la ?? 0); if (vechi < LAG || t - (s.cautata ?? 0) < (vechi > 3 * 3600 ? 3 * 3600 : LAG)) return; const a = await acces(); if (a.cui !== x.d.furnizor.cui) return;
    await muta(fid, ["nesigur"], "nesigur", cu({ cautata: t })); const g = await gaseste(fid, x, a); if (typeof g === "object") return gasita(fid, g); if (g !== "lipsa") return; const curate = (s.curate ?? 0) + 1;
    if (curate >= 3 && vechi > SIGUR) await muta(fid, ["nesigur"], "detrimis", cu({ curate: undefined, cautaIntai: true, eroare: "Nu a ajuns la ANAF din prima. Încercăm din nou singuri." })); else await muta(fid, ["nesigur"], "nesigur", cu({ curate }));
  }
  /** Factura cu sigiliul ANAF. Dacă nu s-a putut lua la timp, se ia acum. */
  async function sigiliu(fid, inainte) {
    const r = await sql("SELECT date FROM sigilii WHERE factura = ? AND cont = ?", fid, id).first(); if (r) return decripteaza(env, id, r.date);
    const x = await doc(fid), did = x.s.anaf?.descarcare; if (x.r.anaf !== "ok" || !did) return null; await inainte?.(); const a = await acces(); if (a.cui !== x.d.furnizor.cui) return null; const b = await arhiva(a, did); await pastreaza(fid, b); return b;
  }
  /** Mesajele dintr-un interval, câte o pagină; null dacă ANAF nu răspunde. filtru: T trimise, P primite. */
  async function mesaje(a, de, pana, filtru, pagina) { const r = await cere(a.acces, `/prod/FCTEL/rest/listaMesajePaginatieFactura?startTime=${de * 1000}&endTime=${pana * 1000}&cif=${a.cui}&pagina=${pagina}&filtru=${filtru}`); let j; try { j = r.status === 200 ? JSON.parse(await r.text()) : null; } catch {} return !j ? null : j.eroare && !/nu exista mesaje/i.test(j.eroare) ? { eroare: String(j.eroare).slice(0, 200), lista: [], pagini: 0 } : { lista: j.mesaje ?? [], pagini: Number(j.numar_total_pagini) || 1 }; }
  /** O factură de probă pe serverul de test al ANAF. Nu ajunge la nimeni și nu are valoare. */
  async function proba(emitent) {
    const a = await acces(), x = xmlFactura(documentProba(emitent));
    const r = await cere(a.acces, `/test/FCTEL/rest/upload?standard=UBL&cif=${a.cui}`, { method: "POST", headers: { "Content-Type": "text/plain" }, body: x }), t = await r.text(), i = atribut(t, "index_incarcare"); if (r.status !== 200 || !i) nu(`Serverul de test ANAF a răspuns ${r.status}. ${erori(t)}`.trim(), 502);
    for (let n = 0; n < 8; n++) { await new Promise((g) => setTimeout(g, k.pauza ?? 2500)); const y = await (await cere(a.acces, `/test/FCTEL/rest/stareMesaj?id_incarcare=${encodeURIComponent(i)}`)).text(), s = atribut(y, "stare"); if (s === "ok") return "ANAF a primit și a validat factura de probă. Legătura merge."; if (s === "nok") { let e = ""; try { const z = await cere(a.acces, `/test/FCTEL/rest/descarcare?id=${atribut(y, "id_descarcare")}`); e = erori(Object.values(await dezarhiveaza(new Uint8Array(await z.arrayBuffer()))).join("\n")); } catch {} return `ANAF a primit factura de probă, dar a respins-o. ${e}`.trim(); } }
    return `ANAF a primit factura de probă (index ${i}), dar încă o prelucrează. Legătura merge.`;
  }
  return { leaga, gata, dezleaga, vedere, acces, trimite, verifica, proba, sigiliu, mesaje, arhiva };
}

/**
 * Din cinci în cinci minute: prelungește legăturile, trimite ce a rămas și află răspunsurile. Puține odată, ca să încapă în
 * limitele serverului (50 de cereri), și cel mult două facturi de cont, ca nimeni să nu țină coada pe loc.
 */
export async function anafDes(env, k) {
  if (!env.ANAF_CLIENT || !env.ANAF_SECRET) return; const t = k.acum(), admin = (env.ADMIN ?? "-").trim().toLowerCase(), doar = env.ANAF_PORNIT ? null : admin;
  // Cine nu mai are abonament de o lună nu mai ține la noi o cheie proaspătă; se prelungește singură dacă revine.
  for (const r of (await env.DB.prepare("SELECT a.cont FROM anaf a JOIN conturi c ON c.id = a.cont WHERE a.stare = 'bun' AND a.expira < ?1 AND a.lacat < ?2 AND (?3 IS NULL OR c.email = ?3) AND (c.email = ?4 OR MAX(c.platit_pana, c.proba_pana, c.apple_pana) > ?5) ORDER BY a.lacat, a.expira LIMIT 2").bind(t + PRELUNGIRE, t, doar, admin, t - 30 * ZI).all()).results) try { await anaf(env, r.cont, k).acces(); } catch (e) { console.error("anaf prelungire", e?.cod ?? e?.name); }
  const l = (await env.DB.prepare("WITH q AS (SELECT f.id, f.cont, f.anaf, f.serie, f.numar, c.email, ROW_NUMBER() OVER (PARTITION BY f.cont ORDER BY RANDOM()) AS n FROM facturi f JOIN anaf a ON a.cont = f.cont AND a.stare = 'bun' JOIN conturi c ON c.id = f.cont WHERE f.anaf IN ('detrimis', 'trimite', 'prelucrare', 'nesigur') AND (?1 IS NULL OR c.email = ?1)) SELECT * FROM q WHERE n <= 2 ORDER BY anaf = 'nesigur' AND ABS(RANDOM() % 4) > 0, RANDOM() LIMIT 3").bind(doar).all()).results;
  for (const f of l) try {
    const a = anaf(env, f.cont, k); if (f.anaf === "detrimis") await a.trimite(f.id); else await a.verifica(f.id);
    const n = await env.DB.prepare("SELECT anaf, rev FROM facturi WHERE id = ?").bind(f.id).first(); if (n?.anaf === "nok") await k.anunta(env, f.email, `anaf:${f.id}:${n.rev}`, EMAILURI.respinsa(`${f.serie} ${f.numar}`));
  } catch (e) { console.error("anaf din timp", e?.cod ?? e?.name); }
}
/** Din oră în oră: un sigiliu care nu s-a putut lua când a venit răspunsul. ANAF îl ține 60 de zile. */
export async function anafSigilii(env, k) {
  if (!env.ANAF_CLIENT || !env.ANAF_SECRET) return; const zi = new Date((k.acum() - 55 * ZI) * 1000).toISOString().slice(0, 10);
  const f = await env.DB.prepare("SELECT f.id, f.cont FROM facturi f JOIN anaf a ON a.cont = f.cont AND a.stare = 'bun' WHERE f.anaf = 'ok' AND f.emisa > ? AND NOT EXISTS (SELECT 1 FROM sigilii s WHERE s.factura = f.id) ORDER BY RANDOM() LIMIT 1").bind(zi).first();
  if (f) try { await anaf(env, f.cont, k).sigiliu(f.id); } catch (e) { console.error("sigiliu", e?.cod ?? e?.name); }
}
