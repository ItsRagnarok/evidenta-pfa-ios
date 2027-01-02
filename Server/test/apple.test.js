import { test, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { createHash, createHmac } from "node:crypto";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";
import { certificat, RADACINA, radacinaDeProba, stareaDin, verificaJWS, verificaLant } from "../src/apple.js";
import server from "../src/index.js";
import { exemplu } from "../src/recenzie.js";
import { MIGRARE, deRulat, migreaza } from "../unelte/migreaza.js";
import { ADEVARATE, AN, PACHET, cheie, jws, lant, magazin } from "./lant.js";

let mf, env; const emailuri = [], st = { ab: {}, facturi: {}, cereri: [], cade: false, pica: [], intorsi: new Set() }, cheieApi = cheie(), M = magazin(cheieApi), ZI = 86400;
const acum = () => Math.floor(Date.now() / 1000), evidenta = (n) => JSON.stringify({ versiune: 1, nume: n });
globalThis.fetch = async (adresa, o) => {
  const a = M.raspunde(String(adresa), o); if (a) return a; const u = new URL(adresa), c = Object.fromEntries(new URLSearchParams(o.body ?? u.search)), p = u.pathname.slice(4).split("/"); assert.equal(u.hostname, "api.stripe.com"); st.cereri.push({ m: o.method, cale: p.join("/"), c, odata: o.headers["Idempotency-Key"] }); if (st.cade) return Response.json({ error: {} }, { status: 500 });
  { const i = st.pica.indexOf(`${o.method} ${p[0]}`); if (i >= 0) { st.pica.splice(i, 1); return Response.json({ error: {} }, { status: 500 }); } } // o singură dată
  if (p[0] === "checkout") return Response.json({ url: "https://checkout.stripe.com/x" }); if (p[0] === "refunds") { const gata = st.intorsi.has(c.payment_intent); st.intorsi.add(c.payment_intent); return gata ? Response.json({ error: { code: "charge_already_refunded" } }, { status: 400 }) : Response.json({}); } if (p[0] === "charges") return Response.json({ data: [] });
  if (p[0] === "invoices") { const f = st.facturi[p[1]]; if (p[2] === "void") f.status = "void"; return Response.json(f); }
  const s = st.ab[p[1]]; if (o.method === "DELETE") s.status = "canceled"; if (c.cancel_at_period_end) s.cancel_at_period_end = c.cancel_at_period_end === "true"; return Response.json(s);
};
const ruleaza = async (DB, sql) => { for (const s of sql.replace(/--.*$/gm, "").split(";").filter((x) => x.trim())) await DB.prepare(s).run(); }, SCHEMA = readFileSync(new URL("../schema.sql", import.meta.url), "utf8");
before(async () => {
  mf = new Miniflare({ modules: true, script: "export default { fetch() { return new Response() } }", compatibilityDate: "2026-06-01", d1Databases: ["DB", "VECHE"] }); const b = await mf.getBindings();
  env = { DB: b.DB, VECHE: b.VECHE, EMAIL: { send: async (m) => { emailuri.push(m); } }, EMAIL_PORNIT: "1", CHEIE_DATE: Buffer.alloc(32, 7).toString("base64"), EXPEDITOR: "cont@exemplu.ro", PROBA_ORE: "24", CARD_INTAI: "1", STRIPE_CHEIE: "sk", PRET_LUNAR: "price_l", PRET_ANUAL: "price_a", ADMIN: "sef@exemplu.ro", APPLE_CHEIE: cheieApi.privateKey.export({ type: "pkcs8", format: "pem" }), APPLE_CHEIE_ID: "CHEIA1", APPLE_EMITENT: "emitent-1" };
  await ruleaza(env.DB, SCHEMA); radacinaDeProba(M.l.rad.toString("base64"));
});
after(() => { radacinaDeProba(null); return mf.dispose(); });
beforeEach(async () => { M.cade = st.cade = false; st.pica = []; M.cereri.length = st.cereri.length = 0; await env.DB.prepare("DELETE FROM limite").run(); });

async function cere(metoda, cale, { token, corp, ip = "1.2.3.4" } = {}) { const r = await server.fetch(new Request(`https://api.exemplu.ro${cale}`, { method: metoda, headers: { "CF-Connecting-IP": ip, ...(token ? { Authorization: `Bearer ${token}` } : {}) }, body: corp && JSON.stringify(corp) }), env), b = Buffer.from(await r.arrayBuffer()); let j; try { j = JSON.parse(b); } catch {} return { cod: r.status, j, b }; }
async function cont(email) { assert.equal((await cere("POST", "/cod", { corp: { email } })).cod, 200); const r = await cere("POST", "/intra", { corp: { email, cod: emailuri.at(-1).subject.slice(0, 6) } }); assert.equal(r.cod, 200); return { token: r.j.token, id: r.j.cont.id, email }; }
const pune = (c, jws) => cere("POST", "/apple", { token: c.token, corp: { jws } }), stare = async (c) => (await cere("GET", "/cont", { token: c.token })).j, anunt = (signedPayload) => cere("POST", "/apple/anunturi", { corp: { signedPayload } });
const rand = (c) => env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(c.id).first(), camp = (c, s) => env.DB.prepare(`UPDATE conturi SET ${s} WHERE id = ?`).bind(c.id).run(), incasat = async () => (await env.DB.prepare("SELECT COALESCE(SUM(suma), 0) AS s FROM incasari").first()).s;
const subiecte = (c) => emailuri.filter((m) => m.to === c.email).map((m) => m.subject).filter((s) => !/este codul tău/.test(s)), ora = () => server.scheduled({}, env);
/** Un cont cu abonament Apple deja legat. */
async function cuApple(email, o) { const c = await cont(email), a = M.cumpara({ token: c.id, ...o }); const r = await pune(c, a.jws); assert.equal(r.cod, 200); return { ...c, ...a, r: r.j }; }
/** Un anunț Stripe semnat ca al lor. */
async function anuntStripe(type, object) { env.STRIPE_ANUNTURI = "w"; const b = JSON.stringify({ type, data: { object } }), t = acum(); return (await server.fetch(new Request("https://api.exemplu.ro/stripe", { method: "POST", body: b, headers: { "Stripe-Signature": `t=${t},v1=${createHmac("sha256", "w").update(`${t}.${b}`).digest("hex")}` } }), env)).status; }
/** Omul termină o pagină de plată Stripe deschisă mai demult. */
function platitStripe(c, id, suma = 24999) { st.ab[id] = { id, customer: "cus_5", status: "active", start_date: acum(), latest_invoice: `in_${id}`, metadata: { cont: c.id }, items: { data: [{ price: { id: suma > 10000 ? "price_a" : "price_l" }, current_period_start: acum(), current_period_end: acum() + 30 * ZI }] } }; st.facturi[`in_${id}`] = { id: `in_${id}`, status: "paid", amount_paid: suma, parent: { subscription_details: { subscription: id, metadata: { cont: c.id } } }, payments: { data: [{ status: "paid", amount_paid: suma, payment: { payment_intent: `pi_${id}` } }] } }; return id; }
/** Un cont cu abonament Stripe, scris direct ca după anunțul lor. */
async function cuStripe(email, o = {}) { const c = await cont(email), id = `sub_${email.split("@")[0]}`, s = st.ab[id] = { id, customer: "cus_1", status: "active", start_date: acum() - 40 * ZI, latest_invoice: `in_${id}`, metadata: { cont: c.id }, items: { data: [{ price: { id: "price_a" }, current_period_start: acum(), current_period_end: acum() + 100 * ZI }] }, ...o }; st.facturi[`in_${id}`] = { id: `in_${id}`, status: s.status === "past_due" ? "open" : "paid", payments: { data: [{ status: "paid", amount_paid: 24999, payment: { payment_intent: `pi_${id}` } }] } }; await camp(c, `client_stripe = 'cus_1', abonament = '${id}', stare = '${s.status}', plan = 'anual', platit_pana = ${s.status === "past_due" ? 0 : acum() + 100 * ZI}, taxare = ${acum() + 100 * ZI}, proba_luata = 1`); return { ...c, sub: id, s }; }

test("rădăcina fixată e Apple Root CA - G3 și un lanț Apple adevărat trece de ea", async () => {
  assert.equal(createHash("sha256").update(Buffer.from(RADACINA, "base64")).digest("hex").toUpperCase(), "63343ABFB89A6A03EBB57E9B3F5FA7BE7C4F5C756F3017B3A8C488C3653E9179"); const c = certificat(Buffer.from(RADACINA, "base64")); assert.equal(c.subiect, c.emitent); assert.ok(c.ca);
  const x5c = [...ADEVARATE, RADACINA], cand = Date.UTC(2025, 10, 1); await verificaLant(x5c, cand, RADACINA); await assert.rejects(verificaLant(x5c, Date.UTC(2040, 0, 1), RADACINA), /expirat/); await assert.rejects(verificaLant(x5c, cand), /străin/, "cu altă rădăcină"); await assert.rejects(verificaLant(M.l.x5c, Date.now(), RADACINA), /străin/, "lanțul de probă nu trece de rădăcina adevărată");
  for (const i of [30, 300, 700]) { const b = Buffer.from(ADEVARATE[0], "base64"); b[i] ^= 1; await assert.rejects(verificaLant([b.toString("base64"), ADEVARATE[1], RADACINA], cand, RADACINA)); }
});
test("verificarea merge și în motorul Cloudflare, fără nodejs_compat", async () => {
  const w = new Miniflare({ modules: [{ type: "ESModule", path: "w.js", contents: "import { verificaLant, verificaJWS, RADACINA, radacinaDeProba } from './apple.js'; export default { async fetch(c) { const x = await c.json(); await verificaLant([...x.a, RADACINA], x.la, RADACINA); radacinaDeProba(x.rad); const d = await verificaJWS(x.bun); let rau = false; try { await verificaJWS(x.rau); } catch { rau = true; } return Response.json({ d: d.ceva, rau }); } }" }, { type: "ESModule", path: "apple.js", contents: readFileSync(new URL("../src/apple.js", import.meta.url), "utf8") }], compatibilityDate: "2026-06-01" });
  try { const r = await w.dispatchFetch("https://x.ro", { method: "POST", body: JSON.stringify({ a: ADEVARATE, la: Date.UTC(2025, 10, 1), rad: M.l.rad.toString("base64"), bun: M.semneaza({ ceva: 7 }), rau: jws(lant(), { ceva: 7 }) }) }); assert.deepEqual(await r.json(), { d: 7, rau: true }); } finally { await w.dispose(); }
});
test("cumpărarea din App Store deschide contul, cu aceleași câmpuri ca înainte și fără emailuri", async () => {
  const c = await cont("a1@exemplu.ro"); let v = await stare(c); assert.equal(v.stare, "nou"); assert.equal(v.sursa, null); assert.equal(v.id, c.id); const chei = Object.keys(v);
  const a = M.cumpara({ proba: true, token: c.id.toUpperCase() }), r = await pune(c, a.jws); assert.equal(r.cod, 200); assert.deepEqual(Object.keys(r.j), chei); assert.deepEqual(r.j, await stare(c));
  assert.deepEqual({ ...r.j, accesPana: 0, seTaxeaza: 0 }, { id: c.id, email: c.email, stare: "proba", plan: "anual", seTaxeaza: 0, accesPana: 0, proba: false, abonament: true, seOpreste: false, sursa: "apple", revizie: 0 }); assert.equal(r.j.seTaxeaza, Math.floor(a.a.t.expiresDate / 1000)); assert.ok(r.j.accesPana >= r.j.seTaxeaza);
  assert.equal((await cere("PUT", "/evidenta", { token: c.token, corp: { baza: 0, date: evidenta("A") } })).cod, 200); assert.equal(await incasat(), 0, "proba e gratuită");
  // Aceeași cumpărare trimisă din nou, apoi prima plată
  assert.equal((await pune(c, a.jws)).cod, 200); M.reinnoieste(a.orig); assert.equal((await anunt(M.anunt("DID_RENEW", a.orig))).cod, 200); await anunt(M.anunt("DID_RENEW", a.orig)); v = await stare(c); assert.equal(v.stare, "activ"); assert.ok(v.accesPana > acum() + 364 * ZI); assert.equal(await incasat(), 24999, "o plată se numără o dată");
  assert.deepEqual(subiecte(c), [], "pentru App Store nu pleacă emailurile noastre de plată"); assert.equal((await rand(c)).a_platit, 1);
});
test("la un abonament din App Store, butoanele Stripe spun unde se schimbă", async () => {
  const c = await cuApple("a2@exemplu.ro", { plan: "lunar" }); assert.equal(c.r.plan, "lunar");
  for (const r of ["/plata", "/opreste", "/reia", "/portal", "/retragere"]) { const x = await cere("POST", r, { token: c.token, corp: {} }); assert.equal(x.cod, 409, r); assert.match(x.j.eroare, /App Store.*iPhone: Configurări, numele tău, Abonamente/, r); } assert.match((await cere("POST", "/retragere", { token: c.token })).j.eroare, /reportaproblem\.apple\.com/);
  assert.equal(st.cereri.length, 0, "Stripe nu e întrebat"); assert.deepEqual((await cere("GET", "/plati", { token: c.token })).j, { plati: [], card: "" });
});
test("semnăturile false, lanțurile străine și cumpărările altor aplicații sunt refuzate fără să întrebăm Apple", async () => {
  const c = await cont("a3@exemplu.ro"), { a } = M.cumpara({ token: c.id }), t = a.t, bun = M.semneaza(t), [cap, corp, semn] = bun.split("."), b = (x) => Buffer.from(JSON.stringify(x)).toString("base64url"), cu = (o) => jws(lant({ radacina: M.l.r, ...o }), t);
  // Aceeași rădăcină ca a probelor trece; deci ce pică mai jos pică din motivul scris.
  assert.equal((await pune(c, cu({}))).cod, 200); M.cereri.length = 0;
  const rele = { "altă rădăcină": jws(lant(), t), "fără semnul Apple pe frunză": cu({ frunza: null }), "semnul greșit pe frunză": cu({ frunza: "1.2.840.113635.100.6.2.1" }), "fără semnul Apple la mijloc": cu({ mijloc: null }), "mijlocul nu e autoritate": cu({ ca: false }), "alt emitent": cu({ emitentMijloc: "X" }), "frunza e autoritate": cu({ frunzaCA: true }), "frunză expirată": cu({ zile: { de: Date.now() - 2 * AN, pana: Date.now() - AN } }), "mijloc expirat": cu({ zileMijloc: { de: Date.now() - 2 * AN, pana: Date.now() - AN } }), "altă curbă": jws(lant({ radacina: M.l.r, curba: "P-384" }), t),
    "lanț de două": M.semneaza(t, { x5c: M.l.x5c.slice(0, 2) }), "lanț de patru": M.semneaza(t, { x5c: [...M.l.x5c, M.l.x5c[2]] }), "fără lanț": M.semneaza(t, { x5c: undefined }), "lanț stricat": M.semneaza(t, { x5c: ["AAAA", "MIID", ""] }), "alg none": M.semneaza(t, { alg: "none" }), "alg HS256": M.semneaza(t, { alg: "HS256" }), "conținut schimbat": `${cap}.${b({ ...t, signedDate: Date.now(), expiresDate: 9e12 })}.${semn}`, "fără semnătură": `${cap}.${corp}.`, "semnătură tăiată": bun.slice(0, -4), "din viitor": M.semneaza({ ...t, signedDate: Date.now() + AN }), "fără dată": M.semneaza({ ...t, signedDate: undefined }),
    "altă aplicație": M.semneaza({ ...t, bundleId: "ro.altceva" }), "alt produs": M.semneaza({ ...t, productId: "ro.evidentapfa.pro.viata" }), "produs din prototip": M.semneaza({ ...t, productId: "constructor" }), "alt fel de produs": M.semneaza({ ...t, type: "Consumable" }), "făcut în Xcode": M.semneaza({ ...t, environment: "Xcode" }), "din familie": M.semneaza({ ...t, inAppOwnershipType: "FAMILY_SHARED" }), "număr cu cale": M.semneaza({ ...t, originalTransactionId: "1/../2" }), gol: "", număr: 5, listă: [bun], "a.b.c": "a.b.c" };
  for (const [n, j] of Object.entries(rele)) { await env.DB.prepare("DELETE FROM limite").run(); const r = await pune(c, j); assert.equal(r.cod, 400, n); assert.match(r.j.eroare, /App Store nu a confirmat/); assert.equal((await anunt(j)).cod, 400, `anunț: ${n}`); } assert.equal(M.cereri.length, 0);
  assert.equal((await cere("POST", "/apple", { corp: { jws: bun } })).cod, 401); assert.equal((await cere("POST", "/apple/anunturi")).cod, 400);
  // Anunțuri semnate bine, dar despre altă aplicație, sau cu o tranzacție dinăuntru falsă
  const an = (data) => M.semneaza({ notificationType: "DID_RENEW", data: { bundleId: PACHET, environment: "Production", signedTransactionInfo: bun, ...data } }); for (const d of [{ bundleId: "ro.altceva" }, { environment: "Sandbox" }, { environment: "Xcode" }, { signedTransactionInfo: jws(lant(), t) }, { signedTransactionInfo: M.semneaza({ ...t, bundleId: "ro.altceva" }) }]) assert.equal((await anunt(an(d))).cod, 400, JSON.stringify(Object.keys(d))); assert.equal(M.cereri.length, 0);
  env.APPLE_APLICATIE = "999"; try { assert.equal((await anunt(an({ appAppleId: 123 }))).cod, 400); assert.equal((await anunt(an({ appAppleId: 999 }))).cod, 200); } finally { delete env.APPLE_APLICATIE; }
  assert.equal((await anunt(M.semneaza({ notificationType: "TEST", data: { bundleId: PACHET, environment: "Sandbox" } }))).cod, 200); assert.equal((await anunt(M.semneaza({ notificationType: "RENEWAL_EXTENSION", summary: {} }))).cod, 200);
});
test("aceeași cumpărare nu deschide două conturi", async () => {
  const a = await cuApple("b1@exemplu.ro"), b = await cont("b2@exemplu.ro"); let r = await pune(b, a.jws); assert.equal(r.cod, 409); assert.match(r.j.eroare, /alt cont ȚinCont/); assert.equal((await stare(b)).stare, "nou"); assert.equal((await stare(a)).stare, "activ");
  // Făcută în primul cont, dar netrimisă: din al doilea tot nu se ia, iar anunțul o duce la primul.
  const c = await cont("b3@exemplu.ro"), x = M.cumpara({ token: c.id }); assert.equal((await pune(b, x.jws)).cod, 409); assert.equal((await stare(c)).stare, "nou"); assert.equal((await anunt(M.anunt("SUBSCRIBED", x.orig))).cod, 200); assert.equal((await stare(c)).stare, "activ");
  // Fără contul pus la cumpărare (cod de ofertă): îl ia primul care îl trimite, iar Apple află. Două cereri deodată nu îl dau la doi.
  const y = M.cumpara(), d = await cont("b4@exemplu.ro"), e = await cont("b5@exemplu.ro"), z = await Promise.all([pune(d, y.jws), pune(e, y.jws)]); assert.deepEqual(z.map((q) => q.cod).sort(), [200, 409]); const al = z[0].cod === 200 ? d : e; assert.equal(M.ab[y.orig].t.appAccountToken, al.id); assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM conturi WHERE apple_tx = ?").bind(y.orig).first()).n, 1);
});
test("cumpărat din nou, cu același Apple ID, din alt cont: trece la contul din care s-a plătit", async () => {
  const a = await cuApple("b6@exemplu.ro"), b = await cont("b7@exemplu.ro"); M.ab[a.orig].status = 2; await anunt(M.anunt("EXPIRED", a.orig)); assert.equal((await stare(a)).stare, "incheiat"); M.reinnoieste(a.orig); M.ab[a.orig].t.appAccountToken = b.id;
  assert.equal((await pune(b, M.semneaza(M.ab[a.orig].t))).cod, 200); assert.equal((await stare(b)).stare, "activ"); assert.equal((await stare(a)).stare, "incheiat"); assert.equal((await rand(a)).apple_tx, null); assert.equal((await pune(a, a.jws)).cod, 409);
});
test("contul șters se poate face din nou, cu același abonament Apple", async () => {
  const a = await cuApple("b8@exemplu.ro"), s0 = await incasat(); assert.equal((await cere("DELETE", "/cont", { token: a.token })).cod, 200); assert.equal(st.cereri.length, 0); const m = emailuri.at(-1); assert.equal(m.subject, "Contul ȚinCont a fost șters"); assert.match(m.text, /App Store nu se oprește singur.*iPhone/); assert.ok(!/nu se mai ia niciun ban/.test(m.text));
  // Apple ia banii mai departe: anunțul nu are cont, dar banii se numără.
  M.reinnoieste(a.orig); assert.equal((await anunt(M.anunt("DID_RENEW", a.orig))).cod, 200); assert.equal(await incasat(), s0 + 24999);
  const b = await cont("b8@exemplu.ro"); assert.notEqual(b.id, a.id); assert.equal((await pune(b, a.jws)).cod, 200); assert.equal((await stare(b)).stare, "activ"); assert.deepEqual(M.cereri.filter((x) => x.m === "PUT").map((x) => [x.cale, x.corp.appAccountToken]), [[`transactions/${a.orig}/appAccountToken`, b.id]]);
  await camp(b, "apple_opreste = 1"); await cere("DELETE", "/cont", { token: b.token }); assert.ok(!/App Store/.test(emailuri.at(-1).text), "oprit deja la Apple");
});
test("oprirea, zilele în plus, plata picată, sfârșitul, banii întorși și revenirea", async () => {
  const c = await cuApple("c1@exemplu.ro", { plan: "lunar" }), a = M.ab[c.orig], t0 = { ...a.t }, s0 = await incasat(), dupa = async (fel, o) => { assert.equal((await anunt(M.anunt(fel, c.orig, o))).cod, 200); return stare(c); };
  a.r.autoRenewStatus = 0; let v = await dupa("DID_CHANGE_RENEWAL_STATUS"); assert.equal(v.stare, "activ"); assert.equal(v.seOpreste, true); assert.equal(v.accesPana, Math.floor(a.t.expiresDate / 1000), "oprit: fix până la sfârșit"); a.r.autoRenewStatus = 1; assert.equal((await dupa("DID_CHANGE_RENEWAL_STATUS")).seOpreste, false);
  // Plata nu trece: câteva zile deschis, apoi închis, cât Apple mai încearcă
  a.t.expiresDate = Date.now() - 6e4; a.status = 4; a.r.gracePeriodExpiresDate = Date.now() + 3 * 864e5; v = await dupa("DID_FAIL_TO_RENEW"); assert.equal(v.stare, "activ"); assert.ok(Math.abs(v.accesPana - acum() - 3 * ZI) < 5); assert.equal(v.sursa, "apple");
  a.status = 3; v = await dupa("GRACE_PERIOD_EXPIRED"); assert.equal(v.stare, "picata"); assert.equal(v.sursa, "apple"); assert.equal(v.abonament, false); assert.ok(v.accesPana < acum()); assert.equal((await cere("PUT", "/evidenta", { token: c.token, corp: { baza: 0, date: evidenta("x") } })).cod, 402);
  const p = await cere("POST", "/plata", { token: c.token, corp: {} }); assert.equal(p.cod, 409); assert.match(p.j.eroare, /Apple nu a putut lua plata.*de două ori/); assert.equal(st.cereri.length, 0);
  // Omul îl oprește la Apple: acum poate plăti și altfel. Fără alte 24 de ore gratuite.
  a.r.autoRenewStatus = 0; v = await dupa("DID_CHANGE_RENEWAL_STATUS"); assert.equal(v.stare, "incheiat"); assert.equal(v.sursa, null); assert.ok((await cere("POST", "/plata", { token: c.token, corp: {} })).j.adresa); assert.equal(st.cereri.at(-1).c["subscription_data[trial_period_days]"], undefined);
  a.status = 2; assert.equal((await dupa("EXPIRED")).stare, "incheiat");
  a.r.autoRenewStatus = 1; M.reinnoieste(c.orig, 30); v = await dupa("SUBSCRIBED"); assert.equal(v.stare, "activ"); assert.equal(await incasat(), s0 + 2999);
  // Banii întorși închid contul pe loc; dacă Apple se răzgândește, se deschide la loc.
  a.status = 5; a.t.revocationDate = Date.now(); a.t.revocationReason = 0; v = await dupa("REFUND"); assert.equal(v.stare, "incheiat"); assert.equal(v.accesPana < acum(), true); assert.equal(await incasat(), s0); await dupa("REFUND"); assert.equal(await incasat(), s0, "returul se scade o dată");
  // Un anunț mai vechi, venit târziu, cu o tranzacție încă bună, nu redeschide contul și nu aduce banii înapoi.
  const { revocationDate, ...vechi } = a.t; v = await dupa("DID_RENEW", { t: vechi }); assert.equal(v.stare, "incheiat"); assert.equal(await incasat(), s0); assert.ok(revocationDate);
  delete a.t.revocationDate; a.status = 1; v = await dupa("REFUND_REVERSED"); assert.equal(v.stare, "activ"); assert.equal(await incasat(), s0 + 2999);
  // Banii întorși pentru prima lună, nu pentru cea de acum: contul rămâne deschis. Doar jumătate din bani.
  M.tx[t0.transactionId] = { ...t0, revocationDate: Date.now(), revocationPercentage: 50_000 }; v = await dupa("REFUND", { t: M.tx[t0.transactionId] }); assert.equal(v.stare, "activ"); assert.equal(await incasat(), s0 + 2999 - 1500); assert.deepEqual(subiecte(c), []);
});
test("un răspuns Apple mai vechi nu se scrie peste unul mai nou", async () => {
  const c = await cuApple("c2@exemplu.ro"), a = M.ab[c.orig]; a.status = 2; a.semnat = { signedDate: Date.now() - 3600e3 }; await anunt(M.anunt("EXPIRED", c.orig)); assert.equal((await stare(c)).stare, "activ"); delete a.semnat; await anunt(M.anunt("EXPIRED", c.orig)); assert.equal((await stare(c)).stare, "incheiat");
});
test("stările pe care nu le știm nu schimbă nimic", () => { const t = { expiresDate: 1e12, signedDate: 1, productId: "ro.evidentapfa.pro.anual" }; for (const s of [0, 6, undefined, "1"]) assert.throws(() => stareaDin(s, t, { signedDate: 1 })); assert.throws(() => stareaDin(1, { ...t, expiresDate: undefined }, { signedDate: 1 })); assert.equal(stareaDin(1, { ...t, price: 50_000, currency: "EUR" }, { signedDate: 1, autoRenewStatus: 1 }).suma, 0, "altă monedă"); });
test("cumpărările de probă (Sandbox) deschid contul, dar nu intră la bani și nu ating Stripe", async () => {
  const { token } = await cont("sef@exemplu.ro"), panou = async () => (await cere("GET", "/admin", { token })).j, a0 = await panou(), s0 = await incasat(), c = await cuApple("d1@exemplu.ro", { mediu: "Sandbox" }); assert.equal(c.r.stare, "activ"); assert.ok(M.cereri.every((x) => x.mediu === "Sandbox"));
  M.reinnoieste(c.orig, 1); assert.equal((await anunt(M.anunt("DID_RENEW", c.orig))).cod, 200); assert.equal(await incasat(), s0); assert.equal((await rand(c)).a_platit, 0); const a1 = await panou(); assert.deepEqual(a1.cifre, a0.cifre); assert.deepEqual(a1.grafice, a0.grafice); const l = (await cere("GET", "/admin?cauta=d1@", { token })).j.conturi[0]; assert.equal(l.stareText, "Abonat (probă, fără bani)");
  await ora(); assert.equal((await env.DB.prepare("SELECT abonati FROM zile ORDER BY zi DESC LIMIT 1").first()).abonati, Number(a0.cifre[1].valoare));
  // Nu ia locul unui abonament plătit și nu oprește unul Stripe
  const p = await cuApple("d2@exemplu.ro", { plan: "lunar" }); assert.equal((await pune(p, M.cumpara({ mediu: "Sandbox", token: p.id }).jws)).cod, 200); assert.equal((await rand(p)).apple_tx, p.orig); const s = await cuStripe("d3@exemplu.ro"); await pune(s, M.cumpara({ mediu: "Sandbox", token: s.id }).jws); assert.equal(st.ab[s.sub].cancel_at_period_end, undefined); assert.equal(st.cereri.length, 0);
  // Cel plătit ia locul celui de probă, chiar dacă ține mai puțin
  const q = await cuApple("d4@exemplu.ro", { mediu: "Sandbox" }), b = M.cumpara({ plan: "lunar", token: q.id }); await pune(q, b.jws); assert.equal((await rand(q)).apple_tx, b.orig);
});
test("fără secretele Apple nu se pornește nimic, iar restul merge ca înainte", async () => {
  const c = await cont("e1@exemplu.ro"), a = M.cumpara({ token: c.id });
  for (const k of ["APPLE_CHEIE", "APPLE_CHEIE_ID", "APPLE_EMITENT"]) { const v = env[k]; delete env[k]; try { const r = await pune(c, a.jws); assert.equal(r.cod, 503); assert.match(r.j.eroare, /nu este pornit încă/); assert.equal((await anunt(M.anunt("SUBSCRIBED", a.orig))).cod, 503); assert.equal((await stare(c)).stare, "nou"); await ora(); } finally { env[k] = v; } } assert.equal(M.cereri.length, 0);
  const v = env.APPLE_CHEIE; env.APPLE_CHEIE = "stricată"; try { assert.equal((await pune(c, a.jws)).cod, 503); } finally { env.APPLE_CHEIE = v; } env.APPLE_CHEIE = v.replace(/\n/g, "\\n"); try { assert.equal((await pune(c, a.jws)).cod, 200, "cheia lipită pe un rând"); } finally { env.APPLE_CHEIE = v; }
});
test("Apple nu răspunde: cumpărarea nu se pierde și nimeni nu e închis din greșeală", async () => {
  const c = await cont("e2@exemplu.ro"), a = M.cumpara({ token: c.id }); M.cade = true; const r = await pune(c, a.jws); assert.equal(r.cod, 503); assert.match(r.j.eroare, /nu se pierde/); assert.equal((await anunt(M.anunt("SUBSCRIBED", a.orig))).cod, 503, "Apple încearcă din nou"); M.cade = false; assert.equal((await pune(c, a.jws)).cod, 200); assert.equal((await stare(c)).stare, "activ");
  M.ab[a.orig].status = 2; M.cade = true; await anunt(M.anunt("EXPIRED", a.orig)); await camp(c, "apple_semnat = 0"); await ora(); assert.equal((await stare(c)).stare, "activ");
  // Un răspuns nesemnat de Apple nu se crede
  M.cade = false; const bun = M.semneaza; M.semneaza = (x) => jws(lant(), x); try { await camp(c, "apple_semnat = 0"); await ora(); } finally { M.semneaza = bun; } assert.equal((await stare(c)).stare, "activ"); await ora(); assert.equal((await stare(c)).stare, "incheiat");
});
test("din oră în oră și la deschiderea aplicației se află ce nu a venit prin anunț", async () => {
  const c = await cuApple("f1@exemplu.ro", { plan: "lunar" }), a = M.ab[c.orig]; M.cereri.length = 0; await ora(); await stare(c); assert.equal(M.cereri.filter((x) => x.cale.endsWith(c.orig)).length, 0, "abia verificat"); await camp(c, `apple_taxare = ${acum() - 60}, apple_pana = ${acum() - 1}, apple_semnat = ${(acum() - 4000) * 1000}`);
  M.reinnoieste(c.orig, 30); const v = await stare(c); assert.equal(v.stare, "activ"); assert.ok(v.accesPana > acum() + 29 * ZI);
  await camp(c, `apple_taxare = ${acum() - 60}, apple_pana = ${acum() - 1}, apple_semnat = ${(acum() - 4000) * 1000}`); M.cade = true; await stare(c); const n = M.cereri.length; await stare(c); assert.equal(M.cereri.length, n, "cât Apple nu răspunde, nu întrebăm la fiecare deschidere"); M.cade = false; await ora(); assert.equal((await stare(c)).stare, "activ");
  // Banii întorși fără anunț se află a doua zi
  a.status = 5; await ora(); assert.equal((await stare(c)).stare, "activ"); await camp(c, `apple_semnat = ${(acum() - ZI - 60) * 1000}`); await ora(); assert.equal((await stare(c)).stare, "incheiat"); M.cereri.length = 0; await camp(c, "apple_semnat = 1"); await ora(); assert.equal(M.cereri.filter((x) => x.cale.endsWith(c.orig)).length, 0, "cele terminate nu se mai întreabă");
});
test("fără plată dublă: abonamentul Stripe se oprește când vine unul din App Store", async () => {
  // De mult timp pe Stripe: nu se mai reînnoiește, fără bani înapoi
  const a = await cuStripe("g1@exemplu.ro"); await pune(a, M.cumpara({ token: a.id }).jws); let v = await stare(a); assert.equal(v.sursa, "apple"); assert.equal(v.seOpreste, false); assert.equal(st.ab[a.sub].cancel_at_period_end, true); assert.equal(st.cereri.filter((x) => x.cale === "refunds").length, 0); assert.deepEqual(subiecte(a), ["Am oprit abonamentul plătit cu cardul"]); assert.match(emailuri.at(-1).text, /Cel cu cardul ține până pe: \d+ \p{L}+ \d{4}/u);
  st.cereri.length = 0; await ora(); await pune(a, M.semneaza(M.ab[(await rand(a)).apple_tx].t)); assert.equal(st.cereri.length, 0, "o singură dată");
  // În primele 14 zile: se închide și banii se întorc
  const b = await cuStripe("g2@exemplu.ro", { start_date: acum() - 3 * ZI }); await pune(b, M.cumpara({ token: b.id }).jws); assert.equal(st.ab[b.sub].status, "canceled"); assert.deepEqual(st.cereri.filter((x) => x.cale === "refunds").map((x) => [x.c.payment_intent, x.odata]), [[`pi_${b.sub}`, `retur-pi_${b.sub}`]]); assert.match(emailuri.at(-1).text, /Primești înapoi: 249,99 lei/); assert.equal((await stare(b)).stare, "activ"); assert.equal((await rand(b)).platit_pana, 0);
  // Plata Stripe picată: nu se mai încearcă
  const c = await cuStripe("g3@exemplu.ro", { status: "past_due" }); assert.equal((await stare(c)).sursa, "stripe"); await pune(c, M.cumpara({ token: c.id }).jws); assert.equal(st.ab[c.sub].status, "canceled"); assert.equal(st.facturi[`in_${c.sub}`].status, "void");
  // Stripe nu răspunde atunci: contul se deschide oricum, iar ora următoare termină
  const d = await cuStripe("g4@exemplu.ro"); st.cade = true; assert.equal((await pune(d, M.cumpara({ token: d.id }).jws)).cod, 200); assert.equal(st.ab[d.sub].cancel_at_period_end, undefined); st.cade = false; await ora(); assert.equal(st.ab[d.sub].cancel_at_period_end, true);
});
test("fără plată dublă: pagina Stripe plătită după cumpărarea din App Store se întoarce", async () => {
  const c = await cuApple("g5@exemplu.ro"); platitStripe(c, "sub_g5", 2999); assert.equal(await anuntStripe("customer.subscription.created", { id: "sub_g5" }), 200);
  assert.equal(st.ab.sub_g5.status, "canceled"); assert.deepEqual(st.cereri.filter((x) => x.cale === "refunds").map((x) => x.c.payment_intent), ["pi_sub_g5"]); assert.equal((await rand(c)).abonament, null); assert.match(emailuri.at(-1).text, /Primești înapoi: 29,99 lei/); assert.equal((await stare(c)).sursa, "apple");
});
test("fără plată dublă: Stripe cade la jumătate, iar reluarea întoarce banii o dată și termină", async () => {
  const c = await cuApple("g6@exemplu.ro"), s0 = await incasat(); platitStripe(c, "sub_g6"); const plata = st.facturi.in_sub_g6, vin = () => anuntStripe("customer.subscription.created", { id: "sub_g6" });
  st.pica = ["GET invoices"]; assert.equal(await vin(), 502); assert.equal(st.ab.sub_g6.status, "active", "cât banii nu s-au întors, abonamentul rămâne de reluat"); assert.deepEqual(subiecte(c), []);
  st.pica = ["DELETE subscriptions"]; assert.equal(await vin(), 502); assert.ok(st.intorsi.has("pi_sub_g6")); assert.equal(st.ab.sub_g6.status, "active");
  // Reluarea vine după ce Stripe a uitat cheia: „deja întorși” înseamnă gata.
  assert.equal(await vin(), 200); assert.equal(st.ab.sub_g6.status, "canceled"); assert.deepEqual(subiecte(c), ["Am oprit abonamentul plătit cu cardul"]); assert.match(emailuri.at(-1).text, /Primești înapoi: 249,99 lei/); assert.equal(await incasat(), s0 - 24999);
  // Restul anunțurilor, oricum ar veni, nu mai mulțumesc pentru plata întoarsă.
  assert.equal(await anuntStripe("customer.subscription.deleted", { id: "sub_g6" }), 200); assert.equal(await anuntStripe("invoice.paid", plata), 200); assert.equal(await vin(), 200); assert.equal(subiecte(c).length, 1); assert.equal(await incasat(), s0); assert.equal((await stare(c)).sursa, "apple");
  // O altă greșeală la întoarcerea banilor nu trece drept reușită
  platitStripe(c, "sub_g6b"); st.pica = ["POST refunds"]; assert.equal(await anuntStripe("customer.subscription.created", { id: "sub_g6b" }), 502); assert.equal(st.ab.sub_g6b.status, "active"); assert.equal(await anuntStripe("customer.subscription.created", { id: "sub_g6b" }), 200); assert.equal(st.ab.sub_g6b.status, "canceled");
});
test("fără plată dublă: Stripe se oprește și dacă omul a oprit între timp reînnoirea la Apple", async () => {
  const c = await cuStripe("g7@exemplu.ro"); st.cade = true; const a = M.cumpara({ token: c.id }); assert.equal((await pune(c, a.jws)).cod, 200); M.ab[a.orig].r.autoRenewStatus = 0; assert.equal((await anunt(M.anunt("DID_CHANGE_RENEWAL_STATUS", a.orig))).cod, 200); assert.equal((await rand(c)).apple_opreste, 1); assert.equal(st.ab[c.sub].cancel_at_period_end, undefined);
  st.cade = false; await ora(); assert.equal(st.ab[c.sub].cancel_at_period_end, true); assert.equal((await rand(c)).se_opreste, 1);
});
test("fără plată dublă: emailul cu banii întorși pleacă și la cine a mai primit unul de oprire, fără al doilea pe lângă", async () => {
  const c = await cuStripe("g8@exemplu.ro", { start_date: acum() - 3 * ZI }); for (const r of ["/opreste", "/reia"]) assert.equal((await cere("POST", r, { token: c.token })).cod, 200); assert.deepEqual(subiecte(c), ["Ai oprit abonamentul ȚinCont"]);
  await pune(c, M.cumpara({ token: c.id }).jws); assert.equal(st.ab[c.sub].status, "canceled"); assert.deepEqual(subiecte(c), ["Ai oprit abonamentul ȚinCont", "Am oprit abonamentul plătit cu cardul"]); assert.match(emailuri.at(-1).text, /Primești înapoi: 249,99 lei/);
  const d = await cuStripe("g9@exemplu.ro"); await pune(d, M.cumpara({ token: d.id }).jws); assert.equal(await anuntStripe("customer.subscription.updated", { id: d.sub, status: "active" }), 200); assert.deepEqual(subiecte(d), ["Am oprit abonamentul plătit cu cardul"]);
});
test("un abonament de probă (TestFlight) nu blochează butoanele unuia Stripe plătit", async () => {
  const c = await cuStripe("g10@exemplu.ro", { start_date: acum() - 2 * ZI }); assert.equal((await pune(c, M.cumpara({ mediu: "Sandbox", plan: "lunar", token: c.id }).jws)).cod, 200); let v = await stare(c); assert.equal(v.sursa, "stripe"); assert.equal(v.stare, "activ"); assert.equal(v.plan, "anual"); assert.equal(v.seTaxeaza, (await rand(c)).taxare);
  const p = await cere("POST", "/plata", { token: c.token, corp: {} }); assert.equal(p.cod, 409); assert.equal(p.j.eroare, "Ai deja un abonament activ."); assert.equal((await cere("POST", "/opreste", { token: c.token })).j.seOpreste, true); assert.equal((await cere("POST", "/retragere", { token: c.token })).cod, 200); assert.equal(st.ab[c.sub].status, "canceled");
  // Fără cel Stripe, rămâne cel de probă, iar plata cu cardul nu pornește cât e viu
  v = await stare(c); assert.equal(v.sursa, "apple"); assert.equal(v.plan, "lunar"); assert.equal((await cere("POST", "/plata", { token: c.token, corp: {} })).cod, 409);
});
test("aceeași cumpărare trimisă din nou aduce starea de acum de la Apple", async () => {
  const c = await cuApple("g11@exemplu.ro", { plan: "lunar" }), a = M.ab[c.orig]; a.r.autoRenewStatus = 0; assert.equal((await stare(c)).seOpreste, false, "fără anunț, serverul nu știe încă"); let r = await pune(c, c.jws); assert.equal(r.cod, 200); assert.equal(r.j.seOpreste, true); assert.equal((await stare(c)).seOpreste, true);
  // Plata reparată la câteva secunde după ultima verificare
  a.r.autoRenewStatus = 1; a.status = 3; a.t.expiresDate = Date.now() - 6e4; await anunt(M.anunt("DID_FAIL_TO_RENEW", c.orig)); assert.equal((await stare(c)).stare, "picata"); M.reinnoieste(c.orig, 30); assert.equal((await stare(c)).stare, "picata"); r = await pune(c, c.jws); assert.equal(r.j.stare, "activ");
});
test("plata Apple picată cu zile gratuite de la noi: răspunsul din raspuns-apple-gratuit.json, pe care îl citesc și aplicațiile", async () => {
  const c = await cuApple("g12@exemplu.ro", { plan: "lunar" }), a = M.ab[c.orig], t = acum(); a.status = 3; a.t.expiresDate = Date.now() - 6e4; await anunt(M.anunt("DID_FAIL_TO_RENEW", c.orig)); await camp(c, `proba_pana = ${t + 9 * ZI}`); const v = await stare(c), f = JSON.parse(readFileSync(new URL("../../Android/core/src/test/resources/raspuns-apple-gratuit.json", import.meta.url), "utf8"));
  assert.deepEqual(Object.keys(v), Object.keys(f)); assert.deepEqual({ ...v, id: f.id, email: f.email, seTaxeaza: f.seTaxeaza, accesPana: f.accesPana }, f); assert.equal(v.accesPana, t + 9 * ZI); assert.equal((await cere("POST", "/plata", { token: c.token, corp: {} })).cod, 409);
});
test("din oră în oră, Apple vine la urmă și puțin, cu cele ajunse la termen primele", async () => {
  await env.DB.prepare("UPDATE conturi SET apple_semnat = ?").bind(Date.now()).run(); const l = []; for (let i = 0; i < 7; i++) l.push(await cuApple(`o${i}@exemplu.ro`)); await env.DB.prepare("DELETE FROM limite").run();
  const proba = await cuStripe("o7@exemplu.ro", { status: "trialing" }); await camp(proba, `taxare = ${acum() + 2 * 3600}`); for (const c of l) await camp(c, `apple_semnat = ${Date.now() - 2 * 864e5}`); await camp(l[5], `apple_taxare = ${acum() - 60}`);
  const ordine = [], e0 = env.EMAIL.send, vad = M.raspunde; env.EMAIL.send = async (m) => { ordine.push("email"); return e0(m); }; M.raspunde = (u, o) => { const r = vad(u, o); if (r) ordine.push(M.cereri.at(-1).cale.split("/").at(-1)); return r; }; try { await ora(); } finally { env.EMAIL.send = e0; M.raspunde = vad; }
  assert.equal(ordine[0], "email", "amintirea plății pleacă prima"); assert.match(subiecte(proba)[0], /se ia prima plată/); assert.equal(ordine.length, 5); assert.equal(ordine[1], l[5].orig); for (let i = 0; i < 2; i++) await ora(); for (const c of l) assert.ok((await rand(c)).apple_semnat > Date.now() - 864e5, "toate ajung la rând");
});
test("lanțul Apple dovedit bun nu se mai verifică la fiecare răspuns, dar datele lui da", async () => {
  const s = crypto.subtle, v0 = s.verify; let n = 0; s.verify = function (...a) { n++; return v0.apply(s, a); }; try {
    const k = lant({ radacina: M.l.r, zile: { de: Date.now() - AN, pana: Date.now() + 864e5 } }); await verificaJWS(jws(k, { a: 1 })); assert.equal(n, 3); await verificaJWS(jws(k, { a: 2 })); assert.equal(n, 4, "doar semnătura");
    await assert.rejects(verificaLant(k.x5c, Date.now() + 2 * 864e5), /expirat/); const alta = lant(), fals = { ...alta, x5c: k.x5c }; await assert.rejects(verificaJWS(jws(fals, { a: 3 })), /semnătură greșită/); await assert.rejects(verificaJWS(jws(alta, { a: 4 })), /străin/); await assert.rejects(verificaJWS(jws(alta, { a: 4 })), /străin/); await assert.rejects(verificaLant(k.x5c, Date.now(), RADACINA), /străin/, "altă rădăcină");
  } finally { s.verify = v0; }
});
test("administratorul vede abonamentul App Store la prețul Apple, fără butoane care nu pot merge", async () => {
  const { token } = await cont("sef@exemplu.ro"), ad = async (q) => (await cere("GET", q, { token })).j, venit = async () => Number((await ad("/admin")).cifre[0].valoare.replace(/[^\d]/g, "")), v0 = await venit(), c = await cuApple("h1@exemplu.ro", { plan: "lunar", pret: 34_990 }); assert.equal(await venit(), v0 + 3499);
  const d = await ad(`/admin/cont?id=${c.id}`), r = Object.fromEntries(d.randuri.map((x) => [x.nume, x.valoare])); assert.equal(r.Abonament, "34,99 lei, pe lună"); assert.equal(r["Plătit prin"], "App Store"); assert.ok(r["Următoarea plată"]); assert.deepEqual(d.actiuni.map((x) => x.cheie), ["deconecteaza", "sterge"]); assert.match(d.actiuni[1].intrebare, /App Store nu se oprește singur/); assert.equal(d.zile, undefined); assert.match(d.nota, /doar la Apple/); assert.equal(d.vedere.sursa, "apple"); assert.ok(!JSON.stringify(d).includes(c.orig));
  const l = (await ad("/admin?cauta=h1@")).conturi[0]; assert.equal(l.suma, "34,99"); assert.ok(l.pana); assert.equal((await cere("POST", "/admin/actiune", { token, corp: { id: c.id, cheie: "opreste" } })).cod, 409);
  const p = await cuApple("h2@exemplu.ro", { proba: true }); assert.equal((await ad(`/admin/cont?id=${p.id}`)).stareText, "În proba App Store"); assert.equal((await stare({ token })).sursa, null);
});

test("recenzia: codul fix merge doar pentru adresele din secret, fără email și cu aceleași limite", async () => {
  const rec = [{ email: "Verificare-Deschis@exemplu.ro", cod: "135790", fel: "activ" }, { email: "verificare-inchis@exemplu.ro", cod: "246801", fel: "expirat" }, { email: "sef@exemplu.ro", cod: "111111", fel: "activ" }, { email: "rau@exemplu.ro", cod: "12", fel: "activ" }], cod = (email) => cere("POST", "/cod", { corp: { email } }), intra = (email, c, ip) => cere("POST", "/intra", { ip, corp: { email, cod: c } }), A = "verificare-deschis@exemplu.ro", B = "verificare-inchis@exemplu.ro";
  // Fără secret, sau cu unul stricat, sunt adrese ca oricare alta
  for (const s of [undefined, "nu e json", "{}", "[null]"]) { env.RECENZIE = s; const n = emailuri.length; assert.equal((await cod(A)).cod, 200); assert.equal(emailuri.length, n + 1); const bun = emailuri.at(-1).subject.slice(0, 6); if (bun !== "135790") assert.equal((await intra(A, "135790")).cod, 403); await env.DB.prepare("DELETE FROM limite").run(); }
  env.RECENZIE = JSON.stringify(rec); try {
    let n = emailuri.length; await env.DB.prepare("DELETE FROM coduri").run(); assert.equal((await intra(A, "135790")).cod, 403, "întâi se cere codul, ca în aplicație"); assert.equal((await cod(A)).cod, 200); assert.equal((await intra(A, "135791")).cod, 403); const a = (await intra(A, "135790")).j; assert.ok(a.token); assert.equal(a.cont.stare, "gratuit"); assert.ok(Math.abs(a.cont.accesPana - acum() - 30 * ZI) < 60, "se închide singur la o lună după ultima intrare"); assert.equal(emailuri.length, n, "niciun email"); assert.equal(a.cont.admin, undefined);
    // Administratorul, o adresă cu cod greșit și oricine altcineva intră doar cu codul din email
    for (const [e, c] of [["sef@exemplu.ro", "111111"], ["rau@exemplu.ro", "12"], ["altcineva@exemplu.ro", "135790"]]) { n = emailuri.length; await cod(e); assert.equal(emailuri.length, n + 1, e); if (emailuri.at(-1).subject.slice(0, 6) !== c) assert.equal((await intra(e, c)).cod, 403, e); }
    // Limitele: 5 încercări pe cod, 10 greșeli pe zi din același loc
    await env.DB.prepare("DELETE FROM limite").run(); await cod(B); for (let i = 0; i < 5; i++) assert.equal((await intra(B, "000000", "9.9.9.9")).cod, 403); assert.equal((await intra(B, "246801", "9.9.9.9")).cod, 403); await cod(B); for (let i = 0; i < 5; i++) await intra(B, "000000", "9.9.9.9"); await cod(B); assert.equal((await intra(B, "246801", "9.9.9.9")).cod, 429); assert.equal((await intra(B, "246801", "5.5.5.5")).cod, 200, "altcineva nu îl blochează");
    // Datele inventate: registru, documente, facturi
    const ia = async (c, t = a.token) => cere("GET", c, { token: t }), e = (await ia("/evidenta")).j, r = JSON.parse(e.date); assert.equal(r.nume, "Ana Marin PFA"); assert.ok(r.registru.operatiuni.length > 60); const d = (await ia("/documente")).j.documente; assert.equal(d.length, 4); assert.equal((await ia(`/documente/${d[0].id}`)).b.subarray(0, 4).toString(), "%PDF"); assert.ok(r.registru.operatiuni.some((o) => o.id === d[0].id));
    const f = (await ia("/facturi")).j.facturi; assert.equal(f.filter((x) => x.tip === "factura").length, 8); assert.deepEqual([...new Set(f.map((x) => x.stare))].sort(), ["intarziata", "neplatita", "oferta", "platita"]); assert.equal((await ia(`/facturi/${f[1].id}/pdf`)).cod, 200); assert.equal((await ia("/facturare")).j.gata, true); assert.ok(f.every((x) => !x.trimisa));
    assert.equal((await cere("PUT", "/evidenta", { token: a.token, corp: { baza: 1, date: evidenta("schimbat") } })).cod, 200); await cod(A); const a2 = (await intra(A, "135790")).j; assert.equal(a2.cont.id, a.cont.id); assert.equal((await ia("/evidenta", a2.token)).j.date, evidenta("schimbat"), "ce schimbă rămâne");
    // Șters, apoi refăcut la intrare, fără email
    n = emailuri.length; assert.equal((await cere("DELETE", "/cont", { token: a2.token })).cod, 200); assert.equal(emailuri.length, n); await cod(A); const a3 = (await intra(A, "135790")).j; assert.notEqual(a3.cont.id, a.cont.id); assert.equal(a3.cont.stare, "gratuit"); assert.ok(JSON.parse((await ia("/evidenta", a3.token)).j.date).registru.operatiuni.length > 60); assert.equal((await ia("/facturi", a3.token)).j.facturi.length, 9);
    // Cel închis: se văd datele, nu se poate scrie, iar cumpărarea de probă îl deschide. La altă intrare rămâne cum l-a lăsat.
    await cod(B); let b = (await intra(B, "246801", "5.5.5.5")).j; assert.equal(b.cont.stare, "incheiat"); assert.equal(b.cont.sursa, null); assert.ok((await ia("/evidenta", b.token)).j.date); assert.equal((await cere("PUT", "/evidenta", { token: b.token, corp: { baza: 1, date: evidenta("x") } })).cod, 402); const q = M.cumpara({ mediu: "Sandbox", token: b.cont.id, proba: true }); assert.equal((await pune({ token: b.token }, q.jws)).j.stare, "proba"); await cod(B); b = (await intra(B, "246801", "5.5.5.5")).j; assert.equal(b.cont.stare, "proba"); M.ab[q.orig].status = 2; await anunt(M.anunt("EXPIRED", q.orig)); assert.equal((await stare(b)).stare, "incheiat");
    // Nu intră în cifrele administratorului
    await env.DB.prepare("DELETE FROM limite").run(); delete env.RECENZIE; const s = await cont("sef@exemplu.ro"), noi = async () => Number((await cere("GET", "/admin", { token: s.token })).j.grafice.find((g) => g.cheie === "noi").total), cu = await noi(); env.RECENZIE = JSON.stringify(rec); assert.equal(await noi(), cu - 1);
  } finally { delete env.RECENZIE; }
});
test("datele de recenzie sunt bune în orice zi: nimic din viitor, numere în ordine, sume întregi", () => {
  for (let t = Date.UTC(2026, 11, 20); t < Date.UTC(2028, 0, 5); t += 864e5) { const z = new Date(t).toISOString().slice(0, 10), { evidenta: e, facturi: f, op } = exemplu(z); assert.ok(op.length > 60 && op.every((o) => o.data <= z && !isNaN(Date.parse(o.data)) && new Date(o.data).toISOString().slice(0, 10) === o.data), z); assert.ok(f.every((x, i) => x.numar === i + 1 && x.emisa <= z && (!i || x.emisa >= f[i - 1].emisa) && (!x.platita || x.platita <= z)), z); assert.ok(e.registru.operatiuni.every((o) => Number.isSafeInteger(o.suma.valoare) && o.suma.valoare > 0)); }
});

test("o bază făcută înainte primește coloanele Apple, de oricâte ori, fără să piardă nimic", async () => {
  const DB = env.VECHE, coloane = async (b) => (await b.prepare("PRAGMA table_info(conturi)").all()).results.map((c) => [c.name, c.type, c.notnull, c.dflt_value]);
  await DB.prepare("CREATE TABLE conturi (id TEXT PRIMARY KEY, email TEXT NOT NULL UNIQUE, creat INTEGER NOT NULL, proba_pana INTEGER NOT NULL, client_stripe TEXT, abonament TEXT, stare TEXT, platit_pana INTEGER NOT NULL DEFAULT 0, se_opreste INTEGER NOT NULL DEFAULT 0, google TEXT, plan TEXT, taxare INTEGER NOT NULL DEFAULT 0, proba_luata INTEGER NOT NULL DEFAULT 0, a_platit INTEGER NOT NULL DEFAULT 0)").run(); await DB.prepare("INSERT INTO conturi (id, email, creat, proba_pana, abonament, stare, platit_pana, plan) VALUES ('11111111-1111-4111-8111-111111111111', 'vechi@exemplu.ro', 1, 0, 'sub_v', 'active', ?, 'lunar')").bind(acum() + 9 * ZI).run();
  // Serverul nou publicat din greșeală înaintea migrării: cine plătește rămâne deschis
  const b0 = env.DB; env.DB = DB; try { await ruleaza(DB, SCHEMA.replace(/CREATE UNIQUE INDEX IF NOT EXISTS conturi_apple[^;]*;/, "")); const c = await cont("vechi@exemplu.ro"), v = await stare(c); assert.equal(v.stare, "activ"); assert.ok(v.accesPana > acum() + 8 * ZI); assert.equal(v.sursa, "stripe"); assert.equal((await cere("PUT", "/evidenta", { token: c.token, corp: { baza: 0, date: evidenta("V") } })).cod, 200); await ora(); } finally { env.DB = b0; }
  await DB.prepare(MIGRARE[0]).run(); assert.equal(await migreaza(DB), MIGRARE.length - 1, "și una întreruptă la jumătate"); assert.equal(await migreaza(DB), 1); assert.deepEqual(deRulat([]), MIGRARE); await ruleaza(DB, SCHEMA); assert.deepEqual(await coloane(DB), await coloane(env.DB));
  // Fișierul SQL rulat a doua oară se oprește la prima linie și nu schimbă nimic
  await assert.rejects(DB.batch(MIGRARE.map((s) => DB.prepare(s))), /duplicate column name: apple_tx/);
  const buna = env.DB; env.DB = DB; try { const c = await cont("vechi@exemplu.ro"), v = await stare(c); assert.equal(c.id, "11111111-1111-4111-8111-111111111111"); assert.equal(v.stare, "activ"); assert.equal(v.sursa, "stripe"); assert.equal(v.plan, "lunar"); assert.equal((await pune(c, M.cumpara({ mediu: "Sandbox", token: c.id }).jws)).cod, 200); assert.equal((await stare(c)).sursa, "stripe", "cel plătit rămâne înainte"); } finally { env.DB = buna; }
});
