// Facturile primite de la furnizori, aduse din e-Factura. ANAF le ține 60 de zile; aici stau 12 luni, criptate.
// Arhiva originală (factura și sigiliul) se păstrează întreagă în același depozit cu documentele omului.
import { dezarhiveaza } from "./anaf.js";
import { A4, Pdf } from "./pdf.js";
import { cantitate, data as ziText, suma } from "./modele.js";

const ZI = 86400; export const PASTRARE = 366 * ZI;
/** Locul arhivei în depozit, departe de numerele operațiunilor din registru. */
const loc = (n) => 1e12 + n, SPATIU = 30_000_000;
const simplu = (s) => s.replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16))).replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n))).replace(/&amp;/g, "&");
/** XML-ul ca arbore simplu: { n: nume fără prefix, c: copii, t: text, a: atribute }. Fișierele atașate în factură se sar. */
export function arbore(x) {
  x = x.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, (_, y) => y.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")).replace(/<!--[\s\S]*?-->/g, "").replace(/<(\w+:)?EmbeddedDocumentBinaryObject[\s\S]*?<\/(\w+:)?EmbeddedDocumentBinaryObject>/g, "");
  const r = { n: "", c: [], t: "", a: "" }, s = [r]; let u = 0;
  for (const m of x.matchAll(/<(\/?)([\w.-]+:)?([\w.-]+)((?:\s[^<>]*?)?)(\/?)>/g)) { const p = s.at(-1); p.t += x.slice(u, m.index); u = m.index + m[0].length; if (m[1]) { const k = s.findLastIndex((y) => y.n === m[3]); if (k > 0) s.length = k; continue; } const e = { n: m[3], c: [], t: "", a: m[4] }; p.c.push(e); if (!m[5]) s.push(e); if (s.length > 60) throw new Error("xml"); }
  return r;
}
const unul = (e, ...d) => { for (const n of d) { e = e?.c.find((y) => y.n === n); if (!e) return null; } return e; }, text = (e, ...d) => { const y = unul(e, ...d); return y ? simplu(y.t).replace(/\s+/g, " ").trim() : ""; }, toate = (e, n) => e?.c.filter((y) => y.n === n) ?? [];
/** Un număr din XML, înmulțit cu 10^z și rotunjit exact, fără virgulă mobilă. */
export function numar(s, z) { const m = /^\s*([+-]?)(\d*)(?:\.(\d*))?\s*$/.exec(s ?? ""); if (!m || !(m[2] || m[3])) return null; const f = (m[3] ?? "").padEnd(z + 1, "0"), n = Number((m[2] || "0") + f.slice(0, z)) + (f[z] >= "5" ? 1 : 0); return Number.isSafeInteger(n) ? (m[1] === "-" && n ? -n : n) : null; }
const eZi = (z) => /^\d{4}-\d\d-\d\d$/.test(z) && !Number.isNaN(Date.parse(z));
const UM = { H87: "buc", C62: "buc", EA: "buc", XPP: "buc", HUR: "ore", DAY: "zile", MON: "luni", ANN: "ani", KGM: "kg", GRM: "g", LTR: "l", MTR: "m", MTK: "mp", MTQ: "mc", KMT: "km", KWH: "kWh", SET: "set" };

/** Ce scrie pe factura primită. null dacă nu e o factură sau o notă de creditare pe care o înțelegem. */
export function citeste(xml) {
  let d; try { d = arbore(xml).c.find((e) => ["Invoice", "CreditNote"].includes(e.n)); } catch {} if (!d) return null; const credit = d.n === "CreditNote", semn = credit ? -1 : 1;
  const f = unul(d, "AccountingSupplierParty", "Party"), adr = unul(f, "PostalAddress"), tot = unul(d, "LegalMonetaryTotal"), bani = (e, ...y) => { const v = numar(text(e, ...y), 2); return v === null ? null : v * semn + 0; };
  const plata = bani(tot, "PayableAmount"), total = bani(tot, "TaxInclusiveAmount") ?? plata, emisa = text(d, "IssueDate").slice(0, 10), nr = text(d, "ID"); if (total === null || !eZi(emisa) || !nr) return null; const moneda = text(d, "DocumentCurrencyCode") || "RON", scad = text(d, "DueDate").slice(0, 10);
  // TVA-ul în moneda facturii; al doilea TaxTotal, dacă există, e în lei.
  const tva = toate(d, "TaxTotal").map((t) => unul(t, "TaxAmount")).find((t) => t && (!/currencyID/.test(t.a) || t.a.includes(`"${moneda}"`)));
  return {
    tip: credit || total < 0 ? "credit" : "factura", numar: nr.slice(0, 60), emisa, scadenta: eZi(scad) ? scad : null, moneda: moneda.slice(0, 3), total, tva: (numar(tva?.t, 2) ?? 0) * semn + 0, /* Cât mai e de plătit acum: fără avansul achitat deja. La zero, factura e plătită toată dinainte. */ dePlata: plata !== null && Math.sign(plata) === Math.sign(total) ? plata : total, avans: (numar(text(tot, "PrepaidAmount"), 2) ?? 0) * semn + 0,
    furnizor: { nume: (text(f, "PartyLegalEntity", "RegistrationName") || text(f, "PartyName", "Name")).slice(0, 150), cui: (text(f, "PartyTaxScheme", "CompanyID") || text(f, "PartyLegalEntity", "CompanyID")).slice(0, 30), adresa: [text(adr, "StreetName"), text(adr, "CityName"), text(adr, "CountrySubentity").replace(/^RO-/, "")].filter(Boolean).join(", ").slice(0, 200), tara: text(adr, "Country", "IdentificationCode").slice(0, 2) || "RO" },
    client: { nume: text(d, "AccountingCustomerParty", "Party", "PartyLegalEntity", "RegistrationName").slice(0, 150) }, note: toate(d, "Note").map((e) => simplu(e.t).trim()).filter(Boolean).join(" ").slice(0, 500),
    linii: toate(d, credit ? "CreditNoteLine" : "InvoiceLine").slice(0, 200).map((l) => { const q = unul(l, credit ? "CreditedQuantity" : "InvoicedQuantity"), cod = /unitCode\s*=\s*"([^"]*)"/.exec(q?.a ?? "")?.[1] ?? ""; return { nume: (text(l, "Item", "Name") || text(l, "Item", "Description")).slice(0, 200), um: UM[cod] ?? "", cant: (numar(q?.t, 3) ?? 0) * semn + 0, pret: numar(text(l, "Price", "PriceAmount"), 2) ?? 0, valoare: bani(l, "LineExtensionAmount") ?? 0 }; }),
  };
}

const cifre = (c) => String(c ?? "").replace(/\D/g, "");
/** Un mesaj pe care nu îl putem citi se vede și el, ca omul să știe că are o factură și să ia originalul. */
const necitita = (n, z) => ({ tip: "necitita", numar: `Mesajul ${n}`, emisa: z, scadenta: null, moneda: "RON", total: 0, dePlata: 0, avans: 0, tva: 0, furnizor: { nume: "Factură pe care nu o putem citi", cui: "", adresa: "", tara: "RO" }, client: { nume: "" }, note: "", linii: [] });

/** Factura primită, ca PDF simplu: omul o vede și rămâne atașată cheltuielii. */
export function pdfPrimita(d) {
  const p = new Pdf().pagina(), x = 44, l = A4.l - 88, G = "#5f6070", mon = d.moneda === "RON" ? "lei" : d.moneda; let y = 62; const incape = (h) => { if (y + h > A4.h - 60) { p.pagina(); y = 60; } };
  p.text(x, y, d.tip === "credit" ? "Factură de storno primită" : d.tip === "autofactura" ? "Factură emisă în numele tău" : "Factură primită", { m: 20, gros: true }); y += 22; p.text(x, y, `Număr ${d.numar}`, { m: 11, gros: true }); y += 16; p.text(x, y, `Emisă la ${ziText(d.emisa)}${d.scadenta ? `, de plătit până la ${ziText(d.scadenta)}` : ""}`, { m: 9.5, c: G }); y += 28;
  for (const [t, n, r] of [["Furnizor", d.furnizor.nume, [d.furnizor.cui && `CUI ${d.furnizor.cui}`, d.furnizor.adresa]], ["Client", d.client.nume, []]]) { p.text(x, y, t, { m: 8.5, gros: true, c: "#2337e0" }); y = p.bloc(x, y + 15, n || "Fără nume", l, { m: 11.5, gros: true, rand: 15 }); for (const k of r.filter(Boolean)) y = p.bloc(x, y, k, l, { m: 9, c: G, rand: 13 }); y += 10; }
  const cap = () => { p.linie(x, y, x + l, y, "#11132b", 1); y += 15; p.text(x, y, "Denumire", { m: 8.7, gros: true, c: G }); p.text(x + l - 170, y, "Cantitate", { m: 8.7, gros: true, c: G, dr: true }); p.text(x + l - 85, y, "Preț", { m: 8.7, gros: true, c: G, dr: true }); p.text(x + l, y, "Valoare", { m: 8.7, gros: true, c: G, dr: true }); y += 8; p.linie(x, y, x + l, y); }; cap();
  for (const r of d.linii) { const t = p.randuri(r.nume || "Fără denumire", 9.5, l - 250), h = t.length * 13 + 10; if (y + h > A4.h - 60) { p.pagina(); y = 50; cap(); } y += 15; t.forEach((k, i) => p.text(x, y + i * 13, k, { m: 9.5 })); p.text(x + l - 170, y, `${cantitate(r.cant)} ${r.um}`.trim(), { m: 9.5, dr: true }); p.text(x + l - 85, y, suma(r.pret), { m: 9.5, dr: true }); p.text(x + l, y, suma(r.valoare), { m: 9.5, gros: true, dr: true }); y += h - 12; p.linie(x, y, x + l, y, "#e7e7ec", .6); }
  y += 20; incape(70); if (d.tva) { p.text(x + l, y, `Fără TVA ${suma(d.total - d.tva)} ${mon}`, { m: 10, c: G, dr: true }); y += 15; p.text(x + l, y, `TVA ${suma(d.tva)} ${mon}`, { m: 10, c: G, dr: true }); y += 20; } p.text(x + l, y, `Total ${suma(d.total)} ${mon}`, { m: 15, gros: true, dr: true }); y += 20; if (d.dePlata !== d.total) { p.text(x + l, y, `Din care de plată acum ${suma(d.dePlata)} ${mon}`, { m: 10, gros: true, dr: true }); y += 14; } y += 8; if (d.note) { incape(30); y = p.bloc(x, y, d.note, l, { m: 9, c: G }); }
  p.pagini.forEach((c) => { p.c = c; p.text(x, A4.h - 28, "Copie pentru citit. Originalul este fișierul XML cu sigiliul ANAF, păstrat în ȚinCont.", { m: 7.5, c: G }); }); return p.gata(`Factură primită ${d.numar}`, d.furnizor.nume || "Furnizor");
}

/** Ce ține de facturile primite ale unui cont. a: legătura ANAF a contului (din anaf.js). */
export function primite(env, id, k, a) {
  const { acum, cripteaza, decripteaza, depozit, Eroare } = k, sql = (s, ...v) => env.DB.prepare(s).bind(...v), nu = (m, cod = 400) => { throw new Eroare(cod, m); }, d = depozit(env);
  const pune = (x) => cripteaza(env, id, new TextEncoder().encode(JSON.stringify(x))), scoate = async (b) => JSON.parse(new TextDecoder().decode(await decripteaza(env, id, b)));
  const una = async (m) => { const r = /^\d{1,15}$/.test(m ?? "") ? await sql("SELECT * FROM primite WHERE cont = ? AND id = ? AND stare != 'esec'", id, Number(m)).first() : null; if (!r) nu("Factura nu există.", 404); return { r, d: await scoate(r.date) }; };
  const vedere = ({ r, d: { linii, ...f } }) => ({ id: String(r.id), ...f, stare: r.stare, pana: new Date((r.creat + PASTRARE) * 1000).toISOString().slice(0, 10) });
  /**
   * Aduce facturile noi. Se uită cu o zi în urmă față de ultima dată, fiindcă ANAF le arată cu întârziere, și sare peste cele aduse.
   * Întoarce true dacă le-a luat pe toate; altfel mai e de luat la următoarea trecere.
   */
  async function adu(cate = 8, cere = false) {
    const t = acum(); if (!await sql("SELECT 1 FROM anaf WHERE cont = ? AND stare = 'bun'", id).first()) nu("Conectează întâi SPV, din Setările facturilor.", 409); const c = await a.acces(), l = await sql("SELECT primite_pana, expira FROM anaf WHERE cont = ?", id).first(), de = Math.max(l.primite_pana - ZI, t - 59 * ZI); let ramase = false, luate = 0, noi = 0, pagini = 1;
    /**
     * Ia o factură. Semnul „esec” se pune întâi: dacă serverul e oprit la mijloc, la un fișier uriaș, se reia mai târziu și
     * nu ține pe loc restul. Ce nu se poate citi se păstrează oricum, cu originalul.
     */
    const ia = async (n, inainte = 0, zi) => {
      await sql("INSERT INTO primite (cont, id, emisa, creat, stare, incercari, date) VALUES (?1, ?2, ?5, ?3, 'esec', 1, ?4) ON CONFLICT (cont, id) DO UPDATE SET creat = ?3, incercari = incercari + 1 WHERE stare = 'esec'", id, n, t, new Uint8Array(1), zi ?? "").run();
      let b; try { b = await a.arhiva(c, n); } catch (e) { console.error("primită", e?.name); if (e?.definitiv) await sql("UPDATE primite SET incercari = 99 WHERE cont = ? AND id = ? AND stare = 'esec'", id, n).run(); return; }
      let f; if (inainte < 2) try { const e = await dezarhiveaza(b); f = Object.entries(e).filter(([q]) => !/^semnatura/i.test(q)).map(([, y]) => citeste(y)).find(Boolean); } catch (e) { console.error("primită necitită", e?.name); }
      f ??= necitita(n, /^\d{4}-\d\d-\d\d$/.test(zi ?? "") ? zi : new Date(t * 1000).toISOString().slice(0, 10)); if (cifre(f.furnizor.cui) === cifre(c.cui) && f.tip === "factura") f.tip = "autofactura";
      // Originalele țin loc în baza de date a tuturor, deci au o limită de cont; peste ea rămân datele, fără fișier.
      const ocupat = (await sql("SELECT COALESCE(SUM(marime), 0) AS n FROM primite WHERE cont = ?", id).first()).n, incape = b.length <= 3_000_000 && ocupat + b.length <= SPATIU; if (incape) await d.pune(id, loc(n), await cripteaza(env, id, b));
      const w = await sql("UPDATE primite SET emisa = ?, creat = ?, stare = 'noua', incercari = 0, marime = ?, date = ? WHERE cont = ? AND id = ? AND stare = 'esec'", f.emisa, t, incape ? b.length : 0, await pune({ ...f, original: incape }), id, n).run(); if (w.meta.changes) noi++;
    };
    for (const r of (await sql("SELECT id, incercari, emisa FROM primite WHERE cont = ?1 AND stare = 'esec' AND incercari < 70 AND creat < ?2 - MIN(86400, 600 << MIN(incercari, 8)) ORDER BY creat LIMIT 2", id, t).all()).results) { luate++; await ia(r.id, r.incercari, r.emisa); }
    for (let p = 1; p <= pagini; p++) {
      if (p > 10) { ramase = true; break; } const m = await a.mesaje(c, de, t - 90, "P", p); if (!m || m.eroare) { if (cere) nu(m?.eroare ? `ANAF spune: ${m.eroare}` : "ANAF nu răspunde acum. Încearcă din nou mai târziu.", 502); return { gata: false, noi }; } pagini = m.pagini; const zile = new Map(m.lista.map((x) => [Number(x.id), String(x.data_creare ?? "").replace(/^(\d{4})(\d\d)(\d\d).*$/, "$1-$2-$3")])); const id2 = m.lista.map((x) => Number(x.id)).filter((x) => Number.isSafeInteger(x) && x > 0); if (!id2.length) continue;
      const stiute = new Set((await sql("SELECT id FROM primite WHERE cont = ? AND id IN (SELECT value FROM json_each(?))", id, JSON.stringify(id2)).all()).results.map((r) => r.id));
      for (const n of id2) { if (stiute.has(n)) continue; if (luate >= cate) { ramase = true; break; } luate++; await ia(n, 0, zile.get(n)); }
      if (ramase) break;
    }
    // Doar peste legătura cu care am început: dacă omul a legat alt CUI între timp, acela se citește de la capăt.
    await sql(`UPDATE anaf SET primite_la = ?${ramase ? "" : ", primite_pana = ?"} WHERE cont = ? AND expira = ? AND primite_pana = ?`, ...(ramase ? [t] : [t, t]), id, l.expira, l.primite_pana).run(); return { gata: !ramase, noi };
  }
  return {
    adu, una, vedere,
    lista: async (dupa) => { const [z, n] = (dupa ?? "").split("|"), l = (await sql("SELECT * FROM primite WHERE cont = ?1 AND stare != 'esec' AND (?2 = '' OR emisa < ?2 OR emisa = ?2 AND id < ?3) ORDER BY emisa DESC, id DESC LIMIT 101", id, z ?? "", Number(n) || 0).all()).results, y = l.slice(0, 100), s = await sql("SELECT primite_la FROM anaf WHERE cont = ?", id).first(); return { primite: await Promise.all(y.map(async (r) => vedere({ r, d: await scoate(r.date) }))), dupa: l.length > 100 ? `${y.at(-1).emisa}|${y.at(-1).id}` : null, verificate: s?.primite_la || null }; },
    marcheaza: async (m, stare) => { if (!["noua", "folosita", "ascunsa"].includes(stare)) nu("Cerere greșită."); const x = await una(m); await sql("UPDATE primite SET stare = ? WHERE cont = ? AND id = ?", stare, id, x.r.id).run(); return una(m); },
    arhiva: async (m) => { const x = await una(m), b = await d.ia(id, loc(x.r.id)); if (!b) nu("Originalul nu este păstrat aici. Îl iei din SPV, în primele 60 de zile.", 404); return { x, b: await decripteaza(env, id, b) }; },
  };
}

/** Un cont pe tură: cel mai demult neverificat. De câteva ori pe zi ajunge, iar limita serverului rămâne departe. */
export async function primiteDes(env, k, legatura) {
  if (!env.ANAF_CLIENT || !env.ANAF_SECRET) return; const t = k.acum(), admin = (env.ADMIN ?? "-").trim().toLowerCase();
  // Cele rămase la jumătate (primite_pana mai vechi decât primite_la) se reiau la următoarea tură, nu peste șase ore.
  const r = await env.DB.prepare("SELECT a.cont FROM anaf a JOIN conturi c ON c.id = a.cont WHERE a.stare = 'bun' AND a.primite_la < CASE WHEN a.primite_pana < a.primite_la THEN ?1 ELSE ?2 END AND (?3 IS NULL OR c.email = ?3) AND (c.email = ?4 OR MAX(c.platit_pana, c.proba_pana, c.apple_pana) > ?5) ORDER BY a.primite_la LIMIT 1").bind(t - 500, t - 6 * 3600, env.ANAF_PORNIT ? null : admin, admin, t - 30 * ZI).first(); if (!r) return;
  // Semnul se pune întâi: dacă ANAF nu răspunde, ceilalți nu așteaptă după contul acesta.
  await env.DB.prepare("UPDATE anaf SET primite_la = ? WHERE cont = ?").bind(t, r.cont).run(); try { await primite(env, r.cont, k, legatura(r.cont)).adu(); } catch (e) { console.error("primite", e?.cod ?? e?.name); }
}
/** După 12 luni se șterg. Cele trecute la cheltuieli rămân în registru, ca document atașat. */
export async function primiteVechi(env, k) {
  const d = k.depozit(env); for (const r of (await env.DB.prepare("SELECT cont, id FROM primite WHERE creat < ? LIMIT 15").bind(k.acum() - PASTRARE).all()).results) { await d.sterge(r.cont, loc(r.id)); await env.DB.prepare("DELETE FROM primite WHERE cont = ? AND id = ?").bind(r.cont, r.id).run(); }
}
