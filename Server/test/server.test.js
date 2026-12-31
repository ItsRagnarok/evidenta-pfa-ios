import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { createHash, createHmac, generateKeyPairSync, createSign } from "node:crypto";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";
import { cuiValid, dinAnaf, formaDin, numeFrumos } from "../src/firma.js";
import server from "../src/index.js";

// Baza și depozitul de documente sunt cele reale din Cloudflare, rulate local. Emailul și Stripe sunt false.
let mf, env;
const emailuri = [], st = { abonamente: {}, cereri: [], plati: [], facturi: {}, cardRefuzat: false, sesiune: null };
const acum = () => Math.floor(Date.now() / 1000);
const evidenta = (n) => JSON.stringify({ versiune: 1, nume: n });

const google = generateKeyPairSync("rsa", { modulusLength: 2048 }), strain = generateKeyPairSync("rsa", { modulusLength: 2048 });
globalThis.fetch = async (url, o) => {
  if (url === "https://www.googleapis.com/oauth2/v3/certs") return Response.json({ keys: [{ ...google.publicKey.export({ format: "jwk" }), kid: "k1", alg: "RS256", use: "sig" }] });
  const u = new URL(url), corp = Object.fromEntries(new URLSearchParams(o.body ?? u.search));
  assert.equal(u.hostname, "api.stripe.com");
  st.cereri.push({ m: o.method, cale: u.pathname.slice(4), corp });
  const p = u.pathname.slice(4).split("/");
  if (p[0] === "invoices" && p[1] === undefined) return Response.json({});
  if (p[0] === "invoices") { const f = st.facturi[p[1]]; if (p[2] === "finalize") f.status = "open"; if (p[2] === "void") f.status = "void"; if (p[2] === "pay") { const a = Object.values(st.abonamente).find((x) => x.latest_invoice === p[1]); if (st.cardRefuzat) { a.status = "past_due"; return Response.json({ error: { code: "card_declined" } }, { status: 402 }); } f.status = "paid"; } return Response.json(f); }
  if (p[0] === "checkout" && p[2]) return Response.json({ status: "complete", subscription: st.sesiune });
  if (p[0] === "checkout") return Response.json({ url: "https://checkout.stripe.com/x" });
  if (p[0] === "billing_portal") return Response.json({ url: "https://billing.stripe.com/x" });
  if (p[0] === "charges") return Response.json({ data: st.plati });
  if (p[0] === "refunds") { if (corp.charge) st.plati.find((x) => x.id === corp.charge).refunded = true; return Response.json({}); }
  const a = st.abonamente[p[1]];
  if (!a) return Response.json({ error: { code: "resource_missing" } }, { status: 404 });
  if (o.method === "DELETE") a.status = "canceled";
  if (o.method === "POST" && corp.trial_end) { a.trial_end = Number(corp.trial_end); if (a.items?.data?.[0]) a.items.data[0].current_period_end = a.trial_end; if ("current_period_end" in a) a.current_period_end = a.trial_end; }
  if (o.method === "POST" && corp.cancel_at_period_end) a.cancel_at_period_end = corp.cancel_at_period_end === "true";
  return Response.json(a);
};

before(async () => {
  mf = new Miniflare({ modules: true, script: "export default { fetch() { return new Response() } }", compatibilityDate: "2026-06-01", d1Databases: ["DB"], r2Buckets: ["DOCUMENTE"] });
  const b = await mf.getBindings();
  env = { DB: b.DB, DOCUMENTE: b.DOCUMENTE, EMAIL: { send: async (m) => { emailuri.push(m); } }, CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", GOOGLE_CLIENT: "client-nostru,client-iphone", STRIPE_CHEIE: "sk", STRIPE_ANUNTURI: "whsec", PRET_LUNAR: "price_l", PRET_ANUAL: "price_a", EMAIL_PORNIT: "1", ADMIN: " Sef@exemplu.ro" };
  for (const s of readFileSync(new URL("../schema.sql", import.meta.url), "utf8").replace(/--.*$/gm, "").split(";").filter((x) => x.trim())) await env.DB.prepare(s).run();
});
after(() => mf.dispose());
beforeEach(() => env.DB.prepare("DELETE FROM limite").run());

async function cere(metoda, cale, { token, corp, brut, antet = {} } = {}) {
  const r = await server.fetch(new Request(`https://api.exemplu.ro${cale}`, { method: metoda, headers: { "CF-Connecting-IP": "1.2.3.4", ...(token ? { Authorization: `Bearer ${token}` } : {}), ...antet }, body: brut ?? (corp ? JSON.stringify(corp) : undefined) }), env);
  const b = new Uint8Array(await r.arrayBuffer());
  let j; try { j = JSON.parse(new TextDecoder().decode(b)); } catch {}
  return { cod: r.status, j, b };
}
async function cont(email) {
  assert.equal((await cere("POST", "/cod", { corp: { email } })).cod, 200);
  const r = await cere("POST", "/intra", { corp: { email, cod: emailuri.at(-1).subject.slice(0, 6), dispozitiv: "Test" } });
  assert.equal(r.cod, 200);
  return r.j;
}
const anunt = (e, t = acum(), cheie = "whsec") => { const b = JSON.stringify(e); return cere("POST", "/stripe", { brut: b, antet: { "Stripe-Signature": `t=${t},v1=${createHmac("sha256", cheie).update(`${t}.${b}`).digest("hex")}` } }); };
const expira = (email) => env.DB.prepare("UPDATE conturi SET proba_pana = 1 WHERE email = ?").bind(email).run();
const idCont = async (email) => (await env.DB.prepare("SELECT id FROM conturi WHERE email = ?").bind(email).first()).id;
async function abonat(email, s = {}) {
  const c = await cont(email), id = await idCont(email), sub = `sub_${email.split("@")[0]}`;
  st.abonamente[sub] = { id: sub, customer: "cus_1", status: "active", start_date: acum(), metadata: { cont: id }, items: { data: [{ current_period_start: acum(), current_period_end: acum() + 30 * 86400 }] }, ...s };
  assert.equal((await anunt({ type: "customer.subscription.created", data: { object: { id: sub } } })).cod, 200);
  return { ...c, sub };
}

test("intrarea cu cod: cont nou cu 24 de ore gratuite, același cont a doua oară", async () => {
  const a = await cont(" Ana@Exemplu.ro ");
  assert.equal(emailuri.at(-1).to, "ana@exemplu.ro");
  assert.equal(a.cont.proba, true); assert.ok(Math.abs(a.cont.accesPana - acum() - 86400) < 5);
  await expira("ana@exemplu.ro");
  const b = await cont("ana@exemplu.ro");
  assert.notEqual(a.token, b.token); assert.ok(b.cont.accesPana < acum(), "proba nu se ia de două ori");
});
test("codul greșit, refolosit, expirat sau ghicit e refuzat", async () => {
  const intra = (cod) => cere("POST", "/intra", { corp: { email: "g@exemplu.ro", cod } });
  const nou = async () => { await cere("POST", "/cod", { corp: { email: "g@exemplu.ro" } }); return emailuri.at(-1).subject.slice(0, 6); };
  let cod = await nou(); const gresit = cod === "000000" ? "000001" : "000000";
  assert.equal((await intra(gresit)).cod, 403); assert.equal((await intra(cod)).cod, 200); assert.equal((await intra(cod)).cod, 403);
  cod = await nou(); for (let i = 0; i < 5; i++) await intra(gresit); assert.equal((await intra(cod)).cod, 403, "după 5 încercări codul moare");
  cod = await nou(); await env.DB.prepare("UPDATE coduri SET expira = 1").run(); assert.equal((await intra(cod)).cod, 403);
  for (const e of ["", "x", "a@b", "a b@c.ro", "a@b.ro,c@d.ro", "a@b.ro\nBcc: x@y.ro"]) assert.equal((await cere("POST", "/cod", { corp: { email: e } })).cod, 400, e);
});
test("prea multe coduri cerute sunt oprite", async () => {
  for (let i = 0; i < 5; i++) assert.equal((await cere("POST", "/cod", { corp: { email: "m@exemplu.ro" } })).cod, 200);
  assert.equal((await cere("POST", "/cod", { corp: { email: "m@exemplu.ro" } })).cod, 429);
});
test("un străin nu blochează intrarea omului și nu ghicește codul la nesfârșit", async () => {
  const de = (ip, m, c, corp) => cere(m, c, { corp, antet: { "CF-Connecting-IP": ip } }), cod = (ip, email = "tinta@exemplu.ro") => de(ip, "POST", "/cod", { email }), intra = (ip, cod) => de(ip, "POST", "/intra", { email: "tinta@exemplu.ro", cod });
  for (let i = 0; i < 5; i++) assert.equal((await cod("9.9.9.9")).cod, 200); assert.equal((await cod("9.9.9.9")).cod, 429); assert.equal((await cod("5.5.5.5")).cod, 200, "omul își primește codul");
  const bun = emailuri.at(-1).subject.slice(0, 6), gresit = bun === "000000" ? "000001" : "000000"; assert.equal((await intra("5.5.5.5", bun)).cod, 200);
  // 10 greșeli pe zi din același loc, 20 de oriunde, chiar dacă cere mereu alt cod
  const incearca = async (ip, n) => { let k = 0; for (let i = 0; i < n; i++) { if (i % 5 === 0) await env.DB.prepare("DELETE FROM limite WHERE cheie LIKE 'cod%' OR cheie LIKE 'intra-ip%'").run(), await cod(ip); if ((await intra(ip, "x")).cod === 403) k++; } return k; };
  assert.equal(await incearca("9.9.9.9", 15), 10); assert.equal(await incearca("8.8.8.8", 15), 10); await cod("7.7.7.7"); assert.equal((await intra("7.7.7.7", emailuri.at(-1).subject.slice(0, 6))).cod, 429);
  // La IPv6 se numără rețeaua de acasă, nu fiecare adresă din ea
  await env.DB.prepare("DELETE FROM limite").run(); let plecate = 0; for (let i = 0; i < 25; i++) if ((await cod(`2a02:2f0::${i.toString(16)}:1`, `v6-${i}@exemplu.ro`)).cod === 200) plecate++; assert.equal(plecate, 20); assert.equal((await cod("2a02:2f0:0:1::1", "v6-x@exemplu.ro")).cod, 200, "altă rețea");
});
test("cererea făcută pentru alt cont e refuzată, oricare ar fi cheia", async () => {
  const a = await cont("fila-a@exemplu.ro"), b = await cont("fila-b@exemplu.ro"), pune = (token, x, n) => cere("PUT", "/evidenta", { token, corp: { baza: 0, date: evidenta(n) }, antet: { "X-Cont": x } });
  assert.match(a.cont.id, /^[\w-]{36}$/); assert.notEqual(a.cont.id, b.cont.id); const r = await pune(b.token, a.cont.id, "A"); assert.equal(r.cod, 412); assert.equal(r.j.altCont, true);
  for (const [m, c] of [["GET", "/cont"], ["GET", "/evidenta"], ["PUT", "/documente/1"], ["GET", "/facturi"], ["DELETE", "/cont"]]) assert.equal((await cere(m, c, { token: b.token, antet: { "X-Cont": a.cont.id }, ...(m === "PUT" ? { brut: "%PDF" } : {}) })).cod, 412, c);
  assert.equal((await cere("GET", "/evidenta", { token: b.token })).j.revizie, 0); assert.equal((await pune(b.token, b.cont.id, "B")).cod, 200);
});
test("ieșirea de peste tot lasă conectat doar dispozitivul de aici", async () => {
  const a = await cont("pierdut@exemplu.ro"), b = await cont("pierdut@exemplu.ro"), c = await cont("altul@exemplu.ro"); assert.equal((await cere("POST", "/iesire-peste-tot", { token: b.token })).j.iesite, 1);
  assert.deepEqual([(await cere("GET", "/cont", { token: a.token })).cod, (await cere("GET", "/cont", { token: b.token })).cod, (await cere("GET", "/cont", { token: c.token })).cod], [401, 200, 200]);
});
test("dispozitivele și plățile se văd doar pe contul lor", async () => {
  const a = await cont("dispo@exemplu.ro"), b = await cont("dispo@exemplu.ro"), c = await cont("dispo2@exemplu.ro"); assert.equal((await cere("GET", "/dispozitive")).cod, 401);
  const d = (await cere("GET", "/dispozitive", { token: b.token })).j.dispozitive; assert.equal(d.length, 2); assert.equal(d.filter((x) => x.acesta).length, 1); assert(!JSON.stringify(d).includes("amprenta")); assert.equal((await cere("GET", "/dispozitive", { token: c.token })).j.dispozitive.length, 1); assert(a.token);
  assert.deepEqual((await cere("GET", "/plati", { token: c.token })).j, { plati: [], card: "" });
  const v = st.plati, e = await abonat("platitor@exemplu.ro"); st.plati = [{ id: "ch_a", paid: true, refunded: false, amount: 24999, status: "succeeded", created: acum(), receipt_url: "https://pay.stripe.com/receipts/a", payment_method_details: { card: { brand: "visa", last4: "4242" } } }, { id: "ch_b", paid: false, amount: 2999, status: "failed", created: acum() }, { id: "ch_c", paid: true, refunded: true, amount: 2999, status: "succeeded", created: acum(), receipt_url: "https://rau.ro/x" }];
  try { const r = (await cere("GET", "/plati", { token: e.token })).j; assert.equal(r.card, "Visa, se termină în 4242"); assert.deepEqual(r.plati.map((x) => [x.ce, x.suma, x.chitanta]), [["Abonament anual", "249,99", "https://pay.stripe.com/receipts/a"], ["Întoarsă pe card", "29,99", null]]); } finally { st.plati = v; }
});
test("al doilea abonament pe același cont se oprește singur, cu banii înapoi", async () => {
  const a = await abonat("dublu@exemplu.ro"), id = await idCont("dublu@exemplu.ro"), nou = (n, cont, status = "active") => { st.abonamente[n] = { id: n, customer: "cus_2", status, start_date: acum(), latest_invoice: `in_${n}`, metadata: { cont }, items: { data: [{ current_period_start: acum(), current_period_end: acum() + 365 * 86400 }] } }; st.facturi[`in_${n}`] = { id: `in_${n}`, status: "paid", payments: { data: [{ status: "paid", amount_paid: 24999, payment: { type: "payment_intent", payment_intent: `pi_${n}` } }] } }; return anunt({ type: "customer.subscription.created", data: { object: { id: n } } }); };
  st.cereri.length = 0; assert.equal((await nou("sub_in_plus", id)).cod, 200); assert.equal(st.abonamente.sub_in_plus.status, "canceled"); assert.equal(st.abonamente.sub_dublu.status, "active"); assert.deepEqual(st.cereri.filter((x) => x.cale === "refunds").map((x) => x.corp.payment_intent), ["pi_sub_in_plus"]);
  assert.equal((await env.DB.prepare("SELECT abonament FROM conturi WHERE id = ?").bind(id).first()).abonament, "sub_dublu"); assert.equal((await env.DB.prepare("SELECT suma FROM incasari WHERE id = 'retur:pi_sub_in_plus'").first()).suma, -24999);
  // Plata terminată după ștergerea contului
  await nou("sub_orfan", "00000000-0000-0000-0000-000000000000"); assert.equal(st.abonamente.sub_orfan.status, "canceled");
  // După ce primul se termină, unul nou e bun
  st.abonamente.sub_dublu.status = "canceled"; await anunt({ type: "customer.subscription.deleted", data: { object: { id: "sub_dublu" } } }); await nou("sub_nou", id); assert.equal(st.abonamente.sub_nou.status, "active"); assert.equal((await cere("GET", "/cont", { token: a.token })).j.stare, "activ");
});
test("evidența se salvează criptat și nu se suprascrie din greșeală", async () => {
  const { token } = await cont("e@exemplu.ro");
  assert.deepEqual((await cere("GET", "/evidenta", { token })).j, { revizie: 0, date: null });
  const pune = (baza, n) => cere("PUT", "/evidenta", { token, corp: { baza, date: evidenta(n) } });
  assert.equal((await pune(0, "Ștefan")).j.revizie, 1); assert.equal((await pune(1, "Doi")).j.revizie, 2);
  const c = await pune(1, "Vechi"); assert.equal(c.cod, 409); assert.equal(c.j.revizie, 2); assert.equal((await pune(0, "Vechi")).cod, 409);
  assert.deepEqual((await cere("GET", "/evidenta", { token })).j, { revizie: 2, date: evidenta("Doi") });
  const brut = await env.DB.prepare("SELECT date FROM evidente WHERE revizie = 2").first();
  assert.ok(!Buffer.from(brut.date).toString("latin1").includes("Doi"));
  for (const date of ["", "{}", "nu e json"]) assert.equal((await cere("PUT", "/evidenta", { token, corp: { baza: 2, date } })).cod, 400);
  assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM istoric WHERE cont = ?").bind(await idCont("e@exemplu.ro")).first()).n, 1);
});
test("două telefoane care scriu în același timp: unul singur câștigă", async () => {
  const { token } = await cont("t@exemplu.ro");
  const r = await Promise.all(["a", "b", "c"].map((n) => cere("PUT", "/evidenta", { token, corp: { baza: 0, date: evidenta(n) } })));
  assert.deepEqual(r.map((x) => x.cod).sort(), [200, 409, 409]);
});
test("un document nu se șterge dacă evidența s-a schimbat între timp", async () => {
  const { token } = await cont("doc@exemplu.ro"), poza = Buffer.concat([Buffer.from([0xff, 0xd8]), Buffer.alloc(50, 4)]), sterge = async (q) => (await cere("DELETE", "/documente/9" + q, { token })).cod, are = async () => (await cere("GET", "/documente/9", { token })).cod === 200;
  await cere("PUT", "/evidenta", { token, corp: { baza: 0, date: evidenta("A") } }); await cere("PUT", "/documente/9", { token, brut: poza });
  assert.equal(await sterge("?baza=0"), 409); assert.equal(await sterge("?baza=x"), 400); assert.ok(await are());
  await cere("PUT", "/evidenta", { token, corp: { baza: 1, date: evidenta("B") } }); assert.equal(await sterge("?baza=1"), 409); assert.ok(await are());
  assert.equal(await sterge("?baza=2"), 200); assert.ok(!await are()); assert.equal(await sterge("?baza=2"), 200, "a doua oară nu e o greșeală");
  await cere("PUT", "/documente/9", { token, brut: poza }); assert.equal(await sterge(""), 200, "versiunile vechi, fără bază"); assert.ok(!await are());
});
test("un cont nu vede nimic din altul", async () => {
  const a = await cont("a1@exemplu.ro"), b = await cont("b1@exemplu.ro");
  const poza = Buffer.concat([Buffer.from([0xff, 0xd8]), Buffer.alloc(50, 3)]);
  await cere("PUT", "/evidenta", { token: a.token, corp: { baza: 0, date: evidenta("A") } });
  assert.equal((await cere("PUT", "/documente/7", { token: a.token, brut: poza })).cod, 200);
  assert.equal((await cere("GET", "/evidenta", { token: b.token })).j.date, null);
  assert.equal((await cere("GET", "/documente/7", { token: b.token })).cod, 404); assert.deepEqual((await cere("GET", "/documente", { token: b.token })).j.documente, []);
  await cere("DELETE", "/documente/7", { token: b.token });
  assert.deepEqual(Buffer.from((await cere("GET", "/documente/7", { token: a.token })).b), poza);
  for (const token of [undefined, "0".repeat(64), "x' OR 1=1"]) for (const p of ["/cont", "/evidenta", "/documente", "/documente/7"]) assert.equal((await cere("GET", p, { token })).cod, 401);
  assert.equal((await cere("PUT", "/documente/8", { token: a.token, brut: "<script>" })).cod, 415);
});
test("după cele 24 de ore: citește și descarcă tot, dar nu mai scrie", async () => {
  const { token } = await cont("x@exemplu.ro");
  await cere("PUT", "/evidenta", { token, corp: { baza: 0, date: evidenta("X") } }); await expira("x@exemplu.ro");
  assert.equal((await cere("PUT", "/evidenta", { token, corp: { baza: 1, date: evidenta("Y") } })).cod, 402);
  assert.equal((await cere("GET", "/evidenta", { token })).j.date, evidenta("X")); assert.equal((await cere("PUT", "/documente/1", { token, brut: "%PDF-1" })).cod, 402);
});
test("plata pornește accesul, oprirea îl închide la sfârșitul perioadei", async () => {
  const { token, sub } = await abonat("p@exemplu.ro"); await expira("p@exemplu.ro");
  let c = (await cere("GET", "/cont", { token })).j; assert.equal(c.abonament, true); assert.equal(c.proba, false); assert.ok(c.accesPana > acum() + 29 * 86400);
  assert.equal((await cere("POST", "/plata", { token, corp: { plan: "anual" } })).cod, 409, "nu plătește de două ori");
  assert.ok((await cere("POST", "/portal", { token })).j.adresa);
  st.abonamente[sub].cancel_at_period_end = true; await anunt({ type: "customer.subscription.updated", data: { object: { id: sub } } });
  c = (await cere("GET", "/cont", { token })).j; assert.equal(c.seOpreste, true); assert.equal(c.abonament, true);
  st.abonamente[sub].status = "canceled"; await anunt({ type: "customer.subscription.deleted", data: { object: { id: sub } } });
  assert.equal((await cere("GET", "/cont", { token })).j.abonament, false);
  assert.ok((await cere("POST", "/plata", { token, corp: { plan: "lunar" } })).j.adresa); assert.equal(st.cereri.at(-1).corp["line_items[0][price]"], "price_l");
});
test("anunțul vechi al unui abonament oprit nu închide abonamentul nou", async () => {
  const { token, sub } = await abonat("v@exemplu.ro"), id = await idCont("v@exemplu.ro"); await expira("v@exemplu.ro");
  st.abonamente.sub_vechi = { ...st.abonamente[sub], id: "sub_vechi", status: "canceled", metadata: { cont: id } };
  await anunt({ type: "customer.subscription.deleted", data: { object: { id: "sub_vechi" } } });
  assert.equal((await cere("GET", "/cont", { token })).j.abonament, true);
});
test("anunțurile false de la Stripe sunt refuzate", async () => {
  const e = { type: "customer.subscription.updated", data: { object: { id: "sub_p" } } };
  assert.equal((await anunt(e, acum(), "altul")).cod, 400); assert.equal((await anunt(e, acum() - 3600)).cod, 400); assert.equal((await cere("POST", "/stripe", { brut: "{}" })).cod, 400);
});
test("retragerea în 14 zile întoarce banii o singură dată", async () => {
  const { token, sub } = await abonat("r@exemplu.ro"); await expira("r@exemplu.ro");
  st.cereri.length = 0;
  st.plati = [{ id: "ch_1", paid: true, refunded: false, amount: 24900 }];
  assert.equal((await cere("POST", "/retragere", { token })).j.intors, 24900); assert.equal(st.abonamente[sub].status, "canceled");
  assert.equal((await cere("POST", "/retragere", { token })).cod, 404); assert.equal(st.cereri.filter((x) => x.cale === "refunds").length, 1);
  const t = await abonat("r2@exemplu.ro", { start_date: acum() - 15 * 86400 }); assert.equal((await cere("POST", "/retragere", { token: t.token })).cod, 409);
});
test("ștergerea contului nu lasă nimic în urmă și oprește plata", async () => {
  const { token, sub } = await abonat("s@exemplu.ro"), id = await idCont("s@exemplu.ro");
  await cere("PUT", "/evidenta", { token, corp: { baza: 0, date: evidenta("S") } }); await cere("PUT", "/documente/1", { token, brut: "%PDF-1" });
  assert.equal((await cere("DELETE", "/cont", { token })).cod, 200); assert.equal(st.abonamente[sub].status, "canceled");
  for (const t of ["evidente", "istoric", "documente", "sesiuni"]) assert.equal((await env.DB.prepare(`SELECT COUNT(*) AS n FROM ${t} WHERE cont = ?`).bind(id).first()).n, 0, t);
  assert.equal((await env.DOCUMENTE.list({ prefix: id })).objects.length, 0); assert.equal((await cere("GET", "/cont", { token })).cod, 401);
});
test("ieșirea din cont oprește doar telefonul acela", async () => {
  const a = await cont("i@exemplu.ro"), b = await cont("i@exemplu.ro");
  await cere("POST", "/iesire", { token: a.token });
  assert.equal((await cere("GET", "/cont", { token: a.token })).cod, 401); assert.equal((await cere("GET", "/cont", { token: b.token })).cod, 200);
});
test("datele unui client nu se pot deschide din contul altuia, nici mutate direct în bază", async () => {
  const a = await cont("sep1@exemplu.ro"), b = await cont("sep2@exemplu.ro");
  await cere("PUT", "/evidenta", { token: a.token, corp: { baza: 0, date: evidenta("Secretul A") } }); await cere("PUT", "/evidenta", { token: b.token, corp: { baza: 0, date: evidenta("B") } });
  assert.equal((await cere("GET", "/evidenta", { token: b.token })).j.date, evidenta("B"));
  const r = await env.DB.prepare("SELECT date FROM evidente WHERE cont = ?").bind(await idCont("sep1@exemplu.ro")).first();
  await env.DB.prepare("UPDATE evidente SET date = ? WHERE cont = ?").bind(new Uint8Array(r.date), await idCont("sep2@exemplu.ro")).run();
  const x = await cere("GET", "/evidenta", { token: b.token }); assert.equal(x.cod, 500); assert.ok(!JSON.stringify(x.j).includes("Secretul"));
});

const b64 = (x) => Buffer.from(typeof x === "string" ? x : JSON.stringify(x)).toString("base64url");
let nr = 0;
function bilet(d = {}, { cheie = google.privateKey, cap = {} } = {}) {
  const c = `${b64({ alg: "RS256", kid: "k1", ...cap })}.${b64({ iss: "https://accounts.google.com", aud: "client-nostru", exp: acum() + 3600, email_verified: true, sub: "g1", email: "ana.google@gmail.com", jti: nr++, ...d })}`;
  return `${c}.${createSign("RSA-SHA256").update(c).sign(cheie).toString("base64url")}`;
}
const cuGoogle = (b) => cere("POST", "/google", { corp: { bilet: b, dispozitiv: "Test" } });

test("intrarea cu Google face cont, apoi găsește același cont", async () => {
  const b = bilet(), a = await cuGoogle(b); assert.equal(a.cod, 200); assert.equal(a.j.cont.email, "ana.google@gmail.com"); assert.equal(a.j.cont.proba, true);
  assert.equal((await cuGoogle(bilet({ aud: "client-iphone" }))).cod, 200); assert.equal((await cuGoogle(bilet({ aud: "client" }))).cod, 403); assert.equal((await cuGoogle(bilet({ aud: "client-nostru,client-iphone" }))).cod, 403);
  await cere("PUT", "/evidenta", { token: a.j.token, corp: { baza: 0, date: evidenta("Ana") } });
  assert.equal((await cuGoogle(b)).cod, 403, "biletul nu se refolosește");
  const c = await cuGoogle(bilet({ email: "alt.nume@gmail.com" })); assert.equal((await cere("GET", "/evidenta", { token: c.j.token })).j.date, evidenta("Ana"), "contul urmează omul, nu adresa");
});
test("biletele Google false sunt refuzate", async () => {
  const f = [bilet({}, { cheie: strain.privateKey }), bilet({ aud: "alta-aplicatie" }), bilet({ iss: "https://rau.ro" }), bilet({ exp: acum() - 1 }), bilet({ email_verified: false }), bilet({ sub: undefined }), bilet({}, { cap: { kid: "k2" } }),
    bilet({}, { cap: { alg: "none" } }), bilet({}, { cap: { alg: "HS256" } }), "", "a.b.c", bilet().replace(/\.[^.]*$/, "."), bilet().replace(/\.[^.]+\./, `.${b64({ sub: "g1", aud: "client-nostru" })}.`)];
  for (const [n, b] of f.entries()) assert.equal((await cuGoogle(b)).cod, 403, `biletul ${n}`);
});
test("Google leagă un cont existent doar când adresa e sigur a omului", async () => {
  const v = await cont("mihai@gmail.com"); await cere("PUT", "/evidenta", { token: v.token, corp: { baza: 0, date: evidenta("Mihai") } });
  const g = await cuGoogle(bilet({ sub: "g2", email: "Mihai@gmail.com" })); assert.equal((await cere("GET", "/evidenta", { token: g.j.token })).j.date, evidenta("Mihai"));
  await cont("ion@firma.ro"); assert.equal((await cuGoogle(bilet({ sub: "g3", email: "ion@firma.ro" }))).cod, 409); assert.equal((await cuGoogle(bilet({ sub: "g4", email: "ion@firma.ro", hd: "firma.ro" }))).cod, 200);
  assert.equal((await cuGoogle(bilet({ sub: "g5", email: "mihai@gmail.com" }))).cod, 409, "alt om nu preia un cont deja legat");
});
test("fără R2, documentele stau în bază, separate și întregi", async () => {
  const r2 = env.DOCUMENTE; env.DOCUMENTE = undefined;
  try {
    const a = await cont("doc.a@exemplu.ro"), b = await cont("doc.b@exemplu.ro"), mare = Buffer.concat([Buffer.from("%PDF"), Buffer.alloc(3_200_000, 9)]);
    assert.equal((await cere("PUT", "/documente/5", { token: a.token, brut: mare })).cod, 200); assert.deepEqual(Buffer.from((await cere("GET", "/documente/5", { token: a.token })).b), mare);
    assert.equal((await cere("GET", "/documente/5", { token: b.token })).cod, 404); await cere("DELETE", "/documente/5", { token: b.token });
    assert.equal((await cere("PUT", "/documente/5", { token: a.token, brut: "%PDF mic" })).cod, 200); assert.equal(Buffer.from((await cere("GET", "/documente/5", { token: a.token })).b).toString(), "%PDF mic");
    assert.equal((await cere("PUT", "/documente/6", { token: a.token, brut: Buffer.concat([Buffer.from("%PDF"), Buffer.alloc(5_000_000)]) })).cod, 413);
    await cere("DELETE", "/cont", { token: a.token }); assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM bucati").first()).n, 0);
  } finally { env.DOCUMENTE = r2; }
});

// Cardul întâi: 24 de ore gratuite, apoi taxarea singură
async function cuCard(email, plan = "price_a") {
  env.CARD_INTAI = "1";
  try {
    const c = await cont(email), id = await idCont(email), sub = `sub_${email.split("@")[0]}`, t = acum();
    st.abonamente[sub] = { id: sub, customer: "cus_9", status: "trialing", start_date: t, trial_end: t + 86400, latest_invoice: `in_${sub}`, metadata: { cont: id }, items: { data: [{ price: { id: plan }, current_period_start: t, current_period_end: t + 86400 }] } };
    st.facturi[`in_${sub}`] = { id: `in_${sub}`, status: "paid", amount_due: 0 };
    return { ...c, sub, id, t };
  } finally { delete env.CARD_INTAI; }
}
/** Au trecut cele 24 de ore: Stripe pune abonamentul pe activ, cu factura încă neîncasată. */
async function dupa24(x) {
  const a = st.abonamente[x.sub], r = a.items.data[0]; a.status = "active"; a.trial_end = r.current_period_start = acum() - 1; r.current_period_end = acum() + 365 * 86400; st.facturi[a.latest_invoice] = { id: a.latest_invoice, status: "draft", amount_due: 24999 };
  await anunt({ type: "customer.subscription.updated", data: { object: { id: x.sub, status: "active" }, previous_attributes: { status: "trialing" } } });
}
const stare = async (token) => (await cere("GET", "/cont", { token })).j;

test("cont nou: fără acces până pune cardul, apoi 24 de ore cu 0 lei", async () => {
  const x = await cuCard("card1@exemplu.ro"); env.CARD_INTAI = "1";
  assert.equal(x.cont.stare, "nou"); assert.equal(x.cont.accesPana, 0); assert.equal((await cere("PUT", "/evidenta", { token: x.token, corp: { baza: 0, date: evidenta("a") } })).cod, 402);
  await cere("POST", "/plata", { token: x.token, corp: { plan: "lunar" } }); let p = st.cereri.at(-1).corp;
  assert.equal(p["subscription_data[trial_period_days]"], "1"); assert.equal(p.payment_method_collection, "always"); assert.match(p["custom_text[submit][message]"], /^Azi plătești 0 lei\. După 24 de ore se iau 29,99 lei/); assert.equal(p.success_url, "https://api.exemplu.ro/gata?s={CHECKOUT_SESSION_ID}");
  // La întoarcerea de la Stripe contul e deschis, chiar dacă anunțul lor întârzie. Emailul pleacă o singură dată.
  st.sesiune = x.sub; const n = emailuri.length; assert.equal((await cere("GET", "/gata?s=cs_live_abcdefghij")).cod, 200); await Promise.all([1, 2].map(() => anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } })));
  const c = await stare(x.token); assert.equal(c.stare, "proba"); assert.equal(c.plan, "anual"); assert.equal(c.seTaxeaza, x.t + 86400); assert.ok(c.accesPana > acum() + 86000);
  assert.equal(emailuri.length, n + 1); assert.equal(emailuri.at(-1).subject, "Ai 24 de ore gratuite în ȚinCont"); assert.match(emailuri.at(-1).text, /Ai plătit azi: 0 lei\nPrima plată: \d+ \p{L}+, ora \d\d:\d\d\nSuma: 249,99 lei, pentru un an/u);
  assert.equal((await cere("PUT", "/evidenta", { token: x.token, corp: { baza: 0, date: evidenta("a") } })).cod, 200); delete env.CARD_INTAI;
});
test("după 24 de ore se ia plata pe loc și abonamentul merge mai departe", async () => {
  const x = await cuCard("card2@exemplu.ro"); await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } }); await dupa24(x);
  assert.equal(st.facturi[`in_${x.sub}`].status, "paid"); const c = await stare(x.token); assert.equal(c.stare, "activ"); assert.ok(c.accesPana > acum() + 364 * 86400);
});
test("plata nu trece: contul se închide pe loc, datele rămân, iar la plată se redeschide fără altă perioadă gratuită", async () => {
  const x = await cuCard("card3@exemplu.ro"); await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } }); await cere("PUT", "/evidenta", { token: x.token, corp: { baza: 0, date: evidenta("a") } });
  st.cardRefuzat = true; await dupa24(x); st.cardRefuzat = false;
  let c = await stare(x.token); assert.equal(c.stare, "picata"); assert.ok(c.accesPana < acum()); assert.equal((await cere("PUT", "/evidenta", { token: x.token, corp: { baza: 1, date: evidenta("b") } })).cod, 402); assert.equal((await cere("GET", "/evidenta", { token: x.token })).j.date, evidenta("a"));
  assert.equal(emailuri.at(-1).subject, "Plata pentru ȚinCont nu a trecut"); assert.match(emailuri.at(-1).text, /^Contul tău este închis\n\nBanca nu a aprobat plata de 249,99 lei/); const n = emailuri.length; await anunt({ type: "customer.subscription.updated", data: { object: { id: x.sub } } }); assert.equal(emailuri.length, n);
  env.CARD_INTAI = "1"; assert.ok((await cere("POST", "/plata", { token: x.token, corp: { plan: "lunar" } })).j.adresa); delete env.CARD_INTAI;
  assert.equal(st.abonamente[x.sub].status, "canceled", "cel vechi nu mai ia bani"); assert.equal(st.facturi[`in_${x.sub}`].status, "void"); assert.equal(st.cereri.at(-1).corp["subscription_data[trial_period_days]"], undefined);
  await anunt({ type: "customer.subscription.deleted", data: { object: { id: x.sub } } }); assert.equal((await stare(x.token)).stare, "incheiat");
  st.abonamente.sub_nou3 = { id: "sub_nou3", customer: "cus_9", status: "active", start_date: acum(), metadata: { cont: x.id }, items: { data: [{ price: { id: "price_l" }, current_period_start: acum(), current_period_end: acum() + 30 * 86400 }] } };
  await anunt({ type: "customer.subscription.created", data: { object: { id: "sub_nou3" } } }); c = await stare(x.token); assert.equal(c.stare, "activ"); assert.equal(c.plan, "lunar");
});
test("oprirea în cele 24 de ore: nu se ia nimic, accesul ține până la sfârșit și se poate răzgândi", async () => {
  const x = await cuCard("card4@exemplu.ro", "price_l"); await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } });
  let r = (await cere("POST", "/opreste", { token: x.token })).j; assert.equal(r.seOpreste, true); assert.equal(r.stare, "proba"); assert.equal(r.plan, "lunar"); r = (await cere("POST", "/reia", { token: x.token })).j; assert.equal(r.seOpreste, false);
  await cere("POST", "/opreste", { token: x.token }); st.abonamente[x.sub].status = "canceled"; await anunt({ type: "customer.subscription.deleted", data: { object: { id: x.sub } } });
  assert.equal((await stare(x.token)).stare, "incheiat"); assert.equal(st.facturi[`in_${x.sub}`].amount_due, 0); assert.equal((await cere("POST", "/opreste", { token: x.token })).cod, 404);
});
test("la o reînnoire respinsă rămân 3 zile", async () => {
  const x = await abonat("reinnoire@exemplu.ro", { status: "past_due", trial_end: acum() - 40 * 86400 }); const c = await stare(x.token); assert.equal(c.stare, "activ"); assert.ok(c.accesPana > acum() + 2.9 * 86400 && c.accesPana < acum() + 3.1 * 86400); assert.match(emailuri.at(-1).text, /Mai încercăm 3 zile, timp în care contul rămâne deschis/);
});
test("emailul pleacă prin căsuța domeniului, cu parola și mesajul întregi", async () => {
  const linii = []; let inchis = false, date = false;
  const conexiune = (gresita) => (a, o) => {
    assert.deepEqual(a, { hostname: "mail.exemplu.ro", port: 465 }); assert.equal(o.secureTransport, "on"); let c; const e = new TextEncoder(), pas = { EHLO: "250-mail\r\n250-AUTH LOGIN\r\n250 OK", AUTH: "334 VXNlcm5hbWU6", MAIL: "250 OK", RCPT: "250 OK", DATA: "354 da", QUIT: "221 pa" }; let n = 0;
    return { readable: new ReadableStream({ start(x) { c = x; c.enqueue(e.encode("220 ")); c.enqueue(e.encode("mail\r\n")); } }), writable: new WritableStream({ write(b) {
      const l = new TextDecoder().decode(b); linii.push(l); const k = l.slice(0, 4); if (date) { date = false; c.enqueue(e.encode("250 primit\r\n")); } else if (pas[k]) { if (k === "DATA") date = true; c.enqueue(e.encode(pas[k] + "\r\n")); } else c.enqueue(e.encode(++n === 1 ? "334 UGFzc3dvcmQ6\r\n" : gresita ? "535 nu\r\n" : "235 ok\r\n"));
    } }), close: async () => { inchis = true; } };
  };
  Object.assign(env, { SMTP_SERVER: "mail.exemplu.ro", SMTP_CONT: "noreply@exemplu.ro", SMTP_PAROLA: "parolă!", EMAIL_CONTACT: "contact@exemplu.ro", CONEXIUNE: conexiune(false) });
  try {
    assert.equal((await cere("POST", "/cod", { corp: { email: "smtp@exemplu.ro" } })).cod, 200); assert.ok(inchis); const b = (x) => Buffer.from(x.trim(), "base64").toString();
    assert.deepEqual([b(linii[2]), b(linii[3]), linii[4], linii[5]], ["noreply@exemplu.ro", "parolă!", "MAIL FROM:<noreply@exemplu.ro>\r\n", "RCPT TO:<smtp@exemplu.ro>\r\n"]);
    const m = linii[7]; assert.ok(m.endsWith("\r\n.\r\n") && m.split("\r\n").every((x) => x.length <= 200)); assert.match(m, /^From: =\?UTF-8\?B\?.+\?= <noreply@exemplu\.ro>\r\nTo: <smtp@exemplu\.ro>\r\nReply-To: <contact@exemplu\.ro>/);
    const subiect = [.../^Subject: ([\s\S]*?)\r\nDate/m.exec(m)[1].matchAll(/=\?UTF-8\?B\?(.+?)\?=/g)].map((x) => b(x[1])).join(""), corp = b(/text\/plain[\s\S]*?\r\n\r\n([\s\S]*?)\r\n--/.exec(m)[1]); assert.match(subiect, /^\d{6} este codul tău ȚinCont$/); assert.ok(corp.includes(subiect.slice(0, 6)) && corp.includes("ignoră mesajul") && corp.includes("Scrie codul acesta în aplicație") && !corp.includes("https://"));
    env.CONEXIUNE = conexiune(true); assert.equal((await cere("POST", "/cod", { corp: { email: "smtp2@exemplu.ro" } })).cod, 502);
  } finally { for (const k of ["SMTP_SERVER", "SMTP_CONT", "SMTP_PAROLA", "EMAIL_CONTACT", "CONEXIUNE"]) delete env[k]; }
});

const subiecte = (email) => emailuri.filter((m) => m.to === email).map((m) => m.subject);
test("emailurile de plată: plata trecută, oprirea, retragerea și ștergerea, fiecare o singură dată", async () => {
  const e = "mail1@exemplu.ro", x = await cuCard(e); await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } }); await dupa24(x);
  const f = { id: `in_${x.sub}`, amount_paid: 24999, parent: { subscription_details: { subscription: x.sub, metadata: { cont: x.id } } } };
  for (let i = 0; i < 2; i++) await anunt({ type: "invoice.paid", data: { object: f } });
  assert.deepEqual(subiecte(e).slice(1), ["Ai 24 de ore gratuite în ȚinCont", "Plata a trecut. Mulțumim!"]); assert.match(emailuri.at(-1).text, /Ai plătit: 249,99 lei\nAbonament: Un an\nUrmătoarea plată: \d+ \p{L}+ \d{4}/u); assert.match(emailuri.at(-1).text, /14 zile te poți retrage/);
  // Facturi de 0 lei sau ale altei aplicații din același cont Stripe.
  const n = emailuri.length; await anunt({ type: "invoice.paid", data: { object: { ...f, id: "in_0", amount_paid: 0 } } }); await anunt({ type: "invoice.paid", data: { object: { id: "in_strain", amount_paid: 500, parent: { subscription_details: { subscription: "sub_strain", metadata: {} } } } } }); await anunt({ type: "invoice.paid", data: { object: { id: "in_fara", amount_paid: 500 } } }); assert.equal(emailuri.length, n);
  await cere("POST", "/opreste", { token: x.token }); await anunt({ type: "customer.subscription.updated", data: { object: { id: x.sub } } }); assert.deepEqual(subiecte(e).slice(3), ["Ai oprit abonamentul ȚinCont"]);
  st.plati = [{ id: "ch_mail", paid: true, refunded: false, amount: 24999 }]; await cere("POST", "/retragere", { token: x.token }); assert.equal(subiecte(e).at(-1), "Îți întoarcem 249,99 lei"); st.plati = [];
  await cere("DELETE", "/cont", { token: x.token }); assert.equal(subiecte(e).at(-1), "Contul ȚinCont a fost șters"); assert.equal(subiecte(e).length, 6);
});
test("amintirile: cu câteva ore înainte de prima plată și cu 7 zile înainte de reînnoirea anuală", async () => {
  const pune = (id, t) => env.DB.prepare("UPDATE conturi SET taxare = ? WHERE id = ?").bind(t, id).run(), ruleaza = () => server.scheduled({}, env);
  const a = await cuCard("mail2@exemplu.ro", "price_l"); await anunt({ type: "customer.subscription.created", data: { object: { id: a.sub } } }); st.abonamente[a.sub].default_payment_method = { card: { last4: "4242" } };
  await ruleaza(); assert.equal(subiecte("mail2@exemplu.ro").length, 2, "încă devreme"); await pune(a.id, acum() + 3 * 3600); await ruleaza(); await ruleaza();
  assert.match(subiecte("mail2@exemplu.ro")[2], /^La \d\d:\d\d se ia prima plată$/); assert.equal(subiecte("mail2@exemplu.ro").length, 3); assert.match(emailuri.at(-1).text, /Se iau: 29,99 lei[\s\S]*Cardul: •••• 4242/);
  const b = await cuCard("mail3@exemplu.ro"); await anunt({ type: "customer.subscription.created", data: { object: { id: b.sub } } }); await dupa24(b); await pune(b.id, acum() + 8 * 86400); await ruleaza(); assert.equal(subiecte("mail3@exemplu.ro").length, 2);
  await pune(b.id, acum() + 6.9 * 86400 | 0); await ruleaza(); await ruleaza(); assert.match(subiecte("mail3@exemplu.ro")[2], /^Abonamentul se reînnoiește pe \d+ \p{L}+$/u); assert.equal(subiecte("mail3@exemplu.ro").length, 3);
});
test("fără parola căsuței nu pleacă nimic și nimic nu se oprește", async () => {
  delete env.EMAIL_PORNIT; const n = emailuri.length;
  try { const x = await cuCard("mail4@exemplu.ro"); assert.equal((await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } })).cod, 200); assert.equal((await stare(x.token)).stare, "proba"); assert.equal(emailuri.length, n + 1, "doar codul de intrare al testului"); assert.equal((await cere("GET", "/")).j.email, false); } finally { env.EMAIL_PORNIT = "1"; }
});
test("un email care nu pleacă se încearcă din nou la următorul anunț", async () => {
  const x = await cuCard("mail5@exemplu.ro"), bun = env.EMAIL; env.EMAIL = { send: async () => { throw new Error("cădere"); } }; const a = () => anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } });
  try { assert.equal((await a()).cod, 200); } finally { env.EMAIL = bun; } await a(); assert.equal(subiecte("mail5@exemplu.ro").at(-1), "Ai 24 de ore gratuite în ȚinCont");
});

test("butonul de intrare e doar în emailul cerut din browser, iar celelalte butoane pot porni aplicația", async () => {
  await cere("POST", "/cod", { corp: { email: "buton@exemplu.ro", buton: "da" } }); let m = emailuri.at(-1); assert.ok(m.text.includes(`https://tincont.electrofield.ro/app/#/intra/buton%40exemplu.ro/${m.subject.slice(0, 6)}`));
  await cere("POST", "/cod", { corp: { email: "faraButon@exemplu.ro" } }); m = emailuri.at(-1); assert.ok(!m.text.includes("https://")); assert.match(m.text, /Scrie codul acesta în aplicație/);
  assert.ok(emailuri.filter((x) => /plat[ăa]|24 de ore|abonament/i.test(x.subject)).every((x) => x.text.includes("https://tincont.electrofield.ro/deschide")));
});

/** Un om intrat în cont, care nu a pus încă nici cardul. */
async function intrat(email) { env.CARD_INTAI = "1"; try { const c = await cont(email); return { ...c, id: (await env.DB.prepare("SELECT id FROM conturi WHERE email = ?").bind(email).first()).id }; } finally { delete env.CARD_INTAI; } }
test("administrarea: doar pentru adresa din ADMIN, fără card", async () => {
  const x = await cuCard("om1@exemplu.ro"); for (const [m, c] of [["GET", "/admin"], ["GET", `/admin/cont?id=${x.id}`], ["POST", "/admin/actiune"]]) assert.equal((await cere(m, c, { token: x.token, ...(m === "POST" ? { corp: { id: x.id, cheie: "gratuit-30" } } : {}) })).cod, 404);
  assert.equal((await cere("GET", "/admin")).cod, 401); assert.equal((await stare(x.token)).admin, undefined);
  const s = await intrat("sef@exemplu.ro"), v = await stare(s.token); assert.equal(v.admin, true); assert.equal(v.stare, "activ"); assert.ok(v.accesPana > acum()); assert.equal((await cere("POST", "/plata", { token: s.token, corp: {} })).cod, 409);
  assert.equal((await cere("PUT", "/evidenta", { token: s.token, corp: { baza: 0, date: evidenta("a") } })).cod, 200, "adminul își poate ține și evidența");
  const sef = env.ADMIN; delete env.ADMIN; try { assert.equal((await cere("GET", "/admin", { token: s.token })).cod, 404, "fără variabilă nu e nimeni administrator"); } finally { env.ADMIN = sef; }
});
test("administrarea: lista, căutarea, detaliile și acțiunile", async () => {
  const { token } = await intrat("sef@exemplu.ro"), ad = async (c) => (await cere("GET", c, { token })).j, act = (id, cheie) => cere("POST", "/admin/actiune", { token, corp: { id, cheie } }), chei = async (id) => (await ad(`/admin/cont?id=${id}`)).actiuni.map((a) => a.cheie);
  const nou = await intrat("adm.nou@exemplu.ro"), p = await cuCard("adm.platit@exemplu.ro", "price_l"); await anunt({ type: "customer.subscription.created", data: { object: { id: p.sub } } });
  let l = await ad("/admin?cauta=ADM."); assert.equal(l.total, 2); assert.deepEqual(l.conturi.map((c) => [c.email, c.stare]).sort(), [["adm.nou@exemplu.ro", "nou"], ["adm.platit@exemplu.ro", "proba"]]);
  assert.equal(l.filtre[0].n, l.filtre.slice(1).reduce((t, f) => t + f.n, 0)); assert.ok(!(await ad("/admin?cauta=sef@")).total, "contul adminului nu apare la clienți"); assert.equal((await ad("/admin?cauta=adm.&stare=nou")).total, 1); assert.ok(!JSON.stringify(l).includes("client_stripe"));
  // Acces gratuit, apoi oprit
  assert.deepEqual(await chei(nou.id), ["gratuit-7", "gratuit-30", "gratuit-365", "deconecteaza", "sterge"]); assert.match((await act(nou.id, "gratuit-30")).j.mesaj, /^Acces gratuit până pe \d+ \p{L}+ \d{4}\.$/u);
  let v = await stare(nou.token); assert.equal(v.stare, "gratuit"); assert.ok(Math.abs(v.accesPana - acum() - 30 * 86400) < 5); assert.equal((await act(nou.id, "gratuit-0")).cod, 200); assert.equal((await stare(nou.token)).stare, "incheiat"); assert.equal((await act(nou.id, "gratuit-0")).cod, 409); assert.equal((await act(nou.id, "orice")).cod, 409); assert.equal((await act("nimeni", "sterge")).cod, 404);
  // Oricâte zile, și mai puține decât are deja; ce vede clientul vine odată cu detaliile.
  const zile = async (id) => (await ad(`/admin/cont?id=${id}`)).zile; assert.equal((await zile(nou.id)).acum, 0); for (const n of [7, 2, 1, 400]) { assert.equal((await act(nou.id, `gratuit-${n}`)).cod, 200); assert.ok(Math.abs((await stare(nou.token)).accesPana - acum() - n * 86400) < 5); assert.equal((await zile(nou.id)).acum, n); } for (const n of ["3651", "-1", "1.5", "02", ""]) assert.equal((await act(nou.id, `gratuit-${n}`)).cod, 409);
  let w = (await ad(`/admin/cont?id=${nou.id}`)).vedere; assert.equal(w.stare, "gratuit"); assert.equal(w.email, "adm.nou@exemplu.ro"); await act(nou.id, "gratuit-0"); assert.equal((await ad(`/admin/cont?id=${nou.id}`)).vedere.stare, "incheiat");
  // În proba cu cardul pus se mută prima plată.
  assert.equal((await zile(p.id)).min, 1); assert.match((await act(p.id, "gratuit-3")).j.mesaj, /^Prima plată se mută pe/); assert.ok(Math.abs((await stare(p.token)).seTaxeaza - acum() - 3 * 86400) < 5); assert.equal((await act(p.id, "gratuit-0")).cod, 409);
  // Abonamentul
  await dupa24(p); assert.equal(await zile(p.id), undefined); const venit = (await ad("/admin")).cifre[0]; assert.match(venit.detaliu, /^\d+ pe lună, \d+ pe an/); assert.deepEqual(await chei(p.id), ["opreste", "inchide", "deconecteaza", "sterge"]);
  await act(p.id, "opreste"); assert.equal((await stare(p.token)).seOpreste, true); await act(p.id, "reia"); assert.equal((await stare(p.token)).seOpreste, false);
  st.plati = [{ id: "ch_adm", paid: true, refunded: false, amount: 2999, status: "succeeded", created: acum() }, { id: "ch_nu", paid: false, refunded: false, amount: 2999, status: "failed", created: acum() }];
  const d = await ad(`/admin/cont?id=${p.id}`); assert.deepEqual(d.plati.map((y) => [y.valoare, y.detaliu]), [["29,99 lei", "plătit"], ["29,99 lei", "refuzată de bancă"]]); assert.equal(d.actiuni.find((a) => a.cheie === "banii").nume, "Dă înapoi 29,99 lei");
  assert.equal((await act(p.id, "banii")).j.mesaj, "29,99 lei se întorc pe cardul clientului."); assert.equal((await stare(p.token)).stare, "incheiat"); assert.match(emailuri.at(-1).text, /^Banii sunt pe drum\n\nȚi-am întors banii/); assert.equal((await act(p.id, "banii")).cod, 409, "banii nu pleacă de două ori"); st.plati = [];
  // Deconectarea și ștergerea
  assert.match((await act(p.id, "deconecteaza")).j.mesaj, /^Am deconectat 1 dispozitiv\.$/); assert.equal((await cere("GET", "/cont", { token: p.token })).cod, 401); await act(p.id, "sterge"); assert.equal((await cere("GET", `/admin/cont?id=${p.id}`, { token })).cod, 404);
  const eu = (await env.DB.prepare("SELECT id FROM conturi WHERE email = 'sef@exemplu.ro'").first()).id; assert.deepEqual(await chei(eu), [], "adminul nu se poate șterge din greșeală");
});

test("panoul: încasările se numără o singură dată, returul le scade, iar ziua se ține minte", async () => {
  const { token } = await intrat("sef@exemplu.ro"), ia = async (q = "") => (await cere("GET", "/admin" + q, { token })).j, g = (d, k) => d.grafice.find((x) => x.cheie === k), inainte = g(await ia(), "incasari").puncte.at(-1).valoare;
  const x = await cuCard("panou@exemplu.ro", "price_l"); await anunt({ type: "customer.subscription.created", data: { object: { id: x.sub } } }); await dupa24(x);
  const f = { id: "in_panou", amount_paid: 2999, parent: { subscription_details: { subscription: x.sub, metadata: { cont: x.id } } } }; for (let i = 0; i < 2; i++) await anunt({ type: "invoice.paid", data: { object: f } });
  let d = await ia("?perioada=7"); assert.equal(g(d, "incasari").puncte.length, 7); assert.equal(g(d, "incasari").puncte.at(-1).valoare, inainte + 2999); assert.equal(g(d, "incasari").puncte.reduce((t, p) => t + p.valoare, 0), inainte + 2999); assert.ok(g(d, "drum").puncte[2].valoare >= 1);
  assert.equal(g(await ia("?perioada=365"), "incasari").puncte.length, 12); assert.equal((await ia("?perioada=9")).perioada, "30");
  st.plati = [{ id: "ch_panou", paid: true, refunded: false, amount: 2999, status: "succeeded", created: acum() }]; await cere("POST", "/admin/actiune", { token, corp: { id: x.id, cheie: "banii" } }); st.plati = []; assert.equal(g(await ia(), "incasari").puncte.at(-1).valoare, inainte);
  await server.scheduled({}, env); const z = (await env.DB.prepare("SELECT * FROM zile").all()).results; assert.equal(z.length, 1); assert.equal(z[0].abonati, g(await ia(), "abonati").puncte.at(-1).valoare); await server.scheduled({}, env); assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM zile").first()).n, 1);
});
test("panoul cu date de exemplu nu amestecă nimic adevărat și sumele se potrivesc", async () => {
  const { token } = await intrat("sef@exemplu.ro");
  for (const p of ["7", "30", "365"]) {
    const t = (await cere("GET", `/admin?exemplu=1&perioada=${p}`, { token })).j, a = (k) => t.grafice.find((x) => x.cheie === k), suma = (k) => a(k).puncte.reduce((s, y) => s + y.valoare, 0);
    assert.equal(t.exemplu, true); assert.deepEqual(t.conturi, []); assert.ok(!JSON.stringify(t).includes("@")); for (const x of t.grafice) assert.ok(suma(x.cheie) > 0 && !("gol" in x), `${p} ${x.cheie}`);
    assert.equal(Number(a("incasari").total.replace(/[^\d]/g, "")), suma("incasari")); assert.equal(Number(a("noi").total), suma("noi")); assert.equal(suma("stari"), a("drum").puncte[0].valoare); const d = a("drum").puncte.map((y) => y.valoare); assert.ok(d[0] >= d[1] && d[1] >= d[2]); assert.match(a("incasari").detaliu, /dinainte$/);
  }
});

const anaf = (g, x = {}) => ({ date_generale: { cui: 12345674, denumire: "MARIN ANA PERSOANĂ FIZICĂ AUTORIZATĂ", adresa: "JUD. BIHOR, MUN. ORADEA,  STR. EXEMPLU, NR.1", nrRegCom: "F2024000001057", cod_CAEN: "6210", data_inregistrare: "2024-05-01", forma_organizare: "", forma_juridica: "", ...g }, inregistrare_scop_Tva: { scpTVA: false }, stare_inactiv: { statusInactivi: false, dataRadiere: "" }, ...x });
test("CUI: forma și numele se citesc din denumirea ANAF", () => {
  for (const [d, f] of [["MARIN ANA PERSOANA FIZICA AUTORIZATA", "pfa"], ["MARIN ANA P.F.A.", "pfa"], ["MARIN ANA ÎNTREPRINDERE INDIVIDUALĂ", "ii"], ["MARIN ANA I.I.", "ii"], ["MARIN ÎNTREPRINDERE FAMILIALĂ", "if"], ["CABINET MEDICAL INDIVIDUAL DR. MARIN ANA", "cabinet"], ["MARIN ANA CABINET AVOCAT", "cabinet"], ["CABINETE MEDICALE ASOCIATE MARIN", "asociate"], ["SOCIETATEA PROFESIONALĂ NOTARIALĂ MARIN", "asociate"], ["MARIN ANA", null]]) assert.equal(formaDin(d), f, d);
  assert.equal(formaDin("MARIN ANA PERSOANA FIZICA", "F05/1/2020"), "pfa"); assert.equal(formaDin("LIIA MARIN", ""), null);
  assert.equal(numeFrumos("MARIN-POP ŞTEFANA  PERSOANĂ FIZICĂ AUTORIZATĂ"), "Marin-Pop Ștefana PFA"); assert.equal(numeFrumos("CABINET MEDICAL DR.MARIN ANA"), "Cabinet Medical Dr.Marin Ana"); assert.equal(numeFrumos("MARIN ANA INTREPRINDERE INDIVIDUALA"), "Marin Ana II");
  assert.ok(cuiValid("12345674")); assert.ok(!cuiValid("12345675")); assert.ok(!cuiValid("1"));
  const x = dinAnaf(anaf({})); assert.deepEqual(x, { cui: "12345674", denumire: "MARIN ANA PERSOANĂ FIZICĂ AUTORIZATĂ", nume: "Marin Ana PFA", forma: "pfa", regCom: "F2024000001057", adresa: "JUD. BIHOR, MUN. ORADEA, STR. EXEMPLU, NR.1", caen: "6210", deLa: "2024-05-01", potrivit: true });
  const nu = (g, y) => { const z = dinAnaf(anaf(g, y)); assert.equal(z.potrivit, false); return z.mesaj; };
  assert.match(nu({ denumire: "EXEMPLU SRL", nrRegCom: "J2020000001057", forma_organizare: "PERSOANA JURIDICA", forma_juridica: "SOCIETATE COMERCIALĂ CU RĂSPUNDERE LIMITATĂ" }), /nu pentru SRL/); assert.match(nu({ denumire: "ASOCIAŢIA DE PROPRIETARI X", nrRegCom: "", forma_organizare: "ASOCIATIE DE PROPRIETARI", forma_juridica: "ALTE FORME JURIDICE" }), /asociații/);
  assert.match(nu({}, { inregistrare_scop_Tva: { scpTVA: true } }), /plătitor de TVA/); assert.match(nu({}, { stare_inactiv: { dataRadiere: "2025-01-01" } }), /radiată/); const i = dinAnaf(anaf({}, { stare_inactiv: { statusInactivi: true } })); assert.ok(i.potrivit && /inactiv/.test(i.mesaj));
});
test("CUI: căutarea cere cont, verifică cifrele și spune clar când ANAF nu răspunde", async () => {
  const x = await intrat("cui@exemplu.ro"), vechi = globalThis.fetch, cauta = (cui) => cere("POST", "/firma", { token: x.token, corp: { cui } }); let trimis, da = () => Response.json({ found: [anaf({})], notFound: [] });
  assert.equal((await cere("POST", "/firma", { corp: { cui: "12345674" } })).cod, 401); globalThis.fetch = async (u, o) => String(u).includes("anaf.ro") ? (trimis = JSON.parse(o.body), da()) : vechi(u, o);
  try {
    assert.equal((await cauta(" RO 123 456 74 ")).j.nume, "Marin Ana PFA"); assert.equal(trimis[0].cui, 12345674); assert.match(trimis[0].data, /^\d{4}-\d\d-\d\d$/); trimis = null; assert.equal((await cauta("12345675")).cod, 400); assert.equal(trimis, null);
    da = () => Response.json({ found: [], notFound: [12345674] }); assert.equal((await cauta("12345674")).cod, 404); da = () => new Response("<html>", { status: 200 }); assert.equal((await cauta("12345674")).cod, 502); da = () => { throw new Error("cădere"); }; assert.equal((await cauta("12345674")).cod, 502);
  } finally { globalThis.fetch = vechi; }
});
