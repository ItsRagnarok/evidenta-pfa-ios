import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { formular, pdfDin } from "../src/formular.js";
import server from "../src/index.js";

// Pagini inventate, cu forma celor de la ANAF. Nicio cerere nu pleacă în afară.
const DIR = "https://static.anaf.ro/static/10/Anaf/Declaratii_R/", PDF = `${DIR}AplicatiiDec/D301_XML_proba.pdf`;
const pagina = `<table><tr><td><a href="${DIR}AplicatiiDec/structura.pdf" target="_blank" download>\n Anexa</a> valid&#259;ri</td>
  <td><p align="center"><a href="${DIR}AplicatiiDec/D301_proba.zip" target="_blank">\n\t\tsoft J*</a><br></td>
  <td><p style="width: 85px"><a href="${PDF}" target="_blank" download>\r\n\t\tsoft A</a><br><span>actualizat</span></p></td>
  <td><a href="${DIR}AplicatiiDec/D301_XML_vechi.pdf" download>soft A</a></td></tr></table>`;
let cereri, raspunde;
globalThis.fetch = async (url) => { cereri.push(String(url)); return raspunde(); };
const cache = () => { const m = new Map(); return { m, match: async (k) => m.get(k)?.clone(), put: async (k, r) => { m.set(k, r); } }; };
beforeEach(() => { cereri = []; raspunde = () => new Response(pagina); globalThis.caches = { default: cache() }; });
const cere = (cale, metoda = "GET") => server.fetch(new Request(`https://api.exemplu.ro${cale}`, { method: metoda }), {});

test("primul PDF soft A, ținut minte o zi, fără cont", async () => {
  for (let i = 0; i < 2; i++) { const r = await cere("/formular/301"); assert.equal(r.status, 302); assert.equal(r.headers.get("Location"), PDF); assert.equal(r.headers.get("Cache-Control"), "no-store"); }
  assert.deepEqual(cereri, [`${DIR}301.html`]); const [[, r]] = globalThis.caches.default.m; assert.equal(r.headers.get("Cache-Control"), "public, max-age=86400");
  await cere("/formular/390"); await cere("/formular/700"); assert.deepEqual(cereri.slice(1), [`${DIR}390.html`, `${DIR}700.html`]);
});
test("doar cele trei formulare, orice altceva e 404 și nu cheamă ANAF", async () => {
  for (const x of ["212", "0301", "301/", "301.html", "..%2F301", "constructor", "", "https://rau.ro"]) assert.equal((await cere(`/formular/${x}`)).status, 404, x);
  assert.equal((await cere("/formular/301", "POST")).status, 401); assert.deepEqual(cereri, []);
});
test("parametrii din adresă nu schimbă nimic", async () => { assert.equal((await cere("/formular/301?u=https://rau.ro")).headers.get("Location"), PDF); assert.deepEqual(cereri, [`${DIR}301.html`]); });
test("când ANAF nu răspunde sau pagina e alta, omul ajunge la pagina formularului, iar eșecul nu se ține minte", async () => {
  for (const f of [() => { throw new TypeError("fetch failed"); }, () => new Response("eroare", { status: 520 }), () => new Response("<html>întreținere</html>")]) { raspunde = f; const r = await cere("/formular/390"); assert.equal(r.status, 302); assert.equal(r.headers.get("Location"), `${DIR}390.html`); }
  assert.equal(globalThis.caches.default.m.size, 0); raspunde = () => new Response(pagina); assert.equal((await cere("/formular/390")).headers.get("Location"), PDF);
});
test("merge și fără cache sau cu el stricat", async () => {
  assert.equal((await formular("301", undefined)).headers.get("Location"), PDF); const rau = async () => { throw new Error("x"); };
  assert.equal((await formular("301", { match: rau, put: rau })).headers.get("Location"), PDF);
});
test("doar PDF-uri de la ANAF", () => {
  const a = (h) => pdfDin(`<a href="${h}">soft A</a>`, "301");
  for (const h of ["https://rau.ro/static/a.pdf", "http://static.anaf.ro/static/a.pdf", "https://static.anaf.ro.rau.ro/static/a.pdf", "https://static.anaf.ro@rau.ro/static/a.pdf", "https://x:y@static.anaf.ro/static/a.pdf", "//rau.ro/static/a.pdf", "javascript:alert(1)//a.pdf", `${DIR}a.zip`, "https://static.anaf.ro:8443/static/a.pdf"]) assert.equal(a(h), null, h);
  assert.equal(a("AplicatiiDec/b.pdf"), `${DIR}AplicatiiDec/b.pdf`); assert.equal(pdfDin(`<a class="x" href='${PDF}'><span>soft&nbsp;A</span></a>`, "301"), PDF); assert.equal(pdfDin(`<a href="${PDF}">soft Alt</a>`, "301"), null);
});
