import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { createHmac } from "node:crypto";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";
import server from "../src/index.js";

// Baza și depozitul de documente sunt cele reale din Cloudflare, rulate local. Emailul și Stripe sunt false.
let mf, env;
const emailuri = [], st = { abonamente: {}, cereri: [], plati: [] };
const acum = () => Math.floor(Date.now() / 1000);
const evidenta = (n) => JSON.stringify({ versiune: 1, nume: n });

globalThis.fetch = async (url, o) => {
  const u = new URL(url), corp = Object.fromEntries(new URLSearchParams(o.body ?? u.search));
  assert.equal(u.hostname, "api.stripe.com");
  st.cereri.push({ m: o.method, cale: u.pathname.slice(4), corp });
  const p = u.pathname.slice(4).split("/");
  if (p[0] === "checkout") return Response.json({ url: "https://checkout.stripe.com/x" });
  if (p[0] === "billing_portal") return Response.json({ url: "https://billing.stripe.com/x" });
  if (p[0] === "charges") return Response.json({ data: st.plati });
  if (p[0] === "refunds") { st.plati.find((x) => x.id === corp.charge).refunded = true; return Response.json({}); }
  const a = st.abonamente[p[1]];
  if (!a) return Response.json({ error: { code: "resource_missing" } }, { status: 404 });
  if (o.method === "DELETE") a.status = "canceled";
  return Response.json(a);
};

before(async () => {
  mf = new Miniflare({ modules: true, script: "export default { fetch() { return new Response() } }", compatibilityDate: "2026-06-01", d1Databases: ["DB"], r2Buckets: ["DOCUMENTE"] });
  const b = await mf.getBindings();
  env = { DB: b.DB, DOCUMENTE: b.DOCUMENTE, EMAIL: { send: async (m) => { emailuri.push(m); } }, CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", STRIPE_CHEIE: "sk", STRIPE_ANUNTURI: "whsec", PRET_LUNAR: "price_l", PRET_ANUAL: "price_a" };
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
