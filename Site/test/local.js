// Pornește pe calculator site-ul întreg: paginile din <folder>, site-ul și serverul, cu Google, BNR și Oblio de probă.
import { createServer } from "node:http"; import { createRequire } from "node:module"; import { readFileSync, existsSync, statSync } from "node:fs"; import { join, extname } from "node:path"; import { pathToFileURL } from "node:url";
import site from "../worker.js"; import server from "../../Server/src/index.js";
const { Miniflare } = await import(pathToFileURL(createRequire(new URL("../../Server/package.json", import.meta.url)).resolve("miniflare")));
const dosar = process.argv[2], CLIENT = "proba.apps.googleusercontent.com";
const chei = await crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"]);
const jwk = { ...(await crypto.subtle.exportKey("jwk", chei.publicKey)), kid: "proba" };
const b64 = (x) => Buffer.from(typeof x === "string" ? x : JSON.stringify(x)).toString("base64url");
const bilet = async (email) => { const c = `${b64({ alg: "RS256", kid: "proba" })}.${b64({ iss: "https://accounts.google.com", aud: CLIENT, sub: "g-" + email, email, email_verified: true, exp: Date.now() / 1000 + 3000, jti: Math.random() })}`; return `${c}.${Buffer.from(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", chei.privateKey, Buffer.from(c))).toString("base64url")}`; };
const inapoi = globalThis.fetch;
export const cereri = [];
const factura = (id, name, total, dueDate, collects, issueDate = "2026-12-04") => ({ id, seriesName: "AM", number: id.padStart(4, "0"), currency: "RON", canceled: "0", draft: "0", issueDate, dueDate, total, link: `https://www.oblio.eu/utils/show_file/?id=${id}`, einvoiceStatus: { text: "Netrimisă", sent: false, code: -1 }, client: { name }, collects });
const facturi = [{ ...factura("9", "Client din Oblio", "1500.5000", "2026-11-12", [{ issueDate: "2026-11-05", type: "Ordin de plata", number: "1", value: "1500.50" }], "2026-11-02"), number: "7", einvoiceStatus: { text: "ok", sent: true, code: 1 } },
  factura("14", "Studio Nord", "5200.0000", "2026-12-18", []), factura("15", "Atelier Brad", "4000.0000", "2027-01-05", []), factura("16", "Casa Lemn", "3200.0000", "2027-01-12", [])], emise = new Map();
let numar = 17;
globalThis.fetch = async (a, o) => {
  const u = String(a.url ?? a);
  if (u.startsWith("https://www.googleapis.com/oauth2/v3/certs")) return Response.json({ keys: [jwk] });
  if (u.startsWith("https://curs.bnr.ro/")) { const an = new Date().getFullYear(); return new Response(`<DataSet><Cube date="${an}-01-05"><Rate currency="EUR">5.0912</Rate></Cube><Cube date="${an}-12-18"><Rate currency="EUR">5.1000</Rate><Rate currency="USD">4.4000</Rate></Cube></DataSet>`); }
  if (u.startsWith("https://www.oblio.eu/api/")) {
    const c = u.slice(25); cereri.push(c);
    if (c === "authorize/token") return String(o.body).includes("client_secret=buna") ? Response.json({ access_token: "tok" }) : Response.json({}, { status: 400 });
    if (o.headers.Authorization !== "Bearer tok") return Response.json({}, { status: 401 });
    if (c === "nomenclature/companies") return Response.json({ status: 200, data: [{ cif: "12345674", company: "Ana Marin" }] });
    const q = new URLSearchParams(c.split("?")[1] ?? ""), bun = (data) => Response.json({ status: 200, data }), rau = (m) => Response.json({ status: 400, statusMessage: m }, { status: 400 });
    if (c.startsWith("nomenclature/series")) return bun([{ type: "Proforma", name: "PR", next: "1", default: true }, { type: "Factura", name: "AM", next: String(numar).padStart(4, "0"), default: true }]);
    if (c.startsWith("nomenclature/clients")) return bun([{ cif: "RO12345674", name: "Studio Nord", state: "Cluj", city: "Cluj-Napoca", address: "Strada Lungă 1", email: "contact@exemplu.ro" }, { cif: "", name: "Atelier Brad", state: "Brașov", city: "Brașov", address: "Strada Scurtă 2" }]);
    if (c.startsWith("docs/invoice/list")) return bun(facturi.filter((f) => !q.has("number") || (f.seriesName === q.get("seriesName") && f.number === q.get("number"))));
    if (c === "docs/invoice" && o.method === "POST") {
      const x = JSON.parse(o.body); cereri.push(x);
      if (x.products[0].name === "refuza") return rau("Seria nu este <b>activă</b>.");
      const vechi = emise.get(x.idempotencyKey);
      const f = vechi ?? { ...factura(String(100 + numar), x.client.name, x.products[0].price.toFixed(4), x.dueDate, []), number: String(numar++).padStart(4, "0"), issueDate: x.issueDate, seriesName: x.seriesName };
      if (!vechi) { emise.set(x.idempotencyKey, f); facturi.push(f); }
      if (x.products[0].name === "pica" && !vechi) return new Response("", { status: 504 });
      return bun({ seriesName: f.seriesName, number: f.number, link: f.link });
    }
    const y = new URLSearchParams(String(o.body)), f = facturi.find((z) => z.seriesName === y.get("seriesName") && z.number === y.get("number"));
    if (!f) return rau("Factura nu există.");
    if (c === "docs/einvoice") { cereri.push("spv " + f.number); f.einvoiceStatus = { text: "Trimisă", sent: true, code: 0 }; return bun(f.einvoiceStatus); }
    if (c === "docs/invoice/collect" && o.method === "PUT") { cereri.push(Object.fromEntries(y)); f.collects.push({ issueDate: y.get("collect[issueDate]"), type: y.get("collect[type]"), number: y.get("collect[documentNumber]"), value: Number(y.get("collect[value]")) }); return bun({ seriesName: f.seriesName, number: f.number, collects: f.collects }); }
    return rau("Cerere necunoscută.");
  }
  return inapoi(a, o);
};
const mf = new Miniflare({ modules: true, script: "export default { fetch() { return new Response() } }", compatibilityDate: "2026-06-01", d1Databases: ["DB"] });
const env = { DB: (await mf.getBindings()).DB, EMAIL: { send: async () => {} }, CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", GOOGLE_CLIENT: CLIENT };
for (const s of readFileSync(new URL("../../Server/schema.sql", import.meta.url), "utf8").replace(/--.*$/gm, "").split(";").filter((x) => x.trim())) await env.DB.prepare(s).run();
const TIP = { ".html": "text/html; charset=utf-8", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".json": "application/json" };
const ASSETS = { fetch: async (c) => {
  let p = decodeURIComponent(new URL(c.url).pathname); if (p === "/app") return Response.redirect(new URL("/app/", c.url), 308);
  if (p.endsWith("/")) p += "index.html"; else if (!extname(p)) p += ".html";
  const f = join(dosar, p), da = existsSync(f) && statSync(f).isFile();
  return new Response(readFileSync(da ? f : join(dosar, "404.html")), { status: da ? 200 : 404, headers: { "Content-Type": TIP[extname(da ? f : ".html")] ?? "application/octet-stream" } });
} };
const mediu = { ASSETS, API: { fetch: (r) => server.fetch(r, env) } };
createServer(async (q, r) => {
  const buc = []; for await (const x of q) buc.push(x);
  const corp = Buffer.concat(buc), u = new URL(q.url, `http://${q.headers.host}`);
  let a;
  try {
    if (u.pathname === "/test/bilet") a = new Response(await bilet(u.searchParams.get("email")));
    else if (u.pathname === "/test/expira") { await env.DB.prepare("UPDATE conturi SET proba_pana = 1").run(); a = new Response("ok"); }
    else if (u.pathname === "/test/oblio") a = Response.json(cereri);
    else a = await site.fetch(new Request(u, { method: q.method, headers: q.headers, body: corp.length ? corp : undefined }), mediu);
  } catch (e) { console.error(e); a = new Response("eroare", { status: 500 }); }
  const h = Object.fromEntries([...a.headers].filter(([k]) => k !== "set-cookie")), k = a.headers.getSetCookie(); if (k.length) h["set-cookie"] = k;
  r.writeHead(a.status, h); r.end(Buffer.from(await a.arrayBuffer()));
}).listen(Number(process.argv[3] ?? 0), "127.0.0.1", function () { console.log(`PORT ${this.address().port}`); });
