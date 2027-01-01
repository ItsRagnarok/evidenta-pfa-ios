// Facturarea: setări, serii, clienți, produse, stoc și documente emise.
// Sumele sunt în bani, cantitățile în miimi, mereu numere întregi. Un document emis nu se mai schimbă și nu se șterge: se stornează.
import { codJudet, clientDin, cuiValid, intreabaAnaf, JUDETE, seamana } from "./firma.js";
import { lipsaXml, sector, xmlFactura } from "./efactura.js";
import { CULORI, MODELE, pdfFactura, suma, data as zi2, TITLURI } from "./modele.js";
import { adresaDirecta, anaf, citesteRaspuns, direct, disponibil, documentProba, IN_DRUM, laAnaf, manual, mergeLaAnaf } from "./anaf.js";
import { pdfPrimita, primite } from "./primite.js";
import { marimeJpeg } from "./pdf.js";
import { sePoate, trimite } from "./emailuri.js";

const TEMEI = "Neplătitor de TVA, scutit conform art. 310 din Codul fiscal.";
const TIPURI = ["factura", "proforma", "chitanta"], MONEDE = ["RON", "EUR", "USD"], ZI = 86400;
export const TABELE = ["primite", "sigilii", "anaf_stari", "anaf", "miscari", "facturi", "fise", "serii", "sigle", "facturare"];
const azi = () => new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Bucharest" }).format(new Date());
const plus = (z, n) => new Date(Date.parse(`${z}T12:00:00Z`) + n * ZI * 1000).toISOString().slice(0, 10);
const eZi = (z) => typeof z === "string" && /^20\d\d-\d\d-\d\d$/.test(z) && !isNaN(Date.parse(`${z}T12:00:00Z`)) && plus(z, 0) === z;
const curat = (s, max) => String(s ?? "").replace(/[\u0000-\u0009\u000b-\u001f\u007f\u2028\u2029]/g, " ").normalize("NFC").replace(/[ \t]+/g, " ").trim().slice(0, max);
const rand = (s, max) => curat(s, max * 2).replace(/\s*\n\s*/g, " ").slice(0, max);
const intreg = (x, min, max) => Number.isSafeInteger(x) && x >= min && x <= max;
const emailBun = (e) => e.length <= 254 && /^[^\s@<>"',;]+@[^\s@<>"',;]+\.[^\s@<>"',;.]{2,}$/.test(e);
export const numarText = (s) => String(s.numar).padStart(s.cifre ?? 1, "0");
/** cantitate × preț, rotunjit la ban. BigInt, ca să nu se piardă nimic la sume mari. */
export const valoare = (cant, pret) => { const p = BigInt(cant) * BigInt(pret), a = p < 0n ? -p : p, r = Number((a + 500n) / 1000n); return p < 0n && r ? -r : r; };

export async function facturare(cerere, env, u, c, k) {
  const { Eroare, corp, octeti, acum, sha, hmac, cripteaza, decripteaza, limiteaza, areAcces, platitor, json } = k, DB = env.DB, m = cerere.method, id = c.id;
  const nu = (mesaj, cod = 400, extra) => { throw new Eroare(cod, mesaj, extra); };
  const pune = (x) => cripteaza(env, id, new TextEncoder().encode(JSON.stringify(x))), scoate = async (b) => JSON.parse(new TextDecoder().decode(await decripteaza(env, id, b)));
  const amprenta = (s) => hmac(env.CHEIE_DATE, `fisa:${id}:${s}`), sql = (s, ...v) => DB.prepare(s).bind(...v);
  const p = u.pathname.split("/").slice(1), ruta = `${m} /${p.join("/")}`;
  // Dezlegarea de ANAF merge oricând, și fără abonament: cheile sunt ale omului.
  if (m !== "GET" && ruta !== "DELETE /spv" && !areAcces(env, c)) nu("Contul este închis până la plată. Datele tale rămân în cont.", 402);

  // ---- setări, serii, siglă
  const setari = async () => { const r = await sql("SELECT date, sigla FROM facturare WHERE cont = ?", id).first(); return { emitent: {}, model: "clasic", culoare: CULORI[0], mentiuni: "", scadentaZile: 10, stoc: false, um: "buc", trimiteSPV: true, ...(r ? await scoate(r.date) : {}), gata: !!r, sigla: r?.sigla ?? null }; };
  const serii = async () => (await sql("SELECT serie, tip, urmator, cifre, implicita, inchisa FROM serii WHERE cont = ? ORDER BY implicita DESC, serie", id).all()).results.map((s) => ({ ...s, implicita: !!s.implicita, inchisa: !!s.inchisa, text: `${s.serie} ${String(s.urmator).padStart(s.cifre, "0")}` }));
  const sigla = async (s) => { if (!s) return null; const r = await sql("SELECT date FROM sigle WHERE cont = ? AND id = ?", id, s).first(); return r ? decripteaza(env, id, r.date) : null; };
  const parte = (x, emitent) => {
    const r = { [emitent ? "denumire" : "nume"]: rand(emitent ? x.denumire : x.nume, 150), cui: rand(x.cui, 20).toUpperCase().replace(/\s/g, ""), regCom: rand(x.regCom, 40), adresa: rand(x.adresa, 150), oras: rand(x.oras, 50), judet: codJudet(x.judet ?? "") || rand(x.judet, 40), tara: /^[A-Z]{2}$/.test(x.tara ?? "") ? x.tara : "RO", email: rand(x.email, 254), telefon: rand(x.telefon, 30) };
    if (emitent) { r.iban = rand(x.iban, 40).toUpperCase(); r.banca = rand(x.banca, 60); }
    if (r.email && !emailBun(r.email)) nu("Adresa de email nu este corectă."); return r;
  };
  const spv = anaf(env, id, k), admin = k.esteAdmin(env, c);
  const vedere = async () => ({ ...await setari(), anaf: await spv.vedere(admin), serii: await serii(), modele: MODELE, culori: CULORI, judete: JUDETE, trimite: sePoate(env), azi: azi(), oblioAdus: !!await sql("SELECT 1 FROM fise WHERE cont = ? AND fel = 'semn' AND amprenta = 'oblio'", id).first() });
  if (ruta === "GET /facturare") return json(await vedere());
  if (ruta === "PUT /facturare") {
    const x = await corp(cerere), e = parte(x.emitent ?? {}, true); if (!e.denumire) nu("Scrie numele tău de pe factură."); e.cui = e.cui.replace(/^RO/, ""); if (!cuiValid(e.cui)) nu("CUI-ul tău nu este corect. Verifică cifrele."); if (!e.adresa || !e.oras || !e.judet) nu("Scrie adresa ta: strada, localitatea și județul."); if (e.judet === "B" && !sector(e)) nu("Scrie sectorul tău la localitate. De exemplu: Sector 3.");
    if (e.iban && !ibanBun(e.iban)) nu("IBAN-ul nu este corect. Verifică literele și cifrele.");
    const s = { emitent: e, model: MODELE.some((y) => y.cheie === x.model) ? x.model : "clasic", culoare: /^#[0-9a-f]{6}$/i.test(x.culoare ?? "") ? x.culoare.toLowerCase() : CULORI[0], mentiuni: curat(x.mentiuni, 500), scadentaZile: intreg(x.scadentaZile, 0, 365) ? x.scadentaZile : 10, stoc: x.stoc === true, um: rand(x.um, 10) || "buc", trimiteSPV: typeof x.trimiteSPV === "boolean" ? x.trimiteSPV : (await setari()).trimiteSPV };
    await sql("INSERT INTO facturare (cont, date) VALUES (?1, ?2) ON CONFLICT (cont) DO UPDATE SET date = ?2", id, await pune(s)).run(); return json(await vedere());
  }
  if (ruta === "PUT /facturare/sigla") {
    const b = new Uint8Array(await octeti(cerere, 150_000)), d = marimeJpeg(b); if (!d || d.l > 4000 || d.h > 4000) nu("Sigla trebuie să fie o poză JPEG.", 415); if (!(await setari()).gata) nu("Completează întâi datele tale.", 409);
    // Siglele vechi rămân, fiindcă sunt pe facturi deja emise. De aceea au un număr maxim.
    const s = (await sha(b)).slice(0, 32); await limiteaza(env, `sigla:${id}`, 20, ZI); if (((await sql("SELECT COUNT(*) AS n FROM sigle WHERE cont = ? AND id <> ?", id, s).first())?.n ?? 0) >= 30) nu("Ai schimbat sigla de prea multe ori. Scrie-ne și te ajutăm.", 409);
     await DB.batch([sql("INSERT INTO sigle (cont, id, date) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", id, s, await cripteaza(env, id, b)), sql("UPDATE facturare SET sigla = ? WHERE cont = ?", s, id)]); return json({ sigla: s });
  }
  if (ruta === "GET /facturare/sigla") { const b = await sigla((await setari()).sigla); if (!b) nu("Nu ai siglă.", 404); return new Response(b, { headers: { "Content-Type": "image/jpeg", "Cache-Control": "no-store" } }); }
  if (ruta === "DELETE /facturare/sigla") { await sql("UPDATE facturare SET sigla = NULL WHERE cont = ?", id).run(); return json({ sigla: null }); }
  if (ruta === "PUT /facturare/serie") {
    const x = await corp(cerere), serie = rand(x.serie, 12).toUpperCase(), tip = x.tip; if (!TIPURI.includes(tip)) nu("Cerere greșită."); if (!/^[A-Z0-9][A-Z0-9-]{0,9}$/.test(serie)) nu("Seria are litere, cifre sau liniuță, cel mult 10.");
    const v = await sql("SELECT tip, urmator, cifre FROM serii WHERE cont = ? AND serie = ?", id, serie).first(), urmator = x.urmator ?? v?.urmator ?? 1, cifre = x.cifre ?? v?.cifre ?? 4; if (!intreg(urmator, 1, 9_999_999) || !intreg(cifre, 1, 7)) nu("Numărul de pornire nu este corect.");
    if (v && v.tip !== tip) nu(`Seria ${serie} este folosită deja la ${v.tip === "factura" ? "facturi" : v.tip === "proforma" ? "proforme" : "chitanțe"}.`, 409);
    const max = (await sql("SELECT MAX(numar) AS n FROM facturi WHERE cont = ? AND serie = ?", id, serie).first())?.n ?? 0; if (urmator <= max) nu(`Numărul ${max} este deja folosit. Pornește de la ${max + 1}.`, 409);
    const inchisa = x.inchisa === true, prima = !(await sql("SELECT 1 FROM serii WHERE cont = ? AND tip = ? AND implicita = 1 AND serie <> ?", id, tip, serie).first()), imp = !inchisa && (x.implicita === true || prima);
    await DB.batch([...(imp ? [sql("UPDATE serii SET implicita = 0 WHERE cont = ? AND tip = ?", id, tip)] : []), sql("INSERT INTO serii (cont, serie, tip, urmator, cifre, implicita, inchisa) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7) ON CONFLICT (cont, serie) DO UPDATE SET urmator = ?4, cifre = ?5, implicita = ?6, inchisa = ?7", id, serie, tip, urmator, cifre, imp ? 1 : 0, inchisa ? 1 : 0)]);
    return json({ serii: await serii() });
  }

  // ---- clienți și produse
  const cheieFisa = (fel, x) => fel === "client" ? (x.cui ? `cui:${x.cui.replace(/^RO/, "")}` : `nume:${x.nume.toLowerCase()}|${x.oras.toLowerCase()}`) : `nume:${x.nume.toLowerCase()}`;
  const produs = (x) => { const r = { nume: rand(x.nume, 200), um: rand(x.um, 10) || "buc", pret: x.pret ?? 0, cod: rand(x.cod, 40), stoc: x.stoc === true }; if (!r.nume) nu("Scrie numele produsului."); if (!intreg(r.pret, 0, 1e11)) nu("Prețul nu este corect."); return r; };
  const client = (x) => { const r = parte(x); if (!r.nume) nu("Scrie numele clientului."); if (r.cui && r.tara === "RO" && !/^\d{13}$/.test(r.cui) && !cuiValid(r.cui.replace(/^RO/, ""))) nu("CUI-ul clientului nu este corect. Verifică cifrele."); return r; };
  const punFisa = async (fel, x, fid) => { const a = await amprenta(cheieFisa(fel, x)), d = await pune(x), n = crypto.randomUUID(); return fid ? sql("UPDATE fise SET amprenta = ?, date = ?, stearsa = 0 WHERE cont = ? AND id = ? AND fel = ? RETURNING id", a, d, id, fid, fel) : sql("INSERT INTO fise (id, cont, fel, amprenta, date) VALUES (?1, ?2, ?3, ?4, ?5) ON CONFLICT (cont, fel, amprenta) DO UPDATE SET date = ?5, stearsa = 0 RETURNING id", n, id, fel, a, d); };
  /** Doar dacă nu există deja: ce a corectat omul aici nu se rescrie. Un produs scos revine numai la cererea lui. */
  const punNoua = async (fel, x, odata) => sql(`INSERT INTO fise (id, cont, fel, amprenta, date) VALUES (?, ?, ?, ?, ?) ON CONFLICT (cont, fel, amprenta) DO ${odata ? "NOTHING" : "UPDATE SET stearsa = 0 WHERE stearsa = 1"} RETURNING id`, crypto.randomUUID(), id, fel, await amprenta(cheieFisa(fel, x)), await pune(x));
  /** Datele corectate pe factură se scriu peste clientul ales, nu ca un client nou cu același nume. */
  const corecteaza = async (fid, dinProforma, c) => {
    const r = fid ? await sql("SELECT id, date FROM fise WHERE cont = ? AND id = ? AND fel = 'client' AND stearsa = 0", id, String(fid)).first() : dinProforma ? await sql("SELECT id, date FROM fise WHERE cont = ? AND amprenta = ? AND fel = 'client' AND stearsa = 0", id, await amprenta(cheieFisa("client", dinProforma))).first() : null;
    if (!r || (await scoate(r.date)).nume !== c.nume) return false; try { return !!await (await punFisa("client", c, r.id)).first(); } catch (e) { if (/UNIQUE/.test(e?.message)) return false; throw e; }
  };
  const stocuri = async () => Object.fromEntries((await sql("SELECT produs, SUM(cant) AS n FROM miscari WHERE cont = ? GROUP BY produs", id).all()).results.map((r) => [r.produs, r.n]));
  const fise = async (fel) => { const l = (await sql("SELECT id, date FROM fise WHERE cont = ? AND fel = ? AND stearsa = 0 LIMIT 3000", id, fel).all()).results, s = fel === "produs" ? await stocuri() : null; return (await Promise.all(l.map(async (r) => ({ id: r.id, ...await scoate(r.date), ...(s ? { cantitate: s[r.id] ?? 0 } : {}) })))).sort((a, b) => a.nume.localeCompare(b.nume, "ro")); };
  if (ruta === "GET /facturare/clienti") return json({ clienti: await fise("client") });
  if (ruta === "GET /facturare/produse") return json({ produse: await fise("produs") });
  if (ruta === "POST /facturare/cauta") { await limiteaza(env, `firma:${id}`, 60, 3600); return json(clientDin(await intreabaAnaf((await corp(cerere)).cui, azi(), Eroare))); }
  if (ruta === "PUT /facturare/client" || ruta === "PUT /facturare/produs") {
    const x = await corp(cerere), fel = p[1], d = (fel === "client" ? client : produs)(x); let r; try { r = await (await punFisa(fel, d, x.id)).first(); } catch (e) { if (/UNIQUE/.test(e?.message)) nu(fel === "client" ? "Ai deja un client cu datele acestea." : "Ai deja un produs cu numele acesta.", 409); throw e; }
    if (!r) nu("Nu mai există.", 404); return json({ id: r.id, ...d });
  }
  if (m === "DELETE" && p[0] === "facturare" && ["client", "produs"].includes(p[1]) && p[2]) {
    // Clientul șters dispare de tot: facturile au deja copia lui. Produsul rămâne ascuns, fiindcă stocul se leagă de el.
    await sql(p[1] === "client" ? "DELETE FROM fise WHERE cont = ? AND id = ? AND fel = ?" : "UPDATE fise SET stearsa = 1 WHERE cont = ? AND id = ? AND fel = ?", id, p[2], p[1]).run(); return json({ ok: true }); }
  if (ruta === "POST /facturare/import") {
    await limiteaza(env, `import:${id}`, 40, 3600); if (((await sql("SELECT COUNT(*) AS n FROM fise WHERE cont = ?", id).first())?.n ?? 0) > 10_000) nu("Ai deja prea mulți clienți și produse pentru un import.", 409);
    const x = await corp(cerere, 900_000), b = []; let sarite = 0; for (const [fel, l, f] of [["client", x.clienti, client], ["produs", x.produse, produs]]) for (const y of Array.isArray(l) ? l.slice(0, 1000) : []) { let d; try { d = f({ ...y, ...(emailBun(rand(y.email, 254)) ? {} : { email: "" }) }); } catch { sarite++; continue; } b.push([fel, x.noi === true ? await punNoua(fel, d, x.odata === true) : await punFisa(fel, d)]); }
    const n = { client: 0, produs: 0 }; for (let i = 0; i < b.length; i += 50) { const g = b.slice(i, i + 50); (await DB.batch(g.map((y) => y[1]))).forEach((r, k) => { n[g[k][0]] += r.results.length; }); }
    // Semnul că nomenclatorul din Oblio a venit: nu se mai aduce singur, nici de pe alt dispozitiv, ca ce a șters omul să nu apară la loc.
    if (x.oblio === true) await sql("INSERT INTO fise (id, cont, fel, amprenta, date) VALUES (?, ?, 'semn', 'oblio', ?) ON CONFLICT (cont, fel, amprenta) DO NOTHING", crypto.randomUUID(), id, await pune({})).run();
    return json({ aduse: n.client + n.produs, clienti: n.client, produse: n.produs, sarite });
  }

  // ---- stoc
  if (ruta === "POST /facturare/miscare") {
    const x = await corp(cerere), f = await sql("SELECT date FROM fise WHERE cont = ? AND id = ? AND fel = 'produs'", id, String(x.produs)).first(); if (!f) nu("Produsul nu mai există.", 404); if (!intreg(x.cant, -1e12, 1e12) || !x.cant) nu("Cantitatea nu este corectă."); if (!eZi(x.zi) || x.zi > azi()) nu("Data nu este corectă."); if (x.pret != null && !intreg(x.pret, 0, 1e11)) nu("Prețul nu este corect.");
    const d = await scoate(f.date), mid = /^[\w-]{8,60}$/.test(x.cheie ?? "") ? (await amprenta(`miscare:${x.cheie}`)).slice(0, 32) : crypto.randomUUID(); await DB.batch([sql("INSERT INTO miscari (id, cont, produs, zi, cant, la, date) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING", mid, id, x.produs, x.zi, x.cant, acum(), await pune({ pret: x.pret ?? null, nota: rand(x.nota, 120) })), ...(d.stoc ? [] : [sql("UPDATE fise SET date = ? WHERE cont = ? AND id = ?", await pune({ ...d, stoc: true }), id, x.produs)])]);
    return json({ cantitate: (await stocuri())[x.produs] ?? 0 });
  }
  if (m === "GET" && p[0] === "facturare" && p[1] === "miscari" && p[2]) { const l = (await sql("SELECT m.id, m.zi, m.cant, m.date, f.serie, f.numar, f.id AS factura FROM miscari m LEFT JOIN facturi f ON f.id = m.factura WHERE m.cont = ? AND m.produs = ? ORDER BY m.zi DESC, m.la DESC LIMIT 300", id, p[2]).all()).results; return json({ miscari: await Promise.all(l.map(async (r) => ({ id: r.id, zi: r.zi, cant: r.cant, ...await scoate(r.date), ...(r.factura ? { factura: r.factura, document: `${r.serie} ${r.numar}` } : {}) }))) }); }

  // ---- legătura cu ANAF
  if (p[0] === "spv") {
    if (ruta === "DELETE /spv") { await spv.dezleaga(); return json(await vedere()); }
    if (!disponibil(env, admin)) nu("Legătura cu SPV nu este pornită încă.", 503); const set = await setari();
    if (ruta === "POST /spv/leaga") { if (!set.gata) nu("Completează întâi datele tale de pe factură.", 409, { cereDate: true }); await limiteaza(env, `spv:${id}`, 20, 3600); const v = admin ? Number((await cerere.json().catch(() => null))?.varianta) : 0, l = await spv.leaga(u.origin, [1, 2, 3, 4].includes(v) ? v : 0); return json(v ? l : { adresa: l.adresa }); }
    if (ruta === "POST /spv/gata") { if (!set.gata) nu("Completează întâi datele tale de pe factură.", 409, { cereDate: true }); await spv.gata(await corp(cerere), u.origin, set.emitent.cui); return json(await vedere()); }
    if (ruta === "POST /spv/proba-directa" && admin) { if (!set.gata) nu("Completează întâi datele tale de pe factură.", 409, { cereDate: true }); const d = documentProba(set.emitent); return json({ adresa: adresaDirecta(d, true), xml: xmlFactura(d) }); }
    if (ruta === "POST /spv/proba" && admin) { await limiteaza(env, `spvproba:${id}`, 20, 3600); return json({ mesaj: await spv.proba(set.emitent) }); }
    nu("Adresa nu există.", 404);
  }

  // ---- facturile primite de la furnizori
  if (p[0] === "primite") {
    const pr = primite(env, id, k, spv); if (ruta === "GET /primite") return json(await pr.lista(u.searchParams.get("dupa")));
    if (ruta === "POST /primite") { if (!disponibil(env, admin)) nu("Legătura cu SPV nu este pornită încă.", 503); await limiteaza(env, `primite:${id}`, 12, 3600); const r = await pr.adu(8, true); return json({ ...r, ...await pr.lista() }); }
    if (m === "GET" && p[1] && !p[2]) { const x = await pr.una(p[1]); return json({ ...pr.vedere(x), linii: x.d.linii }); }
    if (m === "POST" && p[1] && !p[2]) { const x = await pr.marcheaza(p[1], (await corp(cerere)).stare); return json({ ...pr.vedere(x), linii: x.d.linii }); }
    const fisier = (b, tip, nume) => new Response(b, { headers: { "Content-Type": tip, "Cache-Control": "no-store", "Content-Disposition": `attachment; filename="${nume.normalize("NFD").replace(/[^\w.-]+/g, "-")}"` } });
    if (m === "GET" && p[2] === "pdf") { const x = await pr.una(p[1]); return fisier(pdfPrimita(x.d), "application/pdf", `Primita-${x.d.numar}.pdf`); }
    if (m === "GET" && p[2] === "arhiva") { const { x, b } = await pr.arhiva(p[1]); return fisier(b, "application/zip", `Primita-${x.d.numar}-ANAF.zip`); }
    nu("Adresa nu există.", 404);
  }

  // ---- documente
  let L = null; const legatura = async () => (L = await spv.vedere(admin)); if (p[0] === "facturi") await legatura();
  const incasat = (s) => s.incasari.reduce((t, i) => t + i.suma, 0);
  const deschide = async (r) => { const d = await scoate(r.date), s = await scoate(r.stare); return { r, d: { ...d, tip: r.tip, serie: r.serie, numar: numarText({ numar: r.numar, cifre: d.cifre }), emisa: r.emisa }, s }; };
  const doc = async (x) => { const r = /^[\w-]{10,60}$/.test(x ?? "") ? await sql("SELECT * FROM facturi WHERE cont = ? AND id = ?", id, x).first() : null; if (!r) nu("Documentul nu există.", 404); return deschide(r); };
  const rezumat = ({ r, d, s }) => { const rest = r.tip === "factura" && !s.stornata ? d.total - incasat(s) : 0; return { id: r.id, tip: r.tip, serie: r.serie, numar: d.numar, document: `${r.serie} ${d.numar}`, emisa: r.emisa, scadenta: d.scadenta ?? null, client: d.client.nume, cui: d.client.cui ?? "", total: d.total, moneda: d.moneda, rest, stare: r.tip === "proforma" ? (s.facturata ? "facturata" : "oferta") : r.tip !== "factura" ? "emisa" : s.stornata ? "stornata" : rest <= 0 ? "platita" : rest < d.total ? "partial" : d.scadenta && d.scadenta < azi() ? "intarziata" : "neplatita", trimisa: s.trimisa ?? null, direct: s.direct ?? null, ...pentruAnaf(r, d, s) }; };
  /** Unde e factura pe drumul spre e-Factura. anafManual: omul poate bifa singur, fiindcă noi nu mai avem de unde afla. */
  const pentruAnaf = (r, d, s) => {
    if (!laAnaf(r, d, s)) return { spv: null, anaf: null, anafEroare: null, anafManual: false }; const drum = IN_DRUM.includes(r.anaf), rupt = (drum || r.anaf === "detrimis") && !L.legat;
    return { spv: !!s.spv, anaf: rupt && !drum ? null : r.anaf ?? null, anafEroare: s.spv ? null : rupt ? (L.expirat ? "Legătura cu SPV a expirat. Conectează-te din nou, din Setările facturilor." : "SPV nu mai e conectat. Conectează-l din nou, din Setările facturilor.") : !drum && s.anaf?.eroare || null, anafManual: manual(r, s, L.legat, acum()) };
  };
  /** Pleacă singură la ANAF? Semnul se scrie odată cu factura, deci nu se pierde dacă se întrerupe ceva imediat după emitere. */
  const doreste = (tip, d, set) => mergeLaAnaf(tip, d) && set.trimiteSPV && disponibil(env, admin), singura = (tip, d, set) => doreste(tip, d, set) && L.legat;
  /** Încearcă pe loc. Dacă nu merge acum, o ia trimiterea din cinci în cinci minute. */
  const pleaca = async (x) => { if (x.r.anaf !== "detrimis") return x; try { await spv.trimite(x.r.id); } catch (e) { console.error("anaf la emitere", e?.cod ?? e?.name); } return doc(x.r.id); };
  /** Ora României, scrisă ca în răspunsurile ANAF: anul, luna, ziua, ora și minutul. */
  const oraAnaf = (t) => new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Bucharest", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit" }).format(new Date(t * 1000)).replace(/\D/g, "");
  const intreg2 = (x) => ({ ...rezumat(x), continut: x.d, incasari: x.s.incasari, stornata: x.s.stornata ?? null, facturata: x.s.facturata ?? null, lipsaXml: ["factura", "storno"].includes(x.r.tip) ? lipsaXml(x.d) : null });
  const scrieStare = async (x, s, inainte = [], faza) => { const r = await DB.batch([...inainte, sql(`UPDATE facturi SET stare = ?, rev = rev + 1, deschisa = ?${faza === undefined ? "" : faza ? `, anaf = '${faza}'` : ", anaf = NULL"} WHERE cont = ? AND id = ? AND rev = ?`, await pune(s), x.r.tip === "factura" && !s.stornata && incasat(s) < x.d.total ? 1 : 0, id, x.r.id, x.r.rev)]); if (!r.at(-1).meta.changes) nu("Documentul s-a schimbat pe alt telefon. Încearcă din nou.", 409); };
  const stil = async (d) => ({ model: d.stil?.model, culoare: d.stil?.culoare, logo: await sigla(d.stil?.sigla) });
  const pdf = async (d) => new Response(pdfFactura({ ...d, client: { ...d.client, judet: JUDETE[d.client.judet] ?? d.client.judet, tara: d.client.tara === "RO" ? "" : d.client.tara }, furnizor: { ...d.furnizor, judet: JUDETE[d.furnizor.judet] ?? d.furnizor.judet, tara: "" } }, await stil(d)), { headers: { "Content-Type": "application/pdf", "Cache-Control": "no-store", "Content-Disposition": `inline; filename="${TITLURI[d.tip].normalize("NFD").replace(/[^\x20-\x7e]/g, "").replace(/ /g, "-")}-${d.serie}-${d.numar}.pdf"` } });

  /** Verifică și socotește un document înainte de emitere. */
  const pregateste = async (x, set, ciorna) => {
    const tip = x.tip === "proforma" ? "proforma" : "factura", emisa = x.emisa ?? azi(), cl = ciorna && !x.client?.nume ? { ...parte({}), nume: "Clientul tău" } : client(x.client ?? {}), moneda = MONEDE.includes(x.moneda) ? x.moneda : "RON"; if (!eZi(emisa)) nu("Data nu este corectă."); if (emisa > azi()) nu("Factura nu poate avea o dată din viitor.");
    const scadenta = x.scadenta ?? plus(emisa, set.scadentaZile); if (!eZi(scadenta) || scadenta < emisa) nu("Data plății nu poate fi înaintea facturii."); if (x.livrare && !eZi(x.livrare)) nu("Data livrării nu este corectă.");
    if (!Array.isArray(x.linii) || !x.linii.length && !ciorna) nu("Adaugă cel puțin un produs sau serviciu."); if (x.linii.length > 200) nu("O factură poate avea cel mult 200 de rânduri.");
    if (!ciorna && tip === "factura" && cl.tara === "RO" && (!cl.adresa || !cl.oras || !codJudet(cl.judet))) nu("Scrie adresa clientului: strada, localitatea și județul. O cere e-Factura."); if (!ciorna && tip === "factura" && cl.tara === "RO" && codJudet(cl.judet) === "B" && !sector(cl)) nu("Scrie sectorul clientului, la localitate. De exemplu: Sector 3.");
    const linii = x.linii.map((l, i) => { const nume = rand(l.nume, 200); if (!nume) nu(`Scrie ce vinzi, pe rândul ${i + 1}.`); if (!intreg(l.cant, -1e10, 1e10) || !l.cant) nu(`Cantitatea de pe rândul ${i + 1} nu este corectă.`); if (!intreg(l.pret, 0, 1e11)) nu(`Prețul de pe rândul ${i + 1} nu este corect.`); return { nume, um: rand(l.um, 10) || set.um, cant: l.cant, pret: l.pret, valoare: valoare(l.cant, l.pret), ...(typeof l.produs === "string" && /^[\w-]{10,60}$/.test(l.produs) ? { produs: l.produs } : {}) }; });
    const total = linii.reduce((t, l) => t + l.valoare, 0); if (!ciorna && total <= 0) nu("Totalul trebuie să fie mai mare decât zero."); if (total > 1e13) nu("Totalul e prea mare.");
    let curs, totalLei; if (moneda !== "RON" && tip === "factura") { const v = x.curs ?? await cursBNR(moneda, emisa); if (!(typeof v === "number" && v > 0.01 && v < 1000)) nu("Cursul BNR nu răspunde acum. Scrie-l tu.", 502, { cereCurs: true }); const z = Math.round(v * 10_000); curs = (z / 10_000).toFixed(4); totalLei = Number((BigInt(total) * BigInt(z) + 5_000n) / 10_000n); }
    return { tip, emisa, d: { furnizor: set.emitent, client: cl, linii, total, moneda, scadenta, ...(x.livrare ? { livrare: x.livrare } : {}), ...(curs ? { curs, totalLei } : {}), temei: TEMEI, mentiuni: curat(x.mentiuni ?? set.mentiuni, 500), stil: { model: MODELE.some((y) => y.cheie === x.model) ? x.model : set.model, culoare: /^#[0-9a-f]{6}$/i.test(x.culoare ?? "") ? x.culoare.toLowerCase() : set.culoare, sigla: set.sigla } } };
  };
  const serieBuna = async (tip, ceruta) => { const s = await sql(ceruta ? "SELECT * FROM serii WHERE cont = ?1 AND tip = ?2 AND inchisa = 0 AND serie = ?3" : "SELECT * FROM serii WHERE cont = ?1 AND tip = ?2 AND inchisa = 0 AND ?3 IS NULL ORDER BY implicita DESC LIMIT 1", id, tip, ceruta ?? null).first(); if (!s) nu(`Adaugă întâi o serie de ${tip === "factura" ? "facturi" : tip === "proforma" ? "proforme" : "chitanțe"}.`, 409, { cereSerie: tip }); return s; };
  /**
   * Scrie documentul cu următorul număr din serie. Numărul, documentul și mișcările de stoc intră împreună sau deloc,
   * deci nu rămân goluri și nu se repetă un număr. Aceeași cheie nu emite a doua oară.
   */
  const emite = async ({ tip, emisa, d, serie, cheie, legat, miscari = [], stareaLui = {}, spreAnaf = false }) => {
    // Chitanța scrie numărul ei și pe factură, deci cere exact numărul acela.
    if (!/^[\w-]{8,80}$/.test(cheie ?? "")) nu("Cerere greșită."); const vechi = async () => { const v = await sql("SELECT * FROM facturi WHERE cont = ? AND cheie = ?", id, cheie).first(); return v && deschide(v); }; let v = await vechi(); if (v) return v;
    const ultima = (await sql("SELECT MAX(emisa) AS z FROM facturi WHERE cont = ? AND serie = ?", id, serie.serie).first())?.z; if (ultima && emisa < ultima) nu(`Ai deja ${tip === "chitanta" ? "o chitanță" : "un document"} din ${zi2(ultima)} în seria ${serie.serie}. Data nu poate fi mai veche.`, 409);
    const nou = crypto.randomUUID(), stare = await pune({ incasari: [], ...stareaLui }), date = await pune({ ...d, cifre: serie.cifre }), exista = "EXISTS (SELECT 1 FROM facturi WHERE id = ?)";
    const b = [sql(`INSERT INTO facturi (id, cont, tip, serie, numar, emisa, creat, cheie, date, stare, deschisa, anaf) SELECT ?1, ?2, ?3, ?4, urmator, ?5, ?6, ?7, ?8, ?9, ?10, ${spreAnaf ? "'detrimis'" : "NULL"} FROM serii WHERE cont = ?2 AND serie = ?4 AND inchisa = 0${tip === "chitanta" ? ` AND urmator = ${Number(serie.urmator)}` : ""}${legat ? " AND EXISTS (SELECT 1 FROM facturi WHERE id = ?11 AND cont = ?2 AND rev = ?12)" : ""}`, nou, id, tip, serie.serie, emisa, acum(), cheie, date, stare, tip === "factura" ? 1 : 0, ...(legat ? [legat.x.r.id, legat.x.r.rev] : [])),
      sql(`UPDATE serii SET urmator = urmator + 1 WHERE cont = ? AND serie = ? AND ${exista}`, id, serie.serie, nou),
      ...await Promise.all(miscari.map(async (y) => sql(`INSERT INTO miscari (id, cont, produs, zi, cant, factura, la, date) SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8 WHERE EXISTS (SELECT 1 FROM facturi WHERE id = ?6)`, crypto.randomUUID(), id, y.produs, emisa, y.cant, nou, acum(), await pune({ pret: null, nota: "" }))))];
    if (legat) { const s = legat.stare(nou); b.push(sql(`UPDATE facturi SET stare = ?, rev = rev + 1, deschisa = ? WHERE id = ? AND rev = ? AND ${exista}`, await pune(s), legat.x.r.tip === "factura" && !s.stornata && incasat(s) < legat.x.d.total ? 1 : 0, legat.x.r.id, legat.x.r.rev, nou)); }
    let r; try { r = await DB.batch(b); } catch (e) { v = await vechi(); if (v) return v; throw e; }
    if (!r[0].meta.changes) nu("Documentul s-a schimbat pe alt telefon. Încearcă din nou.", 409); return doc(nou);
  };
  /** Ieșirile din stoc ale unei facturi, adunate pe produs. */
  const iesiri = async (linii, semn, peste) => {
    const l = new Map(); for (const y of linii) if (y.produs) l.set(y.produs, (l.get(y.produs) ?? 0) + y.cant * semn); if (!l.size) return []; const pr = new Map((await fise("produs")).filter((y) => y.stoc).map((y) => [y.id, y])), r = [...l].filter(([y, n]) => pr.has(y) && n).map(([y, n]) => ({ produs: y, cant: n }));
    const lipsa = r.filter((y) => y.cant < 0 && pr.get(y.produs).cantitate + y.cant < 0).map((y) => ({ nume: pr.get(y.produs).nume, um: pr.get(y.produs).um, ai: pr.get(y.produs).cantitate, vrei: -y.cant })); if (lipsa.length && !peste) nu(`Nu ai destul în stoc: ${lipsa.map((y) => y.nume).join(", ")}.`, 409, { lipsaStoc: lipsa }); return r;
  };

  if (ruta === "GET /facturi") {
    const [z, t, n, y0] = (u.searchParams.get("dupa") ?? "").split("|"), tip = u.searchParams.get("tip"), l = (await sql(`SELECT * FROM facturi WHERE cont = ?1 AND (?2 = '' OR (emisa, creat, numar, id) < (?2, ?3, ?5, ?6)) AND (?4 IS NULL OR tip = ?4 OR ?4 = 'factura' AND tip = 'storno') ORDER BY emisa DESC, creat DESC, numar DESC, id DESC LIMIT 101`, id, z ?? "", Number(t) || 0, tip, Number(n) || 0, y0 ?? "").all()).results, mai = l.length > 100, y = l.slice(0, 100);
    return json({ facturi: (await Promise.all(y.map(deschide))).map(rezumat), dupa: mai ? ((r) => `${r.emisa}|${r.creat}|${r.numar}|${r.id}`)(y.at(-1)) : null });
  }
  if (ruta === "GET /facturi/lista") {
    // Aceeași formă ca lista Oblio, ca potrivirea cu extrasul de cont și „De încasat” să meargă la fel pentru amândouă.
    const l = await Promise.all((await sql("SELECT * FROM facturi WHERE cont = ? AND tip = 'factura' AND (deschisa = 1 OR emisa >= ?) ORDER BY emisa DESC LIMIT 400", id, plus(azi(), -60)).all()).results.map(deschide)), z = (b) => (b / 100).toFixed(2);
    // Tot ce trebuie încărcat la ANAF și nu e bifat încă, și facturile stornate.
    const n = await Promise.all((await sql("SELECT * FROM facturi WHERE cont = ? AND tip IN ('factura', 'storno') AND emisa >= ? ORDER BY emisa LIMIT 400", id, plus(azi(), -60)).all()).results.map(deschide));
    return json({ netrimise: n.filter(({ r, d, s }) => laAnaf(r, d, s) && !s.spv && (!IN_DRUM.includes(r.anaf) || manual(r, s, L.legat, acum())) && !(r.anaf === "detrimis" && L.legat)).map(({ r, d }) => ({ id: `tc-${r.id}`, seriesName: r.serie, number: d.numar, issueDate: r.emisa, canceled: "0", draft: "0", client: { name: d.client.nume }, einvoiceStatus: { code: -1, text: "Netrimisă", sent: false } })), data: l.filter(({ s }) => !s.stornata).map(({ r, d, s }) => ({ id: `tc-${r.id}`, seriesName: r.serie, number: d.numar, issueDate: r.emisa, dueDate: d.scadenta, total: z(d.total), currency: d.moneda, canceled: "0", draft: "0", client: { name: d.client.nume, cif: d.client.cui }, collects: s.incasari.map((i) => ({ type: i.tip, value: z(i.suma), issueDate: i.data, documentNumber: i.document, seriesName: "" })) })) });
  }
  if (ruta === "POST /facturi" || ruta === "POST /facturi/pdf") {
    const x = await corp(cerere, 200_000), set = await setari(), ciorna = p[1] === "pdf"; if (!set.gata && !ciorna) nu("Completează întâi datele tale de pe factură.", 409, { cereDate: true }); if (ciorna && !set.gata) set.emitent = { ...parte(x.emitent ?? {}, true), denumire: rand(x.emitent?.denumire, 150) || "Numele tău" }; if (ciorna && x.stil) Object.assign(set, { model: x.stil.model ?? set.model, culoare: x.stil.culoare ?? set.culoare }); const g = await pregateste(x, set, ciorna);
    if (ciorna) { const s = await sql("SELECT serie, urmator, cifre FROM serii WHERE cont = ? AND tip = ? AND inchisa = 0 AND (? IS NULL OR serie = ?) ORDER BY implicita DESC LIMIT 1", id, g.tip, x.serie ?? null, x.serie ?? null).first(); return pdf({ ...g.d, tip: g.tip, emisa: g.emisa, serie: s?.serie ?? "TC", numar: String(s?.urmator ?? 1).padStart(s?.cifre ?? 4, "0") }); }
    const v = await sql("SELECT * FROM facturi WHERE cont = ? AND cheie = ?", id, String(x.cheie ?? "")).first(); if (v) return json(intreg2(await deschide(v)));
    let legat; if (x.dinProforma) { const pr = await doc(x.dinProforma); if (pr.r.tip !== "proforma" || g.tip !== "factura") nu("Cerere greșită."); if (pr.s.facturata) nu("Proforma aceasta are deja factură.", 409); legat = { x: pr, stare: (n) => ({ ...pr.s, facturata: n }) }; g.d.dinProforma = `${pr.r.serie} ${pr.d.numar}`; }
    const serie = await serieBuna(g.tip, x.serie), miscari = set.stoc && g.tip === "factura" ? await iesiri(g.d.linii, -1, x.pesteStoc === true) : [];
    // Produsele noi se țin minte, ca data viitoare să fie doar alese.
    const r = await emite({ ...g, serie, cheie: x.cheie, legat, miscari, spreAnaf: singura(g.tip, g.d, set) }); const f = []; if (x.tineMinte !== false) { if (!await corecteaza(x.client?.id, legat?.x.d.client, g.d.client)) f.push(await punFisa("client", g.d.client)); for (const l of new Map(g.d.linii.filter((y) => !y.produs && y.pret > 0 && y.cant > 0).map((y) => [y.nume.toLowerCase(), y])).values()) f.push(sql("INSERT INTO fise (id, cont, fel, amprenta, date) VALUES (?, ?, 'produs', ?, ?) ON CONFLICT DO NOTHING", crypto.randomUUID(), id, await amprenta(cheieFisa("produs", l)), await pune(produs({ nume: l.nume, um: l.um, pret: l.pret })))); if (f.length) await DB.batch(f); }
    return json(intreg2(await pleaca(r)));
  }
  /** Trece o plată pe factură. Aceeași plată trimisă de două ori rămâne una. */
  const incaseaza = async (f, i) => { if (f.r.tip !== "factura" || f.s.stornata) nu("Pe documentul acesta nu se trec plăți.", 409); if (!eZi(i.data) || i.data > azi()) nu("Data plății nu este corectă."); if (!intreg(i.suma, 1, 1e13)) nu("Suma nu este corectă."); const n = { data: i.data, suma: i.suma, tip: rand(i.tip, 30) || "Ordin de plata", document: rand(i.document, 40) || "Banca" }; if (f.s.incasari.some((y) => y.data === n.data && y.suma === n.suma && y.document === n.document)) return f; if (n.suma > f.d.total - incasat(f.s)) nu(`Pe factură mai sunt de plată ${suma(Math.max(0, f.d.total - incasat(f.s)))} ${f.d.moneda === "RON" ? "lei" : f.d.moneda}.`, 409); await scrieStare(f, { ...f.s, incasari: [...f.s.incasari, n] }); return doc(f.r.id); };
  if (ruta === "POST /facturi/incasare") { const x = await corp(cerere), n = /^(\d{1,12})\.(\d\d)$/.exec(x.valoare ?? ""), r = await sql("SELECT * FROM facturi WHERE cont = ? AND serie = ? AND numar = ? AND tip = 'factura'", id, String(x.serie), Number(x.numar) || 0).first(); if (!r) nu("Factura nu există.", 404); if (!n) nu("Suma nu este corectă."); return json(intreg2(await incaseaza(await deschide(r), { data: x.data, suma: Number(n[1]) * 100 + Number(n[2]), tip: x.tip, document: x.document }))); }

  if (p[0] === "facturi" && p[1]) {
    const f = await doc(p[1]), ce = `${m} ${p[2] ?? ""}`;
    switch (ce) {
      case "GET ": if (["trimite", "prelucrare", "nesigur"].includes(f.r.anaf)) { try { await spv.verifica(f.r.id); } catch (e) { console.error("anaf verificare", e?.cod ?? e?.name); } return json(intreg2(await doc(f.r.id))); } return json(intreg2(f));
      case "POST anaf": { if (!disponibil(env, admin)) nu("Legătura cu SPV nu este pornită încă.", 503); await limiteaza(env, `anaf:${f.r.id}`, 10, 3600); await spv.trimite(f.r.id, true); return json(intreg2(await doc(f.r.id))); }
      case "GET sigiliu": { let b; try { b = await spv.sigiliu(f.r.id, () => limiteaza(env, `sigiliu:${f.r.id}`, 6, ZI)); } catch (e) { if (e?.cod) throw e; nu("ANAF nu dă fișierul acum. Încearcă mai târziu.", 502); } if (!b) nu("Fișierul cu sigiliul ANAF nu este salvat.", 404); return new Response(b, { headers: { "Content-Type": "application/zip", "Cache-Control": "no-store", "Content-Disposition": `attachment; filename="${f.r.serie}-${f.d.numar}-ANAF.zip"` } }); }
      case "GET pdf": return pdf(f.d);
      case "GET xml": { if (!["factura", "storno"].includes(f.r.tip)) nu("Doar facturile au fișier e-Factura.", 409); const l = lipsaXml(f.d); if (l) nu(l, 409); return new Response(xmlFactura(f.d), { headers: { "Content-Type": "application/xml; charset=utf-8", "Cache-Control": "no-store", "Content-Disposition": `attachment; filename="${f.r.serie}-${f.d.numar}.xml"` } }); }
      case "POST incasare": { const x = await corp(cerere); return json(intreg2(await incaseaza(f, x))); }
      case "DELETE incasare": { const i = Number(u.searchParams.get("i")), y = f.s.incasari[i]; if (!y) nu("Plata nu mai există.", 404); if (y.chitanta) nu("Plata are chitanță. Chitanța nu se poate șterge.", 409); await scrieStare(f, { ...f.s, incasari: f.s.incasari.filter((_, j) => j !== i) }); return json(intreg2(await doc(f.r.id))); }
      case "POST spv": { const x = await corp(cerere); if (!laAnaf(f.r, f.d, f.s)) nu("Documentul acesta nu merge în e-Factura.", 409); const pierduta = manual(f.r, f.s, L.legat, acum()); if (f.r.anaf === "ok" || IN_DRUM.includes(f.r.anaf) && !pierduta) nu("Factura a plecat deja la ANAF din aplicație.", 409);
        // Dacă scoate bifa, factura care plecase își reia drumul: întâi aflăm ce s-a întâmplat cu ea.
        const da = x.da !== false; await scrieStare(f, { ...f.s, spv: da ? { la: acum() } : null, ...(da ? {} : { direct: null }), ...((pierduta || f.r.anaf === "detrimis") && da ? { anaf: { ...f.s.anaf, plecase: f.r.anaf === "trimite" ? "nesigur" : f.r.anaf } } : {}), ...(!da && f.s.anaf?.plecase ? { anaf: { ...f.s.anaf, plecase: undefined } } : {}) }, [], da ? null : f.s.anaf?.plecase); return json(intreg2(await doc(f.r.id))); }
      // Omul o trimite singur, cu semnătura lui, din fila ANAF deschisă de browser. Noi îi dăm adresa și fișierul.
      case "POST direct": { if (!direct(env, admin)) nu("Trimiterea cu semnătura nu este pornită încă.", 503); if (!laAnaf(f.r, f.d, f.s)) nu("Documentul acesta nu merge în e-Factura.", 409); if (L.legat || f.s.spv || f.r.anaf === "ok" || IN_DRUM.includes(f.r.anaf)) nu("Factura a plecat deja la ANAF.", 409); const l = lipsaXml(f.d); if (l) nu(l, 409);
        const xml = xmlFactura(f.d); await scrieStare(f, { ...f.s, direct: { la: acum() } }); return json({ adresa: adresaDirecta(f.d), xml }); }
      case "POST raspuns": {
        const y = citesteRaspuns(String((await corp(cerere)).text ?? "").slice(0, 20_000)), z = f.s.direct; if (!y) nu("Nu recunosc răspunsul. În fila ANAF apasă Ctrl+A, apoi Ctrl+C, și lipește aici tot."); if (!z) nu("Trimite întâi factura de aici, apoi lipește răspunsul.", 409);
        if (y.fel === "primita") {
          if (z.index) { if (z.index !== y.index) nu("Factura are deja alt index de la ANAF. Răspunsul e de la altă factură.", 409); return json(intreg2(f)); } if (y.ora && /^\d{12}$/.test(y.ora) && y.ora < oraAnaf(z.la - 180)) nu("Răspunsul e mai vechi decât trimiterea, deci e de la altă factură.", 409);
          for (const r of (await sql("SELECT * FROM facturi WHERE cont = ? AND id <> ? AND tip IN ('factura', 'storno') ORDER BY emisa DESC, creat DESC LIMIT 1000", id, f.r.id).all()).results) if ((await scoate(r.stare)).direct?.index === y.index) nu(`Răspunsul e de la factura ${r.serie} ${r.numar}, nu de la aceasta.`, 409);
          await scrieStare(f, { ...f.s, spv: { la: acum() }, direct: { la: z.la, index: y.index }, ...(f.r.anaf === "detrimis" ? { anaf: { ...f.s.anaf, plecase: "detrimis" } } : {}) }, [], null); return json(intreg2(await doc(f.r.id)));
        }
        if (y.fel === "refuzata") { if (z.index) nu(`ANAF spune: ${y.eroare || "cerere respinsă"}`, 409); await scrieStare(f, { ...f.s, direct: null }); nu(`ANAF nu a primit factura. ${y.eroare}`.trim(), 422); }
        if (!z.index) nu("Lipește întâi răspunsul de la trimitere, cel cu index_incarcare.", 409); if (y.fel === "prelucrare") nu("ANAF încă o verifică. Mai uită-te peste câteva minute.", 409);
        if (y.fel === "ok") await scrieStare(f, { ...f.s, direct: { ...z, stare: "ok" } }); else await scrieStare(f, { ...f.s, spv: null, direct: null, anaf: { ...f.s.anaf, eroare: "Motivul e în SPV, la Răspunsuri facturi." } }, [], "nok"); return json(intreg2(await doc(f.r.id)));
      }
      case "POST storno": {
        const x = await corp(cerere); if (f.r.tip !== "factura") nu("Doar o factură se poate storna.", 409); if (f.s.stornata) return json(intreg2(await doc(f.s.stornata))); const serie = await serieBuna("factura", x.serie), z = azi();
        const linii = f.d.linii.map((l) => ({ ...l, cant: -l.cant, valoare: l.valoare ? -l.valoare : 0 })), { dinProforma, scadenta, livrare, ...rest } = f.d;
        const d = { furnizor: rest.furnizor, client: rest.client, linii, total: -rest.total, moneda: rest.moneda, ...(rest.curs ? { curs: rest.curs, totalLei: -rest.totalLei } : {}), temei: rest.temei, mentiuni: curat(x.motiv, 300), stil: rest.stil, referinta: `${f.r.serie} ${f.d.numar} din ${zi2(f.r.emisa)}`, referintaNumar: `${f.r.serie} ${f.d.numar}`, referintaData: f.r.emisa };
        return json(intreg2(await pleaca(await emite({ tip: "storno", stareaLui: f.r.anaf === "nok" && !f.s.spv ? { faraAnaf: true } : {}, /* Dacă factura încă așteaptă să plece, storno-ul așteaptă cu ea, și fără legătură. */ spreAnaf: f.r.anaf === "detrimis" || IN_DRUM.includes(f.r.anaf) ? doreste("storno", d, await setari()) : !!(f.s.spv || f.r.anaf === "ok") && singura("storno", d, await setari()), emisa: z, d, serie, cheie: `storno-${f.r.id}`, legat: { x: f, stare: (n) => ({ ...f.s, stornata: n }) }, miscari: await intoarse(f) }))));
      }
      case "POST chitanta": {
        const x = await corp(cerere), rest = f.d.total - incasat(f.s); if (f.r.tip !== "factura" || f.s.stornata) nu("Pe documentul acesta nu se face chitanță.", 409); if (f.d.moneda !== "RON") nu("Chitanța se face doar în lei.", 409); const v = await sql("SELECT * FROM facturi WHERE cont = ? AND cheie = ?", id, String(x.cheie ?? "")).first(); if (v) return json(intreg2(await deschide(v)));
        const s = x.suma ?? rest, z = x.emisa ?? azi(); if (!intreg(s, 1, 1e13) || s > rest) nu(rest > 0 ? `Pe factură mai sunt de plată ${suma(rest)} lei.` : "Factura este plătită toată.", 409); if (!eZi(z) || z > azi() || z < f.r.emisa) nu("Data chitanței nu este corectă."); const serie = await serieBuna("chitanta", x.serie), n = `${serie.serie} ${String(serie.urmator).padStart(serie.cifre, "0")}`;
        return json(intreg2(await emite({ tip: "chitanta", emisa: z, serie, cheie: x.cheie, d: { furnizor: f.d.furnizor, client: f.d.client, linii: [], total: s, moneda: "RON", pentru: `${TITLURI.factura} ${f.r.serie} ${f.d.numar} din ${zi2(f.r.emisa)}`, factura: f.r.id, stil: f.d.stil }, legat: { x: f, stare: (c2) => ({ ...f.s, incasari: [...f.s.incasari, { data: z, suma: s, tip: "Chitanta", document: n, chitanta: c2 }] }) } })));
      }
      case "POST trimite": {
        if (!sePoate(env)) nu("Emailurile nu sunt pornite încă.", 503); const x = await corp(cerere), catre = rand(x.catre || f.d.client.email, 254); if (!emailBun(catre)) nu("Scrie adresa de email a clientului.", 400, { cereEmail: true }); 
        // Emailul pleacă de pe domeniul nostru, deci numele trebuie să fie al CUI-ului. Dacă ANAF nu răspunde, rămâne limita pe zi, mică până la prima plată.
        let deLaAnaf = null; try { deLaAnaf = (await intreabaAnaf(f.d.furnizor.cui, azi(), Eroare)).date_generale?.denumire; } catch (e) { if (e?.cod === 404) nu("ANAF nu are CUI-ul tău de pe factură, deci emailul nu poate pleca. Descarcă PDF-ul și trimite-l tu.", 409); }
        if (deLaAnaf && !seamana(f.d.furnizor.denumire, deLaAnaf)) nu(`La ANAF, CUI-ul tău e pe numele ${deLaAnaf}. Corectează numele din Setările facturilor.`, 409);
        await limiteaza(env, `trimite:${id}`, platitor ? 60 : 5, ZI); await limiteaza(env, `trimite:${f.r.id}`, 5, ZI);
        const t = TITLURI[f.r.tip], b = new Uint8Array(await (await pdf(f.d)).arrayBuffer()), nume = f.d.furnizor.denumire, ban = `${suma(f.d.total)} ${f.d.moneda === "RON" ? "lei" : f.d.moneda}`;
        try { await trimite(env, catre, { subiect: `${t} ${f.r.serie} ${f.d.numar} de la ${nume}`, titlu: `${t} ${f.r.serie} ${f.d.numar}`, text: [`Bună ziua,`, `${nume} v-a trimis ${f.r.tip === "chitanta" ? "o chitanță" : f.r.tip === "proforma" ? "o factură proformă" : f.r.tip === "storno" ? "o factură de storno" : "o factură"}. O găsiți atașată, în format PDF.`], rand: [["Total", ban], ["Emisă la", zi2(f.r.emisa)], ...(f.r.tip === "factura" && f.d.scadenta ? [["De plată până la", zi2(f.d.scadenta)]] : []), ...(f.r.tip === "factura" && f.d.furnizor.iban ? [["IBAN", f.d.furnizor.iban]] : []), /* Adresa confirmată la intrarea în cont, ca omul să știe cine a trimis de fapt. */ ["Trimisă din contul", c.email]], jos: `Pentru întrebări, răspundeți la acest email: ajunge direct la ${nume}.`, dela: `${nume} prin ȚinCont`, raspuns: platitor && f.d.furnizor.email || c.email, faraContact: true, atasament: { nume: `${f.r.serie}-${f.d.numar}.pdf`, tip: "application/pdf", b } }); } catch (e) { console.error("email factura", e?.message); nu("Emailul nu a plecat. Încearcă din nou sau trimite PDF-ul din telefon.", 502); }
        // Emailul a plecat; dacă între timp s-a trecut o plată, semnul „trimisă” se pune peste starea nouă.
        for (let i = 0; i < 3; i++) try { const y = await doc(f.r.id); await scrieStare(y, { ...y.s, trimisa: { la: acum(), catre } }); break; } catch (e) { if (i === 2) console.error("semn trimis", e?.message); } return json(intreg2(await doc(f.r.id)));
      }
    }
  }
  nu("Adresa nu există.", 404);

  /** La storno, marfa se întoarce exact cât a ieșit pe factura aceea. */
  async function intoarse(f) { return (await sql("SELECT produs, -SUM(cant) AS cant FROM miscari WHERE cont = ? AND factura = ? GROUP BY produs", id, f.r.id).all()).results.filter((y) => y.cant); }
}

export function ibanBun(s) { const t = s.replace(/\s/g, "").toUpperCase(); if (!/^[A-Z]{2}\d\d[A-Z0-9]{11,30}$/.test(t) || t.startsWith("RO") && t.length !== 24) return false; let r = 0; for (const c of t.slice(4) + t.slice(0, 4)) for (const d of String(parseInt(c, 36))) r = (r * 10 + Number(d)) % 97; return r === 1; }
/** Ultimul curs publicat de BNR până la ziua facturii; null dacă nu răspunde. */
export async function cursBNR(moneda, zi) {
  for (const f of ["nbrfxrates.xml", "nbrfxrates10days.xml"]) try {
    const x = await (await fetch(`https://curs.bnr.ro/${f}`, { signal: AbortSignal.timeout(6000) })).text(); let bun = null;
    for (const [, z, c] of x.matchAll(/<Cube date="(\d{4}-\d\d-\d\d)">([\s\S]*?)<\/Cube>/g)) { const v = new RegExp(`<Rate currency="${moneda}">([\\d.]+)</Rate>`).exec(c); if (v && z <= zi && z >= plus(zi, -10) && (!bun || z > bun.z)) bun = { z, v: Number(v[1]) }; }
    if (bun) return bun.v;
  } catch {}
  return null;
}
