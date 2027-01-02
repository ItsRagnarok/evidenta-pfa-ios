// Pornește pe calculator site-ul întreg: paginile din <folder>, site-ul și serverul, cu Google, BNR și Oblio de probă.
import "./ziua.cjs";
import { createServer } from "node:http"; import { createRequire } from "node:module"; import { readFileSync, existsSync, statSync } from "node:fs"; import { join, extname } from "node:path"; import { pathToFileURL } from "node:url";
import site from "../worker.js"; import server from "../../Server/src/index.js";
import { anafDeProba } from "../../Server/test/furnizori.js";
const { Miniflare } = await import(pathToFileURL(createRequire(new URL("../../Server/package.json", import.meta.url)).resolve("miniflare")));
const dosar = process.argv[2], CLIENT = "proba.apps.googleusercontent.com";
const chei = await crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"]);
const jwk = { ...(await crypto.subtle.exportKey("jwk", chei.publicKey)), kid: "proba" };
const b64 = (x) => Buffer.from(typeof x === "string" ? x : JSON.stringify(x)).toString("base64url");
const bilet = async (email) => { const c = `${b64({ alg: "RS256", kid: "proba" })}.${b64({ iss: "https://accounts.google.com", aud: CLIENT, sub: "g-" + email, email, email_verified: true, exp: Date.now() / 1000 + 3000, jti: Math.random() })}`; return `${c}.${Buffer.from(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", chei.privateKey, Buffer.from(c))).toString("base64url")}`; };
const inapoi = globalThis.fetch;
export const cereri = [];
let vizite = 0; // de câte ori s-a deschis pagina de plată
const sesiuni = new Map(), abonamente = new Map(), facturiStripe = new Map(), acum = () => Math.floor(Date.now() / 1000);
/** Omul a pus cardul pe pagina de probă. */
function platit(s, refuza) {
  const y = sesiuni.get(s), id = "sub_" + s, t = acum(), proba = !!y["subscription_data[trial_period_days]"], pana = t + (proba ? 1 : 365) * 86400;
  abonamente.set(id, { id, refuza, customer: "cus_1", status: proba ? "trialing" : "active", start_date: t, trial_end: proba ? pana : null, latest_invoice: "in_" + s, metadata: { cont: y["subscription_data[metadata][cont]"] }, items: { data: [{ price: { id: y["line_items[0][price]"] }, current_period_start: t, current_period_end: pana }] } });
  facturiStripe.set("in_" + s, { status: "paid", amount_due: 0 });
}
/** Trec cele 24 de ore: Stripe pune abonamentele pe activ și ne anunță. */
async function trec24() {
  for (const a of abonamente.values()) if (a.status === "trialing") {
    const r = a.items.data[0]; a.status = a.cancel_at_period_end ? "canceled" : "active"; a.trial_end = r.current_period_start = acum() - 1; r.current_period_end = acum() + 365 * 86400; if (a.status === "active") facturiStripe.set(a.latest_invoice, { status: "draft", amount_due: 1 });
    const b = JSON.stringify({ type: "customer.subscription.updated", data: { object: { id: a.id, status: a.status }, previous_attributes: { status: "trialing" } } }), t = acum(), { createHmac } = await import("node:crypto");
    await server.fetch(new Request("http://x/stripe", { method: "POST", body: b, headers: { "Stripe-Signature": `t=${t},v1=${createHmac("sha256", "whsec").update(`${t}.${b}`).digest("hex")}` } }), env);
  }
}
const factura = (id, name, total, dueDate, collects, issueDate = "2026-12-04") => ({ id, seriesName: "AM", number: id.padStart(4, "0"), currency: "RON", canceled: "0", draft: "0", issueDate, dueDate, total, link: `https://www.oblio.eu/utils/show_file/?id=${id}`, einvoiceStatus: { text: "Netrimisă", sent: false, code: -1 }, client: { name }, collects });
const facturi = [{ ...factura("9", "Client din Oblio", "1500.5000", "2026-11-12", [{ issueDate: "2026-11-05", type: "Ordin de plata", number: "1", value: "1500.50" }], "2026-11-02"), number: "7", einvoiceStatus: { text: "ok", sent: true, code: 1 } },
  factura("14", "Studio Nord", "5200.0000", "2026-12-18", []), factura("15", "Atelier Brad", "4000.0000", "2027-01-05", []), factura("16", "Casa Lemn", "3200.0000", "2027-01-12", [])], emise = new Map();
let numar = 17, email;
const anafFals = anafDeProba();
globalThis.fetch = async (a, o) => {
  const u = String(a.url ?? a);
  if (u.startsWith("https://www.googleapis.com/oauth2/v3/certs")) return Response.json({ keys: [jwk] });
  if (u.startsWith("https://curs.bnr.ro/")) { const an = u.match(/(\d{4})\.xml/)?.[1] ?? new Date().getFullYear(); return new Response(`<DataSet><Cube date="${an}-01-05"><Rate currency="EUR">5.0912</Rate></Cube><Cube date="${an}-12-09"><Rate currency="EUR">5.0950</Rate></Cube><Cube date="${an}-12-17"><Rate currency="EUR">5.0000</Rate></Cube><Cube date="${an}-12-18"><Rate currency="EUR">5.1000</Rate><Rate currency="USD">4.4000</Rate></Cube><Cube date="${an}-12-31"><Rate currency="EUR">5.1000</Rate></Cube></DataSet>`); }
  { const n = u.match(/^https:\/\/static\.anaf\.ro\/static\/10\/Anaf\/Declaratii_R\/(\d{3})\.html$/)?.[1]; if (n) return new Response(`<a href="AplicatiiDec/D${n}_Instr.pdf">instrucțiuni</a> <a href="AplicatiiDec/D${n}_proba.pdf">soft A</a>`); if (u.startsWith("https://static.anaf.ro/") && u.endsWith("_proba.pdf")) return new Response("%PDF-1.7 proba"); }
  const deLaAnaf = anafFals.raspunde(u, o); if (deLaAnaf) return deLaAnaf;
  if (u.startsWith("https://webservicesp.anaf.ro/")) {
    const cui = JSON.parse(o.body)[0].cui, nume = { 12345674: "MARIN ANA PERSOANĂ FIZICĂ AUTORIZATĂ", 10000008: "EXEMPLU SRL" }[cui];
    return Response.json(nume ? { found: [{ date_generale: { cui, denumire: nume, adresa: "JUD. BIHOR, MUN. ORADEA, STR. EXEMPLU, NR.1", nrRegCom: nume.endsWith("SRL") ? "J2020000001057" : "F2024000001057", cod_CAEN: "6210", data_inregistrare: "2024-05-01", forma_organizare: nume.endsWith("SRL") ? "PERSOANA JURIDICA" : "", forma_juridica: "" }, adresa_domiciliu_fiscal: { ddenumire_Strada: "Str. Exemplu", dnumar_Strada: "1", ddenumire_Localitate: "Mun. Oradea", ddenumire_Judet: "BIHOR", dcod_JudetAuto: "BH" }, inregistrare_scop_Tva: { scpTVA: false }, stare_inactiv: { statusInactivi: false } }], notFound: [] } : { found: [], notFound: [cui] });
  }
  if (u.startsWith("https://api.stripe.com/v1/")) {
    // Stripe de probă: pagina de plată e /test/stripe, iar cardul „refuza” nu are bani la sfârșitul celor 24 de ore.
    const [ce, id, act] = u.slice(26).split("?")[0].split("/"), y = Object.fromEntries(new URLSearchParams(String(o.body ?? "")));
    if (ce === "charges") return Response.json({ data: [{ id: "ch_proba", paid: false, refunded: false, amount: 2999, status: "failed", created: Math.floor(Date.now() / 1000) }, { id: "ch_bun", paid: true, refunded: false, amount: 24999, status: "succeeded", created: Math.floor(Date.now() / 1000) - 60, receipt_url: "https://pay.stripe.com/receipts/proba", payment_method_details: { card: { brand: "visa", last4: "4242" } } }] });
    if (ce === "checkout" && !act) { const s = `cs_test_${String(sesiuni.size).padStart(12, "0")}`; sesiuni.set(s, y); return Response.json({ url: `${y.success_url.split("/gata")[0]}/test/stripe?s=${s}` }); }
    if (ce === "checkout") return Response.json({ status: "complete", subscription: "sub_" + act });
    if (ce === "invoices") { const f = facturiStripe.get(id); if (act === "finalize") f.status = "open"; if (act === "void") f.status = "void"; if (act === "pay") { const a = [...abonamente.values()].find((x) => x.latest_invoice === id); if (a.refuza) { a.status = "past_due"; return Response.json({ error: { code: "card_declined" } }, { status: 402 }); } f.status = "paid"; } return Response.json(f); }
    if (ce === "subscriptions") { const a = abonamente.get(id); if (!a) return Response.json({ error: { code: "resource_missing" } }, { status: 404 }); if (o.method === "DELETE") a.status = "canceled"; if (y.cancel_at_period_end) a.cancel_at_period_end = y.cancel_at_period_end === "true"; return Response.json(a); }
    return Response.json({ error: {} }, { status: 400 });
  }
  if (u.startsWith("https://www.oblio.eu/api/")) {
    const c = u.slice(25); cereri.push(c);
    if (c === "authorize/token") return String(o.body).includes("client_secret=buna") ? Response.json({ access_token: "tok" }) : Response.json({}, { status: 400 });
    if (o.headers.Authorization !== "Bearer tok") return Response.json({}, { status: 401 });
    if (c === "nomenclature/companies") return Response.json({ status: 200, data: [{ cif: "12345674", company: "Ana Marin" }] });
    const q = new URLSearchParams(c.split("?")[1] ?? ""), bun = (data) => Response.json({ status: 200, data }), rau = (m) => Response.json({ status: 400, statusMessage: m }, { status: 400 });
    if (c.startsWith("nomenclature/series")) return bun([{ type: "Proforma", name: "PR", next: "1", default: true }, { type: "Factura", name: "AM", next: String(numar).padStart(4, "0"), default: true }]);
    if (c.startsWith("nomenclature/clients")) return bun([{ cif: "RO12345674", name: "Studio Nord", state: "Cluj", city: "Cluj-Napoca", address: "Strada Lungă 1", email: "contact@exemplu.ro" }, { cif: "", name: "Atelier Brad", state: "Brașov", city: "Brașov", address: "Strada Scurtă 2" }]);
    if (c.startsWith("nomenclature/products")) return bun([{ name: "Montare mobilă", code: "M1", measuringUnit: "ora", productType: "Serviciu", price: "119.00", currency: "RON" }, { name: "Birou stejar", code: "", measuringUnit: "buc", productType: "Marfa", stock: [{ quantity: 2, price: "200.50", currency: "RON" }] }, { name: "Consultanță externă", measuringUnit: "ora", price: "50.00", currency: "EUR" }]);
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
const env = { DB: (await mf.getBindings()).DB, EMAIL: { send: async (m) => { email = m; } }, CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", GOOGLE_CLIENT: CLIENT, GOOGLE_APLICATIE: "1", ADMIN: "sef@gmail.com", ANAF_CLIENT: "client-proba", ANAF_SECRET: "secret-proba", ANAF_PORNIT: "1", CARD_INTAI: "1", EMAIL_PORNIT: "1", STRIPE_CHEIE: "sk", STRIPE_ANUNTURI: "whsec", PRET_LUNAR: "price_l", PRET_ANUAL: "price_a",
  // Conturile de recenzie ale App Store, cu coduri de probă. Cheile Apple lipsesc, deci o cumpărare trimisă de telefon rămâne neconfirmată.
  RECENZIE: JSON.stringify([{ email: "recenzie.activ@exemplu.ro", cod: "246810", fel: "activ" }, { email: "recenzie.expirat@exemplu.ro", cod: "135790", fel: "expirat" }]) };
for (const s of readFileSync(new URL("../../Server/schema.sql", import.meta.url), "utf8").replace(/--.*$/gm, "").split(";").filter((x) => x.trim())) await env.DB.prepare(s).run();
/** Abonamentul din App Store al unui cont, singurul lui, așa cum l-ar scrie serverul după ce întreabă Apple: /test/apple?email=…&stare=active&plan=lunar&zile=30&opreste=0. */
async function dinApple(q) {
  const stare = q.get("stare"), plan = q.get("plan") ?? "anual", zile = Number(q.get("zile") ?? 30), viu = ["active", "trialing"].includes(stare), pana = acum() + zile * 86400;
  if (!viu && !["past_due", "canceled"].includes(stare) || !["lunar", "anual"].includes(plan) || !(zile >= 0)) return 400;
  const r = await env.DB.prepare("UPDATE conturi SET apple_tx = COALESCE(apple_tx, ?1), apple_mediu = 'Production', apple_stare = ?2, apple_plan = ?3, apple_pana = ?4, apple_taxare = ?5, apple_opreste = ?6, apple_suma = ?7, apple_semnat = ?8, proba_pana = 0, proba_luata = 1, platit_pana = 0, stare = IIF(abonament IS NULL, stare, 'canceled') WHERE email = ?9")
    .bind(String(Date.now()), stare, plan, viu ? pana : 0, pana, Number(q.get("opreste") === "1"), plan === "anual" ? 24999 : 2999, Date.now(), (q.get("email") ?? "").toLowerCase()).run();
  return r.meta.changes ? 200 : 404;
}
const TIP = { ".html": "text/html; charset=utf-8", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".json": "application/json", ".woff2": "font/woff2" };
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
    else if (u.pathname === "/test/spv") a = Response.json(anafFals.incarcate);
    else if (u.pathname === "/test/email") a = Response.json(email);
    else if (u.pathname === "/test/trec24") { await trec24(); a = new Response("ok"); }
    else if (u.pathname === "/test/fara-card") { await env.DB.prepare("UPDATE conturi SET proba_pana = ?").bind(acum() + 86400).run(); a = new Response("ok"); }
    else if (u.pathname === "/test/apple") { const cod = await dinApple(u.searchParams); a = new Response(cod === 200 ? "ok" : "nu", { status: cod }); }
    else if (u.pathname === "/test/limite") { await env.DB.prepare("DELETE FROM limite").run(); a = new Response("ok"); }
    else if (u.pathname === "/test/vizite") a = new Response(String(vizite));
    else if (u.pathname === "/test/stripe") { vizite++; const s = u.searchParams.get("s"), y = sesiuni.get(s); a = new Response(`<!doctype html><meta charset="utf-8"><h1>Stripe de probă</h1><p id="ce">${y["line_items[0][price]"]} ${y["subscription_data[trial_period_days]"] ?? "fara"} ${y["custom_text[submit][message]"]}</p><a href="/test/card?s=${s}">Card bun</a> <a href="/test/card?refuza=1&s=${s}">Card fără bani</a> <a href="/gata?anulat=1">Înapoi</a>`, { headers: { "Content-Type": "text/html" } }); }
    // Pentru testele de pe telefon, unde pagina de plată se deschide în alt program: plătește ultima cerere.
    else if (u.pathname === "/test/ultim") { const s = [...sesiuni.keys()].at(-1); platit(s, u.searchParams.has("refuza")); await env.DB.prepare("DELETE FROM limite").run(); await server.fetch(new Request(`http://x/gata?s=${s}`), env); a = new Response("ok"); }
    else if (u.pathname === "/test/card") { const s = u.searchParams.get("s"); platit(s, u.searchParams.has("refuza")); a = Response.redirect(`${u.origin}/gata?s=${s}`, 302); }
    else if (u.pathname === "/test/oblio") a = Response.json(cereri);
    else a = await site.fetch(new Request(u, { method: q.method, headers: q.headers, body: corp.length ? corp : undefined }), mediu);
  } catch (e) { console.error(e); a = new Response("eroare", { status: 500 }); }
  const h = Object.fromEntries([...a.headers].filter(([k]) => k !== "set-cookie")), k = a.headers.getSetCookie(); if (k.length) h["set-cookie"] = k;
  r.writeHead(a.status, h); r.end(Buffer.from(await a.arrayBuffer()));
}).listen(Number(process.argv[3] ?? 0), "127.0.0.1", function () { console.log(`PORT ${this.address().port}`); });
