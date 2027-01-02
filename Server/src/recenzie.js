// Conturile pentru cei care verifică aplicația la App Store. Există doar cât timp e pus secretul RECENZIE din Cloudflare:
// [{"email": "...", "cod": "6 cifre", "fel": "activ" sau "expirat"}]. Datele din ele sunt inventate.
import { facturare } from "./facturare.js";
import { pdfFactura } from "./modele.js";

/** Contul de recenzie cu adresa aceasta, sau null. Administratorul nu poate fi unul, orice ar scrie în secret. */
export function recenzent(env, email) {
  if (!env.RECENZIE || !email) return null; let l; try { l = JSON.parse(env.RECENZIE); } catch { console.error("RECENZIE nu se poate citi"); return null; }
  const r = Array.isArray(l) && l.find((x) => typeof x?.email === "string" && x.email.trim().toLowerCase() === email);
  return r && /^\d{6}$/.test(r.cod ?? "") && ["activ", "expirat"].includes(r.fel) && email !== env.ADMIN?.trim().toLowerCase() ? { cod: r.cod, fel: r.fel } : null;
}

const EU = { cui: "12345674", denumire: "MARIN ANA PERSOANĂ FIZICĂ AUTORIZATĂ", regCom: "F2024000001057", adresa: "JUD. BIHOR, MUN. ORADEA, STR. EXEMPLU, NR.1", caen: "6210", deLa: "2024-05-01" };
const CLIENTI = [{ nume: "Studio Nord SRL", cui: "10000008", adresa: "Str. Exemplu 10", oras: "Cluj-Napoca", judet: "CJ" }, { nume: "Atelier Brad SRL", adresa: "Str. Exemplu 4", oras: "Oradea", judet: "BH" }, { nume: "Casa Lină SRL", adresa: "Str. Exemplu 22", oras: "Sibiu", judet: "SB" }];
const LUCRARI = [["Pagină de prezentare", 750_000], ["Administrare site", 420_000], ["Aplicație de programări", 980_000], ["Modificări la magazin", 360_000], ["Consultanță tehnică", 540_000]];
const plus = (z, n) => new Date(Date.parse(`${z}T12:00:00Z`) + n * 86_400_000).toISOString().slice(0, 10), azi = () => new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Bucharest" }).format(new Date());

/** Ce s-ar fi întâmplat într-o activitate mică, din ianuarie anul trecut până azi. Aceeași zi dă mereu aceleași date. */
export function exemplu(z) {
  const an = Number(z.slice(0, 4)), luni = []; for (let a = an - 1; a <= an; a++) for (let l = 1; l <= 12; l++) luni.push(`${a}-${String(l).padStart(2, "0")}`);
  const facturi = [], op = [], mijloace = [], integral = { cheltuiala: { _0: { integral: {} } } };
  for (const [i, l] of luni.entries()) for (const [j, zi] of i % 3 === 1 ? [[0, "04"], [1, "19"]] : [[0, "04"]]) { const [ce, suma] = LUCRARI[(i + 2 * j) % LUCRARI.length], emisa = `${l}-${zi}`; if (emisa <= plus(z, -12)) facturi.push({ emisa, scadenta: plus(emisa, 14), platita: plus(emisa, 9), client: (i + j) % CLIENTI.length, ce, suma }); }
  // Ultimele două nu sunt plătite: una a trecut de termen, una e de azi sau de ieri.
  facturi.push({ emisa: plus(z, -11), scadenta: plus(z, -2), client: 1, ce: "Administrare site", suma: 420_000 }, { emisa: plus(z, -1), scadenta: plus(z, 13), client: 0, ce: "Consultanță tehnică", suma: 540_000 });
  facturi.forEach((f, i) => { f.numar = i + 1; f.document = `EX ${String(i + 1).padStart(4, "0")}`; });
  const pune = (data, document, explicatie, suma, fel, categorie, mod = "banca") => { if (data > z) return; op.push({ data, document, explicatie, suma, fel, categorie, mod }); };
  for (const f of facturi) if (f.platita) pune(f.platita, f.document, CLIENTI[f.client].nume, f.suma, { venit: {} });
  for (const [i, l] of luni.entries()) {
    pune(`${l}-08`, `CH ${i + 1}`, "Chirie birou", 120_000, integral, "chirie"); pune(`${l}-15`, `TEL ${i + 101}`, "Abonament telefon", 8_900, { cheltuiala: { _0: { parteActivitate: { procent: 60 } } } }, "telefon"); pune(`${l}-20`, `COL ${i + 1}`, "Colaborator grafică", 130_000 + (i % 4) * 15_000, integral, "servicii");
    pune(`${l}-17`, `BON ${i * 7 + 12}`, "Benzinăria Exemplu SRL", 24_000 + (i % 5) * 1_500, { cheltuiala: { _0: { autoMixt: {} } } }, "auto", "numerar"); if (i % 2) pune(`${l}-11`, `PAP ${i + 30}`, "Papetăria Exemplu SRL", 6_450 + i * 210, integral, "materiale"); pune(`${l}-28`, `COM ${i + 1}`, "Comision administrare cont", 1_500, integral, "comisioane");
  }
  pune(`${an - 1}-03-10`, "LAP 2201", "Laptop", 649_900, { plataNedeductibila: {} }, "echipament");
  op.sort((a, b) => a.data < b.data ? -1 : a.data > b.data ? 1 : 0);
  const zi = (d) => ({ an: Number(d.slice(0, 4)), luna: Number(d.slice(5, 7)), zi: Number(d.slice(8)) }), operatiuni = op.map((o, i) => ({ id: i + 1, data: zi(o.data), document: o.document, explicatie: o.explicatie, suma: { valoare: o.suma }, mod: o.mod, fel: o.fel, ...(o.categorie ? { categorie: o.categorie } : {}), origine: "romania" }));
  for (const o of operatiuni) if (o.categorie === "echipament") mijloace.push({ denumire: o.explicatie, valoare: o.suma, pusInFunctiune: o.data, luni: 36, operatiune: o.id });
  const evidenta = { versiune: 1, nume: "Ana Marin PFA", profil: { forma: "pfa", regim: "real" }, persoana: { alteVenituriIndependente: { valoare: 0 }, cassPasivLaMinim: false, pensionar: false, salarii: { valoare: 0 }, sistemPropriuDePensii: false }, norme: {}, pierderi: [], registru: { operatiuni }, mijloaceFixe: mijloace, blocare: false, firma: EU };
  return { evidenta, facturi, op };
}

/** Umple contul, doar unde e gol: ce a schimbat cine verifică rămâne până șterge contul. Facturile trec prin emiterea adevărată, fără nicio legătură cu ANAF. */
export async function puneExemplul(env, c, k) {
  const z = azi(), { evidenta, facturi, op } = exemplu(z), t = k.acum(), sql = (s, ...v) => env.DB.prepare(s).bind(...v);
  if (!await sql("SELECT 1 FROM facturare WHERE cont = ?", c.id).first()) {
    const u = (cale) => new URL(`https://recenzie.invalid${cale}`), cere = async (metoda, cale, corp) => (await facturare(new Request(u(cale), { method: metoda, body: JSON.stringify(corp) }), env, u(cale), c, { ...k, areAcces: () => true })).json();
    // Doar ultimele: restul numerelor sunt ale facturilor vechi, care se văd în registru.
    const noi = facturi.slice(-8);
    await cere("PUT", "/facturare", { emitent: { denumire: "Ana Marin PFA", cui: EU.cui, regCom: EU.regCom, adresa: "Str. Exemplu 1", oras: "Oradea", judet: "BH" }, model: "modern", mentiuni: "Date inventate, pentru probă.", scadentaZile: 14, trimiteSPV: false });
    await cere("PUT", "/facturare/serie", { serie: "EX", tip: "factura", urmator: noi[0].numar, cifre: 4, implicita: true }); await cere("PUT", "/facturare/serie", { serie: "PRO", tip: "proforma", urmator: 1, cifre: 4, implicita: true }); await cere("PUT", "/facturare/serie", { serie: "CHI", tip: "chitanta", urmator: 1, cifre: 4, implicita: true });
    for (const f of noi) {
      const x = await cere("POST", "/facturi", { tip: "factura", emisa: f.emisa, scadenta: f.scadenta, client: CLIENTI[f.client], linii: [{ nume: f.ce, um: "buc", cant: 1000, pret: f.suma }], cheie: `exemplu-${f.document.slice(3)}` });
      if (f.platita) await cere("POST", `/facturi/${x.id}/incasare`, { data: f.platita, suma: f.suma, tip: "Ordin de plata", document: `OP ${f.numar}` });
    }
    await cere("POST", "/facturi", { tip: "proforma", client: CLIENTI[2], linii: [{ nume: "Refacerea site-ului", um: "buc", cant: 1000, pret: 1_150_000 }], cheie: "exemplu-proforma-1" });
  }
  if (await sql("SELECT 1 FROM evidente WHERE cont = ?", c.id).first()) return;
  // Documentele ultimelor cumpărături, ca să se vadă cum arată o cheltuială cu bonul lângă ea.
  const d = k.depozit(env), cu = op.map((o, i) => [i + 1, o]).filter(([, o]) => ["materiale", "servicii", "telefon"].includes(o.categorie)).slice(-4);
  for (const [id, o] of cu) {
    const b = pdfFactura({ tip: "factura", serie: o.document.split(" ")[0], numar: o.document.split(" ")[1], emisa: o.data, scadenta: o.data, furnizor: { denumire: / SRL$/.test(o.explicatie) ? o.explicatie : "Furnizor Exemplu SRL", cui: "", regCom: "", adresa: "Str. Exemplu 7", oras: "Oradea", judet: "Bihor", tara: "" }, client: { nume: "Ana Marin PFA", cui: EU.cui, regCom: "", adresa: "Str. Exemplu 1", oras: "Oradea", judet: "Bihor", tara: "" }, linii: [{ nume: o.explicatie, um: "buc", cant: 1000, pret: o.suma, valoare: o.suma }], total: o.suma, moneda: "RON", temei: "", mentiuni: "Document inventat, pentru probă." }, {});
    await d.pune(c.id, id, await k.cripteaza(env, c.id, b)); await sql("INSERT INTO documente (cont, id, tip, marime, amprenta) VALUES (?, ?, 'pdf', ?, ?) ON CONFLICT (cont, id) DO NOTHING", c.id, id, b.length, await k.sha(b)).run();
  }
  await sql("INSERT INTO evidente (cont, revizie, date, la) VALUES (?, 1, ?, ?) ON CONFLICT (cont) DO NOTHING", c.id, await k.cripteaza(env, c.id, await k.comprima(JSON.stringify(evidenta))), t).run();
}
