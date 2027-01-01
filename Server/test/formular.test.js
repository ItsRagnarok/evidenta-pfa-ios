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
const FISIER = "%PDF-1.7\n" + "x".repeat(5000);
let cereri, raspunde, pdf;
globalThis.fetch = async (url) => { cereri.push(String(url)); return String(url).endsWith(".pdf") ? pdf() : raspunde(); };
const cache = () => { const m = new Map(); return { m, match: async (k) => m.get(k)?.clone(), put: async (k, r) => { m.set(k, r); } }; };
beforeEach(() => { cereri = []; raspunde = () => new Response(pagina); pdf = () => new Response(FISIER); globalThis.caches = { default: cache() }; });
const cere = (cale, metoda = "GET") => server.fetch(new Request(`https://api.exemplu.ro${cale}`, { method: metoda }), {});
const eFisier = async (r, nr) => { assert.equal(r.status, 200); assert.equal(r.headers.get("Content-Type"), "application/pdf"); assert.equal(r.headers.get("Content-Disposition"), `attachment; filename="D${nr}.pdf"`); assert.equal(r.headers.get("X-Content-Type-Options"), "nosniff"); assert.equal(await r.text(), FISIER); };
const eDrum = (r, unde) => { assert.equal(r.status, 302); assert.equal(r.headers.get("Location"), unde); assert.equal(r.headers.get("Cache-Control"), "no-store"); assert.equal(globalThis.caches.default.m.size, 0, "un eșec nu se ține minte"); };

test("primul PDF soft A, ca descărcare, ținut minte o zi, fără cont", async () => {
  for (let i = 0; i < 2; i++) await eFisier(await cere("/formular/301"), "301");
  assert.deepEqual(cereri, [`${DIR}301.html`, PDF]); const [[, r]] = globalThis.caches.default.m; assert.equal(r.headers.get("Cache-Control"), "public, max-age=86400");
  await eFisier(await cere("/formular/390"), "390"); await eFisier(await cere("/formular/700"), "700"); assert.deepEqual(cereri.filter((x) => x.endsWith(".html")), ["301", "390", "700"].map((n) => `${DIR}${n}.html`));
});
test("doar cele trei formulare, orice altceva e 404 și nu cheamă ANAF", async () => {
  for (const x of ["212", "0301", "301/", "301.html", "..%2F301", "constructor", "", "https://rau.ro"]) assert.equal((await cere(`/formular/${x}`)).status, 404, x);
  assert.equal((await cere("/formular/301", "POST")).status, 401); assert.deepEqual(cereri, []);
});
test("parametrii din adresă nu schimbă nimic", async () => { await eFisier(await cere("/formular/301?u=https://rau.ro"), "301"); assert.deepEqual(cereri, [`${DIR}301.html`, PDF]); });
test("când ANAF nu răspunde sau pagina e alta, omul ajunge la pagina formularului", async () => {
  for (const f of [() => { throw new TypeError("fetch failed"); }, () => new Response("eroare", { status: 520 }), () => new Response("<html>întreținere</html>")]) { raspunde = f; eDrum(await cere("/formular/390"), `${DIR}390.html`); }
  raspunde = () => new Response(pagina); await eFisier(await cere("/formular/390"), "390");
});
test("când fișierul nu vine, e prea mare sau nu e PDF, omul e trimis direct la el", async () => {
  const mare = () => new ReadableStream({ start(c) { c.enqueue(new TextEncoder().encode("%PDF-")); for (let i = 0; i < 6; i++) c.enqueue(new Uint8Array(1_000_000)); c.close(); } });
  for (const f of [() => { throw new TypeError("fetch failed"); }, () => new Response("eroare", { status: 503 }), () => new Response(null, { status: 302, headers: { Location: "https://rau.ro/a.pdf" } }), () => new Response("<html>întreținere</html>"), () => new Response("%PDF-", { headers: { "Content-Length": "90000000" } }), () => new Response(mare())]) { pdf = f; eDrum(await cere("/formular/301"), PDF); }
  assert(cereri.every((x) => x.startsWith("https://static.anaf.ro/"))); pdf = () => new Response(FISIER); await eFisier(await cere("/formular/301"), "301");
});
test("merge și fără cache sau cu el stricat", async () => {
  await eFisier(await formular("301", undefined), "301"); const rau = async () => { throw new Error("x"); }; await eFisier(await formular("301", { match: rau, put: rau }), "301");
});
test("doar PDF-uri de la ANAF", () => {
  const a = (h) => pdfDin(`<a href="${h}">soft A</a>`, "301");
  for (const h of ["https://rau.ro/static/a.pdf", "http://static.anaf.ro/static/a.pdf", "https://static.anaf.ro.rau.ro/static/a.pdf", "https://static.anaf.ro@rau.ro/static/a.pdf", "https://x:y@static.anaf.ro/static/a.pdf", "//rau.ro/static/a.pdf", "javascript:alert(1)//a.pdf", `${DIR}a.zip`, "https://static.anaf.ro:8443/static/a.pdf"]) assert.equal(a(h), null, h);
  assert.equal(a("AplicatiiDec/b.pdf"), `${DIR}AplicatiiDec/b.pdf`); assert.equal(pdfDin(`<a class="x" href='${PDF}'><span>soft&nbsp;A</span></a>`, "301"), PDF); assert.equal(pdfDin(`<a href="${PDF}">soft Alt</a>`, "301"), null);
});
