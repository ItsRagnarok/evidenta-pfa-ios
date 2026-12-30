// Cum arată facturile: cinci modele, fiecare în culoarea aleasă de om, cu sau fără siglă.
import { A4, Pdf, pesteCuloare } from "./pdf.js";

export const MODELE = [{ cheie: "clasic", nume: "Clasic" }, { cheie: "modern", nume: "Modern" }, { cheie: "lateral", nume: "Lateral" }, { cheie: "minimal", nume: "Minimal" }, { cheie: "compact", nume: "Compact" }];
export const CULORI = ["#2337e0", "#11132b", "#0f766e", "#15803d", "#b45309", "#b91c1c", "#7e22ce", "#be185d"];
export const TITLURI = { factura: "Factură", proforma: "Factură proformă", storno: "Factură de storno", chitanta: "Chitanță" };
const NEGRU = "#11132b", GRI = "#5f6070", LINIE = "#d9d9de";

export const suma = (b) => `${b < 0 ? "−" : ""}${Math.floor(Math.abs(b) / 100).toString().replace(/\B(?=(\d{3})+$)/g, ".")},${String(Math.abs(b) % 100).padStart(2, "0")}`;
export const cantitate = (m) => { const a = Math.abs(m), z = String(a % 1000).padStart(3, "0").replace(/0+$/, ""); return `${m < 0 ? "−" : ""}${Math.floor(a / 1000).toString().replace(/\B(?=(\d{3})+$)/g, ".")}${z ? `,${z}` : ""}`; };
export const data = (z) => `${z.slice(8)}.${z.slice(5, 7)}.${z.slice(0, 4)}`;
const moneda = (d) => d.moneda === "RON" ? "lei" : d.moneda;

const UNITATI = ["", "unu", "doi", "trei", "patru", "cinci", "șase", "șapte", "opt", "nouă", "zece", "unsprezece", "doisprezece", "treisprezece", "paisprezece", "cincisprezece", "șaisprezece", "șaptesprezece", "optsprezece", "nouăsprezece"];
/** Un număr sub o mie, în litere. La feminin: „una”, „două”. */
function subMie(x, fem) {
  const s = Math.floor(x / 100), r = x % 100, z = Math.floor(r / 10), u = r % 10, p = [], un = (k) => fem && k === 1 ? "una" : fem && k === 2 ? "două" : fem && k === 12 ? "douăsprezece" : UNITATI[k];
  if (s) p.push(s === 1 ? "o sută" : `${s === 2 ? "două" : UNITATI[s]} sute`);
  if (r) p.push(r < 20 ? un(r) : `${{ 2: "două", 6: "șai" }[z] ?? UNITATI[z]}zeci${u ? ` și ${un(u)}` : ""}`);
  return p.join(" ");
}
export function inLitere(b) {
  const l = Math.floor(b / 100), bani = b % 100, p = [], de = (x) => x % 100 >= 20 || x % 100 === 0 && x > 0 ? " de" : "";
  const mil = Math.floor(l / 1e6), mii = Math.floor(l / 1000) % 1000, r = l % 1000;
  if (mil) p.push(mil === 1 ? "un milion" : `${subMie(mil, true)}${de(mil)} milioane`); if (mii) p.push(mii === 1 ? "o mie" : `${subMie(mii, true)}${de(mii)} mii`); if (r) p.push(subMie(r));
  const lei = l === 0 ? "zero lei" : l === 1 ? "un leu" : `${p.join(" ")}${de(l)} lei`;
  return bani ? `${lei} și ${bani === 1 ? "un ban" : `${subMie(bani)}${de(bani)} bani`}` : lei;
}

const parte = (p, cuContact) => [p.cui && `CUI ${p.cui}`, p.regCom && `Reg. Com. ${p.regCom}`, p.adresa, [p.oras, p.judet].filter(Boolean).join(", "), p.tara && p.tara !== "România" ? p.tara : "", ...(cuContact ? [p.iban && `IBAN ${p.iban}`, p.banca, p.telefon && `Tel. ${p.telefon}`, p.email] : [])].filter(Boolean);

/** Tabelul de produse, întins pe câte pagini e nevoie. Întoarce unde s-a oprit. */
function tabel(p, d, x, l, y, s) {
  const m = s.m ?? 9.5, ingust = l < 400, col = [["Denumire", 0], ["U.M.", ingust ? 32 : 44], ["Cant.", ingust ? 36 : 52], [ingust ? "Preț" : "Preț unitar", ingust ? 58 : 82], ["Valoare", ingust ? 64 : 86]], fix = col.reduce((t, c) => t + c[1], 0), nr = ingust ? 18 : 26, lat = col.map((c) => c[1] || l - fix - nr), jos = A4.h - 70;
  const cap = () => { const h = m * 2.3; if (s.fond) p.cutie(x, y, l, h, s.fond, s.raza ?? 0); const c = s.fond ? pesteCuloare(s.fond) : s.cap ?? GRI; let q = x + (s.margine ?? 8); p.text(q, y + h * .64, "Nr.", { m: m - .8, gros: true, c }); q = x + nr; col.forEach(([t], i) => { i ? p.text(q + lat[i] - (s.margine ?? 8), y + h * .64, t, { m: m - .8, gros: true, c, dr: true }) : p.text(q, y + h * .64, t, { m: m - .8, gros: true, c }); q += lat[i]; }); y += h; if (!s.fond) p.linie(x, y, x + l, y, s.linieCap ?? NEGRU, 1); };
  cap();
  d.linii.forEach((r, i) => {
    const t = p.randuri(r.nume, m, lat[0] - 10), h = Math.max(m * 2.3, t.length * m * 1.35 + m * .95); if (y + h > jos) { p.pagina(); s.pagina?.(); y = 50; cap(); }
    if (s.dungi && i % 2) p.cutie(x, y, l, h, "#f6f6f9"); const b = y + m * 1.45; p.text(x + (s.margine ?? 8), b, String(i + 1), { m, c: GRI }); t.forEach((k, j) => p.text(x + nr, b + j * m * 1.35, k, { m }));
    let q = x + nr + lat[0]; [r.um || "buc", cantitate(r.cant), suma(r.pret), suma(r.valoare)].forEach((v, j) => { q += lat[j + 1]; p.text(q - (s.margine ?? 8), b, v, { m, dr: true, gros: j === 3 }); }); y += h; if (s.linii !== false) p.linie(x, y, x + l, y, LINIE, .6);
  });
  return y;
}
/** Dacă nu mai încape blocul, trece pe altă pagină. */
const loc = (p, y, h, s) => { if (y + h <= A4.h - 60) return y; p.pagina(); s?.pagina?.(); return 60; };
function subsol(p, d, x, l) {
  p.pagini.forEach((c, i) => { p.c = c; p.text(x, A4.h - 28, `${TITLURI[d.tip]} ${d.serie} ${d.numar}`, { m: 7.5, c: GRI }); p.text(x + l, A4.h - 28, `${p.pagini.length > 1 ? `Pagina ${i + 1} din ${p.pagini.length}. ` : ""}Făcută în ȚinCont`, { m: 7.5, c: GRI, dr: true }); });
}
const note = (d) => [d.referinta && `Stornează factura ${d.referinta}.`, d.curs && `Curs BNR: 1 ${d.moneda} = ${String(d.curs).replace(".", ",")} lei. Total în lei: ${suma(d.totalLei)}.`, d.tip === "proforma" ? "Aceasta este o ofertă de plată, nu o factură fiscală." : d.temei, d.mentiuni].filter(Boolean);
const etichetaTotal = (d) => d.tip === "storno" ? "Total stornat" : "Total de plată";
const randData = (d) => [["Emisă la", data(d.emisa)], ...(d.livrare && d.livrare !== d.emisa ? [["Livrare", data(d.livrare)]] : []), ...(d.scadenta && d.tip !== "storno" ? [["Scadentă la", data(d.scadenta)]] : [])];

const DESENE = {
  clasic(p, d, s) {
    const x = 44, l = A4.l - 88; let y = 50; const z = s.logo ? p.poza(s.logo, x, y, 150, 56) : { h: 0 }; if (!z.h) p.bloc(x, y + 14, d.furnizor.denumire, 250, { m: 15, gros: true, rand: 19 });
    p.text(x + l, y + 18, TITLURI[d.tip], { m: 22, gros: true, c: s.culoare, dr: true }); p.text(x + l, y + 36, `Seria ${d.serie} nr. ${d.numar}`, { m: 11, gros: true, dr: true }); let q = y + 52; for (const [a, b] of randData(d)) { p.text(x + l, q, `${a} ${b}`, { m: 9.5, c: GRI, dr: true }); q += 13.5; }
    y = Math.max(y + 74, q + 10); p.linie(x, y, x + l, y, s.culoare, 1.5); y += 22; const j = l / 2 - 14; let a = y, b = y;
    for (const [t, f, k, ic] of [["Furnizor", d.furnizor, x, 0], ["Client", { ...d.client, denumire: d.client.nume }, x + l / 2 + 14, 1]]) { let v = y; p.text(k, v, t, { m: 8.5, c: s.culoare, gros: true }); v = p.bloc(k, v + 16, f.denumire, j, { m: 11.5, gros: true, rand: 15 }); for (const r of parte(f, !ic)) v = p.bloc(k, v, r, j, { m: 9, c: GRI, rand: 12.8 }); ic ? b = v : a = v; }
    y = tabel(p, d, x, l, Math.max(a, b) + 14, { fond: s.culoare, dungi: true }) + 14; y = loc(p, y, 80); p.cutie(x + l - 230, y, 230, 42, "#f1f2f6", 6); p.text(x + l - 216, y + 26, etichetaTotal(d), { m: 11 }); p.text(x + l - 14, y + 27, `${suma(d.total)} ${moneda(d)}`, { m: 15, gros: true, dr: true, c: s.culoare }); y += 66;
    for (const t of note(d)) { y = loc(p, y, 30); y = p.bloc(x, y, t, l, { m: 9, c: GRI }) + 4; } subsol(p, d, x, l);
  },
  modern(p, d, s) {
    const x = 44, l = A4.l - 88, c = pesteCuloare(s.culoare); p.cutie(0, 0, A4.l, 150, s.culoare); const z = s.logo ? (p.cutie(x, 34, 96, 56, "#ffffff", 10), p.poza(s.logo, x + 8, 41, 80, 42)) : { h: 0 }; p.text(z.h ? x + 112 : x, 62, TITLURI[d.tip], { m: 27, gros: true, c }); p.text(z.h ? x + 112 : x, 82, `${d.serie} ${d.numar}`, { m: 13, c });
    p.text(x + l, 56, etichetaTotal(d), { m: 9.5, c, dr: true }); p.text(x + l, 82, `${suma(d.total)} ${moneda(d)}`, { m: 23, gros: true, c, dr: true }); let q = x; for (const [a, b] of randData(d)) { p.text(q, 116, a, { m: 8.5, c }); p.text(q, 130, b, { m: 10.5, gros: true, c }); q += 110; }
    let y = 184; const j = l / 2 - 14; let jos = y; [["De la", d.furnizor, x, true], ["Pentru", { ...d.client, denumire: d.client.nume }, x + l / 2 + 14, false]].forEach(([t, f, k, ct]) => { let v = y; p.text(k, v, t, { m: 9, c: GRI }); v = p.bloc(k, v + 18, f.denumire, j, { m: 13, gros: true, rand: 16.5 }); for (const r of parte(f, ct)) v = p.bloc(k, v, r, j, { m: 9, c: GRI, rand: 13 }); jos = Math.max(jos, v); });
    y = tabel(p, d, x, l, jos + 18, { cap: s.culoare, linieCap: s.culoare, margine: 2 }) + 24; y = loc(p, y, 70); p.text(x + l, y, `${suma(d.total)} ${moneda(d)}`, { m: 18, gros: true, dr: true }); p.text(x + l - p.latime(`${suma(d.total)} ${moneda(d)}`, 18, true) - 16, y, etichetaTotal(d), { m: 10.5, c: GRI, dr: true }); y += 36;
    for (const t of note(d)) { y = loc(p, y, 30); y = p.bloc(x, y, t, l, { m: 9, c: GRI }) + 4; } subsol(p, d, x, l);
  },
  lateral(p, d, s) {
    const W = 178, x = W + 28, l = A4.l - x - 36, c = pesteCuloare(s.culoare), st = { pagina: () => p.cutie(0, 0, 14, A4.h, s.culoare) }; p.cutie(0, 0, W, A4.h, s.culoare); let v = 48; if (s.logo) { p.cutie(24, 40, W - 48, 66, "#ffffff", 10); p.poza(s.logo, 34, 48, W - 68, 50); v = 136; }
    v = p.bloc(24, v + 6, d.furnizor.denumire, W - 44, { m: 13, gros: true, c, rand: 17 }) + 8; for (const r of parte(d.furnizor, true)) v = p.bloc(24, v, r, W - 44, { m: 8.5, c, rand: 12.5 }) + 2;
    let y = 62; p.text(x, y, TITLURI[d.tip], { m: TITLURI[d.tip].length > 10 ? 21 : 27, gros: true, c: s.culoare }); y = 82; p.text(x, y, `Seria ${d.serie} nr. ${d.numar}`, { m: 11.5, gros: true }); y = 112; let q = x; for (const [a, b] of randData(d)) { p.text(q, y, a, { m: 8.5, c: GRI }); p.text(q, y + 14, b, { m: 10.5, gros: true }); q += 100; }
    y = 156; p.text(x, y, "Client", { m: 8.5, c: GRI }); y = p.bloc(x, y + 17, d.client.nume, l, { m: 13, gros: true, rand: 16.5 }); for (const r of parte(d.client)) y = p.bloc(x, y, r, l, { m: 9, c: GRI, rand: 13 });
    y = tabel(p, d, x, l, y + 16, { m: 8.6, cap: s.culoare, linieCap: s.culoare, margine: 1, ...st }) + 18; y = loc(p, y, 80, st); p.cutie(x, y, l, 48, s.culoare, 8); p.text(x + 16, y + 29, etichetaTotal(d), { m: 11, c }); p.text(x + l - 16, y + 31, `${suma(d.total)} ${moneda(d)}`, { m: 18, gros: true, c, dr: true }); y += 72;
    for (const t of note(d)) { y = loc(p, y, 30, st); y = p.bloc(x, y, t, l, { m: 8.8, c: GRI }) + 4; } subsol(p, d, x, l);
  },
  minimal(p, d, s) {
    const x = 64, l = A4.l - 128; let y = 76; if (s.logo) p.poza(s.logo, x + l, y - 24, 130, 50, true); p.text(x, y, TITLURI[d.tip], { m: 15, gros: true }); p.text(x, y + 19, `${d.serie} ${d.numar}`, { m: 11, c: GRI }); y = 142; let q = x; for (const [a, b] of randData(d)) { p.text(q, y, a, { m: 8.5, c: GRI }); p.text(q, y + 15, b, { m: 10 }); q += 116; }
    y = 196; const j = l / 2 - 16; let jos = y; [["Furnizor", d.furnizor, x, true], ["Client", { ...d.client, denumire: d.client.nume }, x + l / 2 + 16, false]].forEach(([t, f, k, ct]) => { let v = y; p.text(k, v, t, { m: 8.5, c: GRI }); v = p.bloc(k, v + 17, f.denumire, j, { m: 10.5, gros: true, rand: 15 }); for (const r of parte(f, ct)) v = p.bloc(k, v, r, j, { m: 9, c: GRI, rand: 13.5 }); jos = Math.max(jos, v); });
    y = tabel(p, d, x, l, jos + 26, { margine: 0, linieCap: LINIE }) + 44; y = loc(p, y, 90); p.text(x + l, y - 14, etichetaTotal(d), { m: 9, c: GRI, dr: true }); p.text(x + l, y + 17, `${suma(d.total)} ${moneda(d)}`, { m: 28, gros: true, c: s.culoare, dr: true }); y += 58;
    for (const t of note(d)) { y = loc(p, y, 30); y = p.bloc(x, y, t, l, { m: 8.8, c: GRI }) + 4; } subsol(p, d, x, l);
  },
  compact(p, d, s) {
    const x = 32, l = A4.l - 64, j = l / 2; let y = 32; p.text(x + l / 2, y + 16, TITLURI[d.tip], { m: 17, gros: true, mijloc: true, c: s.culoare }); p.text(x + l / 2, y + 31, `Seria ${d.serie} nr. ${d.numar}. ${randData(d).map(([a, b]) => `${a} ${b}`).join(". ")}.`, { m: 9, mijloc: true }); y += 44; const sus = y; let jos = y;
    [["Furnizor", d.furnizor, x, true], ["Client", { ...d.client, denumire: d.client.nume }, x + j, false]].forEach(([t, f, k, ct]) => { let v = y + 14; p.text(k + 9, v, t, { m: 7.5, gros: true, c: s.culoare }); if (ct && s.logo) p.poza(s.logo, k + j - 9, y + 8, 80, 30, true); v = p.bloc(k + 9, v + 13, f.denumire, j - (ct && s.logo ? 100 : 18), { m: 10, gros: true, rand: 12.5 }); for (const r of parte(f, ct)) v = p.bloc(k + 9, v, r, j - 18, { m: 8, rand: 10.6 }); jos = Math.max(jos, v); });
    p.chenar(x, sus, l, jos - sus, "#9a9aa3"); p.linie(x + j, sus, x + j, jos, "#9a9aa3"); y = tabel(p, d, x, l, jos + 8, { m: 8.2, fond: s.culoare, margine: 6 }) + 8; y = loc(p, y, 60); p.chenar(x, y, l, 26, "#9a9aa3"); p.text(x + 9, y + 17, etichetaTotal(d), { m: 10, gros: true }); p.text(x + l - 9, y + 17.500, `${suma(d.total)} ${moneda(d)}`, { m: 12.5, gros: true, dr: true }); y += 42;
    for (const t of note(d)) { y = loc(p, y, 26); y = p.bloc(x, y, t, l, { m: 8, c: GRI }) + 3; } subsol(p, d, x, l);
  },
  chitanta(p, d, s) {
    const x = 44, l = A4.l - 88; let y = 50; if (s.logo) p.poza(s.logo, x, y, 120, 46); else p.bloc(x, y + 14, d.furnizor.denumire, 260, { m: 14, gros: true, rand: 18 }); p.text(x + l, y + 18, TITLURI.chitanta, { m: 22, gros: true, c: s.culoare, dr: true }); p.text(x + l, y + 36, `Seria ${d.serie} nr. ${d.numar}`, { m: 11, gros: true, dr: true }); p.text(x + l, y + 51, `Data ${data(d.emisa)}`, { m: 9.5, c: GRI, dr: true });
    y = 116; for (const r of [d.furnizor.denumire, ...parte(d.furnizor)]) y = p.bloc(x, y, r, 280, { m: 9, c: GRI, rand: 12.8 }); y += 12; p.linie(x, y, x + l, y, s.culoare, 1.5); y += 26;
    for (const [a, b] of [["Am primit de la", d.client.nume], ["Date client", parte(d.client).join(", ")], ["Suma", `${suma(d.total)} lei`], ["Adică", inLitere(d.total)], ["Reprezentând", d.pentru]]) { if (!b) continue; p.text(x, y, a, { m: 9.5, c: GRI }); y = p.bloc(x + 110, y, b, l - 110, { m: a === "Suma" ? 15 : 11, gros: a !== "Date client" && a !== "Adică", rand: 16 }) + 8; }
    y += 14; p.text(x + l, y, "Casier, semnătura", { m: 9, c: GRI, dr: true }); p.linie(x + l - 150, y + 36, x + l, y + 36); subsol(p, d, x, l);
  },
};
/** PDF-ul unui document. Stilul are model, culoare și, dacă e, sigla JPEG. */
export function pdfFactura(d, stil = {}) {
  const p = new Pdf().pagina(), s = { culoare: /^#[0-9a-f]{6}$/i.test(stil.culoare ?? "") ? stil.culoare : CULORI[0], logo: stil.logo };
  (d.tip === "chitanta" ? DESENE.chitanta : DESENE[stil.model] ?? DESENE.clasic)(p, d, s); return p.gata(`${TITLURI[d.tip]} ${d.serie} ${d.numar}`, d.furnizor.denumire);
}
