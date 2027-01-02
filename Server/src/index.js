// Serverul ȚinCont: conturi, copia evidenței fiecărui client și abonamentul, prin Stripe sau din App Store.
// Fiecare cerere vede doar datele contului din token. Evidența stă criptată în bază, cu o cheie diferită pentru fiecare cont.

import { administrare, fotografiaZilei } from "./admin.js";
import { anaf, anafDes, anafSigilii } from "./anaf.js";
import { apple, appleReincearca, appleViu } from "./apple.js";
import { primiteDes, primiteVechi } from "./primite.js";
import { facturare, TABELE } from "./facturare.js";
import { cautaFirma } from "./firma.js";
import { formular } from "./formular.js";
import { puneExemplul, recenzent } from "./recenzie.js";
import { EMAILURI, PRETURI, lei, sePoate, trimite, ziua } from "./emailuri.js";

const ORA = 3600, ZI = 86400;
const acum = () => Math.floor(Date.now() / 1000);
const text = new TextEncoder();

class Eroare extends Error { constructor(cod, mesaj, extra = {}) { super(mesaj); this.cod = cod; this.extra = extra; } }
const json = (x, cod = 200) => Response.json(x, { status: cod, headers: { "Cache-Control": "no-store" } });
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
const sha = async (s) => hex(await crypto.subtle.digest("SHA-256", typeof s === "string" ? text.encode(s) : s));

async function hmac(cheie, mesaj) {
  const k = await crypto.subtle.importKey("raw", text.encode(cheie), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", k, text.encode(mesaj)));
}
function egale(a, b) {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

// Criptarea datelor
const cheiCont = new Map();
/** Cheia unui cont; ținută minte cât trăiește serverul, fiindcă o listă de facturi o cere de sute de ori. */
function cheieCont(env, cont) {
  const n = `${env.CHEIE_DATE}|${cont}`; let k = cheiCont.get(n); if (!k) { if (cheiCont.size > 500) cheiCont.clear(); cheiCont.set(n, k = cheieNoua(env, cont)); k.catch(() => cheiCont.delete(n)); } return k;
}
async function cheieNoua(env, cont) {
  const k = await crypto.subtle.importKey("raw", Uint8Array.from(atob(env.CHEIE_DATE), (c) => c.charCodeAt(0)), "HKDF", false, ["deriveKey"]);
  return crypto.subtle.deriveKey({ name: "HKDF", hash: "SHA-256", salt: new Uint8Array(), info: text.encode(cont) }, k, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
}
async function cripteaza(env, cont, octeti) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const c = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await cheieCont(env, cont), octeti));
  const r = new Uint8Array(12 + c.length);
  r.set(iv); r.set(c, 12);
  return r;
}
async function decripteaza(env, cont, b) {
  const o = new Uint8Array(b);
  return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: o.slice(0, 12) }, await cheieCont(env, cont), o.slice(12)));
}
async function comprima(s) { return new Uint8Array(await new Response(new Blob([s]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer()); }
async function decomprima(b) { return new Response(new Blob([b]).stream().pipeThrough(new DecompressionStream("gzip"))).text(); }

/** Numără o acțiune într-o fereastră de timp și refuză peste limită. */
async function limiteaza(env, cheie, maxim, secunde) {
  const t = acum();
  const r = await env.DB.prepare("INSERT INTO limite (cheie, pana, n) VALUES (?1, ?2, 1) ON CONFLICT (cheie) DO UPDATE SET n = CASE WHEN pana < ?3 THEN 1 ELSE n + 1 END, pana = CASE WHEN pana < ?3 THEN ?2 ELSE pana END RETURNING n")
    .bind(cheie, t + secunde, t).first();
  if (r.n > maxim) throw new Eroare(429, "Prea multe încercări. Așteaptă puțin și încearcă din nou.");
}

/** De unde vine cererea, ca amprentă. La IPv6 o casă are o rețea /64 întreagă, deci numărăm rețeaua, nu adresa. */
const deUnde = (cerere) => {
  let a = (cerere.headers.get("CF-Connecting-IP") ?? "").toLowerCase();
  if (a.includes(":") && !a.includes(".")) { const [x, y] = a.split("::"), s = x ? x.split(":") : [], d = y ? y.split(":") : []; a = (y === undefined ? s : [...s, ...Array(Math.max(0, 8 - s.length - d.length)).fill("0"), ...d]).slice(0, 4).map((p) => p.replace(/^0+(?=.)/, "")).join(":"); }
  return sha(a);
};
async function corp(cerere, maxim = 20_000) {
  const b = await octeti(cerere, maxim);
  try { const x = JSON.parse(new TextDecoder().decode(b)); if (x && typeof x === "object") return x; } catch {}
  throw new Eroare(400, "Cerere greșită.");
}
async function octeti(cerere, maxim) {
  if (Number(cerere.headers.get("Content-Length") ?? 0) > maxim) throw new Eroare(413, "Fișierul e prea mare.");
  const b = await cerere.arrayBuffer();
  if (b.byteLength > maxim) throw new Eroare(413, "Fișierul e prea mare.");
  return b;
}

// Contul
// Cu CARD_INTAI, cele 24 de ore gratuite încep abia după ce omul alege abonamentul și pune cardul.
const probaNoua = (env, t) => env.CARD_INTAI ? 0 : t + Number(env.PROBA_ORE) * ORA;
/** Abonamentul din App Store trece primul: pe el noi nu îl putem opri. Doar unul de probă (TestFlight) lasă înainte unul Stripe plătit. */
const dinApple = (c) => appleViu(c, acum()) && (c.apple_mediu === "Production" || !(c.platit_pana > acum()));
/** nou: alege abonamentul și pune cardul; proba: gratuit, cu cardul pus; gratuit: proba veche, fără card; activ; picata: plata nu a trecut; incheiat. */
const stareCont = (c) => {
  if (dinApple(c)) return c.apple_stare === "trialing" ? "proba" : "activ";
  if (c.platit_pana > acum()) return c.stare === "trialing" ? "proba" : "activ";
  if (c.proba_pana > acum()) return "gratuit";
  if (["past_due", "unpaid", "incomplete"].includes(c.stare) || appleReincearca(c, acum())) return "picata";
  return c.proba_pana || c.proba_luata ? "incheiat" : "nou";
};
/** De unde e abonamentul de acum: apple, stripe sau null, când nu are. */
const sursaCont = (c) => dinApple(c) ? "apple" : c.platit_pana > acum() ? "stripe" : appleReincearca(c, acum()) ? "apple" : ["past_due", "unpaid", "incomplete"].includes(c.stare) ? "stripe" : null;
/** Într-o bază fără coloanele Apple, cine plătește deja rămâne deschis. */
const platitPana = (c) => Math.max(c.platit_pana, c.apple_pana ?? 0), accesPana = (c) => Math.max(c.proba_pana, platitPana(c));
/** Administratorul e cel cu adresa din variabila ADMIN, ținută doar în Cloudflare. Contul lui nu plătește. */
const esteAdmin = (env, c) => !!env.ADMIN && c.email === env.ADMIN.trim().toLowerCase();
const areAcces = (env, c) => esteAdmin(env, c) || accesPana(c) > acum();
// Intrarea cu Google
const dinB64 = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const dinJWT = (s) => JSON.parse(new TextDecoder().decode(dinB64(s)));
let cheiGoogle = { pana: 0, chei: [] };
async function cheieGoogle(kid) {
  if (cheiGoogle.pana < acum() || !cheiGoogle.chei.some((k) => k.kid === kid)) {
    const r = await fetch("https://www.googleapis.com/oauth2/v3/certs", { method: "GET" });
    if (!r.ok) throw new Eroare(502, "Google nu răspunde acum. Încearcă din nou.");
    cheiGoogle = { pana: acum() + ORA, chei: (await r.json()).keys };
  }
  return cheiGoogle.chei.find((k) => k.kid === kid && k.kty === "RSA");
}
/** Verifică biletul dat de Google telefonului: semnătura, că e pentru aplicația noastră și că nu a expirat. */
async function verificaGoogle(env, bilet) {
  const nu = () => new Eroare(403, "Google nu a confirmat contul. Încearcă din nou.");
  if (!env.GOOGLE_CLIENT) throw new Eroare(503, "Intrarea cu Google nu este pornită încă.");
  const p = String(bilet ?? "").split(".");
  if (p.length !== 3 || String(bilet).length > 8000) throw nu();
  let cap, d;
  try { cap = dinJWT(p[0]); d = dinJWT(p[1]); } catch { throw nu(); }
  if (cap.alg !== "RS256") throw nu();
  const k = await cheieGoogle(cap.kid);
  if (!k) throw nu();
  const c = await crypto.subtle.importKey("jwk", { kty: k.kty, n: k.n, e: k.e }, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  let semnat = false;
  try { semnat = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", c, dinB64(p[2]), text.encode(`${p[0]}.${p[1]}`)); } catch {}
  if (!semnat || !env.GOOGLE_CLIENT.split(",").includes(d.aud) || !["https://accounts.google.com", "accounts.google.com"].includes(d.iss) || !(d.exp > acum()) || !d.sub || d.email_verified !== true) throw nu();
  return d;
}
async function intraGoogle(cerere, env) {
  const x = await corp(cerere);
  await limiteaza(env, `intra-ip:${await deUnde(cerere)}`, 60, ORA);
  const g = await verificaGoogle(env, x.bilet), email = emailCurat(g.email), t = acum();
  // Un bilet se folosește o singură dată.
  try { await limiteaza(env, `bilet:${await sha(x.bilet)}`, 1, ORA); } catch { throw new Eroare(403, "Biletul Google a fost deja folosit. Încearcă din nou."); }
  let c = await env.DB.prepare("SELECT * FROM conturi WHERE google = ?").bind(g.sub).first();
  if (!c) {
    // Doar pentru Gmail și Google Workspace putem fi siguri că adresa e și acum a acestui om; altfel nu legăm un cont existent.
    const sigur = email.endsWith("@gmail.com") || !!g.hd;
    await env.DB.prepare("INSERT INTO conturi (id, email, creat, proba_pana, google) VALUES (?, ?, ?, ?, ?) ON CONFLICT (email) DO NOTHING").bind(crypto.randomUUID(), email, t, probaNoua(env, t), g.sub).run();
    if (sigur) await env.DB.prepare("UPDATE conturi SET google = ? WHERE email = ? AND google IS NULL").bind(g.sub, email).run();
    c = await env.DB.prepare("SELECT * FROM conturi WHERE google = ?").bind(g.sub).first();
    if (!c) throw new Eroare(409, "Există deja un cont cu acest email, făcut altfel. Intră cum ai intrat prima dată.");
  }
  return sesiuneNoua(env, c, x.dispozitiv);
}
async function sesiuneNoua(env, cont, dispozitiv) {
  const token = hex(crypto.getRandomValues(new Uint8Array(32))), t = acum();
  await env.DB.prepare("INSERT INTO sesiuni (amprenta, cont, dispozitiv, creata, folosita) VALUES (?, ?, ?, ?, ?)").bind(await sha(token), cont.id, String(dispozitiv ?? "Telefon").slice(0, 60), t, t).run();
  return json({ token, cont: vedere(env, cont, await revizia(env, cont.id)) });
}

const FARA_SFARSIT = 4102444800;
/** id: pagina îl trimite înapoi la fiecare cerere, ca o filă rămasă pe alt cont să nu poată citi sau scrie în acesta. */
const vedere = (env, c, revizie) => esteAdmin(env, c) ? { id: c.id, email: c.email, admin: true, stare: "activ", plan: "anual", seTaxeaza: 0, accesPana: FARA_SFARSIT, proba: false, abonament: true, seOpreste: false, sursa: null, revizie } : ((a, viu) => ({ id: c.id, email: c.email, stare: stareCont(c), plan: (a === "apple" ? c.apple_plan : c.plan) ?? null, seTaxeaza: (a === "apple" ? c.apple_taxare : c.taxare) ?? 0, accesPana: accesPana(c), proba: !viu, abonament: viu, seOpreste: !!(a === "apple" ? c.apple_opreste : c.se_opreste), sursa: a, revizie }))(sursaCont(c), platitPana(c) > acum());
const revizia = async (env, id) => (await env.DB.prepare("SELECT revizie FROM evidente WHERE cont = ?").bind(id).first())?.revizie ?? 0;

async function autentifica(cerere, env) {
  const t = /^Bearer ([0-9a-f]{64})$/.exec(cerere.headers.get("Authorization") ?? "")?.[1];
  const c = t && await env.DB.prepare("SELECT c.*, s.amprenta AS sesiune, s.folosita FROM sesiuni s JOIN conturi c ON c.id = s.cont WHERE s.amprenta = ?").bind(await sha(t)).first();
  if (!c || c.folosita < acum() - 180 * ZI) throw new Eroare(401, "Intră din nou în cont.");
  // Cine spune pentru ce cont lucrează primește și scrie doar în contul acela.
  const pentru = cerere.headers.get("X-Cont"); if (pentru && pentru !== c.id) throw new Eroare(412, "În acest browser ai intrat între timp în alt cont. Reîncarcă pagina.", { altCont: true });
  if (c.folosita < acum() - ZI) await env.DB.prepare("UPDATE sesiuni SET folosita = ? WHERE amprenta = ?").bind(acum(), c.sesiune).run();
  return c;
}
function emailCurat(e) {
  const x = String(e ?? "").trim().toLowerCase();
  if (x.length > 254 || !/^[^\s@<>"',;]+@[^\s@<>"',;]+\.[^\s@<>"',;.]{2,}$/.test(x)) throw new Eroare(400, "Adresa de email nu este corectă.");
  return x;
}

// Emailuri
/** Un email despre cont pleacă o singură dată pentru aceeași întâmplare. Dacă nu pleacă, restul merge mai departe. */
async function anunta(env, catre, cheie, m) {
  if (!sePoate(env) || recenzent(env, catre)) return;
  const k = `email:${cheie}`, nou = await env.DB.prepare("INSERT INTO limite (cheie, pana, n) VALUES (?, ?, 1) ON CONFLICT (cheie) DO NOTHING").bind(k, acum() + 60 * ZI).run();
  if (!nou.meta.changes) return;
  try { await trimite(env, catre, m); } catch (e) {
    console.error("email", cheie.split(":")[0], e?.code ?? e?.message);
    await env.DB.prepare("DELETE FROM limite WHERE cheie = ?").bind(k).run();
  }
}

async function trimiteCod(cerere, env) {
  const x = await corp(cerere), email = emailCurat(x.email), rec = recenzent(env, email);
  await limiteaza(env, `cod-ip:${await deUnde(cerere)}`, 20, ORA);
  // Un străin care cere coduri pentru altcineva își termină limita lui, nu pe a omului. Pe zi, adresa are și un plafon al ei.
  await limiteaza(env, `cod:${email}:${await deUnde(cerere)}`, rec ? 20 : 5, ORA); await limiteaza(env, `cod-zi:${email}`, 30, ZI);
  // Adresele fără cont au împreună un plafon, ca nimeni să nu trimită mesaje în masă de pe domeniul nostru.
  if (!await env.DB.prepare("SELECT 1 FROM conturi WHERE email = ?").bind(email).first()) try { await limiteaza(env, "coduri-noi", 300, ORA); } catch (e) { console.error("prea multe coduri pentru adrese noi"); throw e; }
  // Fără rest la împărțire: fiecare cod e la fel de probabil.
  let n; do { n = crypto.getRandomValues(new Uint32Array(1))[0]; } while (n >= 4_294_000_000);
  const cod = rec?.cod ?? String(n % 1_000_000).padStart(6, "0");
  await env.DB.prepare("INSERT INTO coduri (email, amprenta, expira, incercari) VALUES (?1, ?2, ?3, 0) ON CONFLICT (email) DO UPDATE SET amprenta = ?2, expira = ?3, incercari = 0")
    .bind(email, await hmac(env.CHEIE_DATE, `${email}:${cod}`), acum() + 600).run();
  if (rec) return json({ ok: true }); // conturile de recenzie au codul lor și nu primesc emailuri
  try {
    await trimite(env, email, EMAILURI.cod(email, cod, x.buton === "da"));
  } catch (e) { console.error("email", e?.code ?? e?.message); await env.DB.prepare("DELETE FROM coduri WHERE email = ?").bind(email).run(); throw new Eroare(502, "Nu am putut trimite emailul. Verifică adresa sau încearcă mai târziu."); }
  return json({ ok: true });
}

async function intra(cerere, env) {
  const x = await corp(cerere), email = emailCurat(x.email), cod = String(x.cod ?? "").replace(/\s/g, "");
  await limiteaza(env, `intra-ip:${await deUnde(cerere)}`, 60, ORA);
  // Codurile greșite se adună și peste coduri noi: 10 pe zi din același loc, 20 pe zi de oriunde. Cine nimerește nu consumă nimic.
  const gresite = [[`gresit:${email}:${await deUnde(cerere)}`, 10], [`gresit:${email}`, 20]];
  for (const [k, max] of gresite) if (((await env.DB.prepare("SELECT n FROM limite WHERE cheie = ? AND pana > ?").bind(k, acum()).first())?.n ?? 0) >= max) throw new Eroare(429, "Prea multe coduri greșite. Încearcă din nou mâine.");
  // Încercarea se numără înainte de verificare, ca mai multe cereri simultane să nu treacă de limită.
  const c = await env.DB.prepare("UPDATE coduri SET incercari = incercari + 1 WHERE email = ? AND expira > ? AND incercari < 5 RETURNING amprenta").bind(email, acum()).first();
  if (!c || !egale(c.amprenta, await hmac(env.CHEIE_DATE, `${email}:${cod}`))) { if (c) for (const [k, max] of gresite) await limiteaza(env, k, max, ZI); throw new Eroare(403, "Codul nu este bun sau a expirat. Cere altul."); }
  const sters = await env.DB.prepare("DELETE FROM coduri WHERE email = ? AND amprenta = ?").bind(email, c.amprenta).run();
  if (!sters.meta.changes) throw new Eroare(403, "Codul a fost deja folosit. Cere altul.");
  const t = acum(), id = crypto.randomUUID();
  await env.DB.prepare("INSERT INTO conturi (id, email, creat, proba_pana) VALUES (?, ?, ?, ?) ON CONFLICT (email) DO NOTHING").bind(id, email, t, probaNoua(env, t)).run();
  const cont = await env.DB.prepare("SELECT * FROM conturi WHERE email = ?").bind(email).first();
  const rec = recenzent(env, email); if (rec) { await pregatesteRecenzia(env, cont, rec); return sesiuneNoua(env, await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(cont.id).first(), x.dispozitiv); }
  return sesiuneNoua(env, cont, x.dispozitiv);
}
/** Conturile celor de la App Store: unul deschis, unul închis, amândouă cu date inventate. Se refac la intrare dacă au fost șterse. Cel deschis ține 30 de zile de la ultima intrare, ca să se închidă singur după ce scoatem codurile. */
async function pregatesteRecenzia(env, c, rec) {
  const t = acum(); await env.DB.prepare("UPDATE conturi SET proba_pana = ?, proba_luata = 1 WHERE id = ?").bind(rec.fel === "activ" ? t + 30 * ZI : 1, c.id).run();
  try { await puneExemplul(env, c, { ...unelteFacturare(env, c), comprima, depozit }); } catch (e) { console.error("recenzie", e?.message); }
}

// Evidența
async function citesteEvidenta(env, c) {
  const r = await env.DB.prepare("SELECT revizie, date FROM evidente WHERE cont = ?").bind(c.id).first();
  return r ? { revizie: r.revizie, date: await decomprima(await decripteaza(env, c.id, r.date)) } : { revizie: 0, date: null };
}
async function scrieEvidenta(cerere, env, c) {
  if (!areAcces(env, c)) throw new Eroare(402, "Contul este închis până la plată. Datele tale rămân în cont.");
  const x = await corp(cerere, 8_000_000), baza = Number(x.baza);
  if (!Number.isSafeInteger(baza) || baza < 0 || typeof x.date !== "string") throw new Eroare(400, "Cerere greșită.");
  try { if (JSON.parse(x.date).versiune !== 1) throw 0; } catch { throw new Eroare(400, "Evidența trimisă nu este validă."); }
  const b = await cripteaza(env, c.id, await comprima(x.date)), t = acum();
  if (b.length > 1_900_000) throw new Eroare(413, "Evidența e prea mare.");
  // Scrie doar peste versiunea de la care a pornit telefonul; altfel ar șterge ce a adăugat alt telefon.
  const r = baza === 0
    ? await env.DB.prepare("INSERT INTO evidente (cont, revizie, date, la) VALUES (?, 1, ?, ?) ON CONFLICT (cont) DO NOTHING").bind(c.id, b, t).run()
    : await env.DB.prepare("UPDATE evidente SET revizie = revizie + 1, date = ?, la = ? WHERE cont = ? AND revizie = ?").bind(b, t, c.id, baza).run();
  if (!r.meta.changes) throw new Eroare(409, "Evidența s-a schimbat pe alt telefon.", { revizie: await revizia(env, c.id) });
  const zi = Math.floor(t / ZI);
  await env.DB.batch([
    env.DB.prepare("INSERT INTO istoric (cont, zi, revizie, date) VALUES (?1, ?2, ?3, ?4) ON CONFLICT (cont, zi) DO UPDATE SET revizie = ?3, date = ?4").bind(c.id, zi, baza + 1, b),
    env.DB.prepare("DELETE FROM istoric WHERE cont = ? AND zi < ?").bind(c.id, zi - 60),
  ]);
  return json({ revizie: baza + 1 });
}

// Documentele atașate. Cu R2 pornit stau acolo; până atunci, în bucăți, în aceeași bază gratuită, cu limite mai mici.
const BUCATA = 1_500_000;
const depozit = (env) => env.DOCUMENTE ? {
  maxim: 31_000_000, total: 3_000_000_000,
  pune: (c, id, b) => env.DOCUMENTE.put(`${c}/${id}`, b),
  ia: async (c, id) => { const o = await env.DOCUMENTE.get(`${c}/${id}`); return o && o.arrayBuffer(); },
  sterge: (c, id) => env.DOCUMENTE.delete(`${c}/${id}`),
  stergeTot: async (c) => { let l; do { l = await env.DOCUMENTE.list({ prefix: `${c}/` }); if (l.objects.length) await env.DOCUMENTE.delete(l.objects.map((o) => o.key)); } while (l.truncated); },
} : {
  maxim: 5_000_000, total: 40_000_000,
  pune: (c, id, b) => env.DB.batch([env.DB.prepare("DELETE FROM bucati WHERE cont = ? AND id = ?").bind(c, id),
    ...Array.from({ length: Math.ceil(b.length / BUCATA) }, (_, n) => env.DB.prepare("INSERT INTO bucati (cont, id, n, date) VALUES (?, ?, ?, ?)").bind(c, id, n, b.slice(n * BUCATA, (n + 1) * BUCATA)))]),
  ia: async (c, id) => { const { results: r } = await env.DB.prepare("SELECT date FROM bucati WHERE cont = ? AND id = ? ORDER BY n").bind(c, id).all(); return r.length ? new Blob(r.map((x) => new Uint8Array(x.date))).arrayBuffer() : null; },
  sterge: (c, id) => env.DB.prepare("DELETE FROM bucati WHERE cont = ? AND id = ?").bind(c, id).run(),
  stergeTot: (c) => env.DB.prepare("DELETE FROM bucati WHERE cont = ?").bind(c).run(),
};
async function documente(cerere, env, c, id) {
  if (cerere.method === "GET" && id === null) return json({ documente: (await env.DB.prepare("SELECT id, tip, marime, amprenta FROM documente WHERE cont = ?").bind(c.id).all()).results });
  if (id === null) throw new Eroare(405, "Cerere greșită.");
  const d = depozit(env);
  if (cerere.method === "GET") {
    const o = await d.ia(c.id, id);
    if (!o) throw new Eroare(404, "Documentul nu există.");
    return new Response(await decripteaza(env, c.id, o), { headers: { "Content-Type": "application/octet-stream", "Cache-Control": "no-store" } });
  }
  if (cerere.method === "DELETE") {
    // baza: evidența pe care o știe telefonul. Dacă între timp s-a schimbat, documentul poate fi al unei operațiuni noi și rămâne.
    const baza = new URL(cerere.url).searchParams.get("baza");
    if (baza !== null && !/^\d{1,9}$/.test(baza)) throw new Eroare(400, "Cerere greșită.");
    const r = await (baza === null ? env.DB.prepare("DELETE FROM documente WHERE cont = ? AND id = ?").bind(c.id, id)
      : env.DB.prepare("DELETE FROM documente WHERE cont = ?1 AND id = ?2 AND COALESCE((SELECT revizie FROM evidente WHERE cont = ?1), 0) = ?3").bind(c.id, id, Number(baza))).run();
    if (baza !== null && !r.meta.changes && await env.DB.prepare("SELECT 1 FROM documente WHERE cont = ? AND id = ?").bind(c.id, id).first()) throw new Eroare(409, "Evidența s-a schimbat între timp.");
    await d.sterge(c.id, id);
    return json({ ok: true });
  }
  if (cerere.method !== "PUT") throw new Eroare(405, "Cerere greșită.");
  if (!areAcces(env, c)) throw new Eroare(402, "Contul este închis până la plată. Datele tale rămân în cont.");
  const b = new Uint8Array(await octeti(cerere, d.maxim));
  const tip = b[0] === 0x25 && b[1] === 0x50 && b[2] === 0x44 && b[3] === 0x46 ? "pdf" : b[0] === 0xff && b[1] === 0xd8 ? "jpg" : null;
  if (!tip) throw new Eroare(415, "Se pot păstra doar PDF-uri și poze.");
  const { s } = await env.DB.prepare("SELECT COALESCE(SUM(marime), 0) AS s FROM documente WHERE cont = ? AND id != ?").bind(c.id, id).first();
  if (s + b.length > d.total) throw new Eroare(413, `Ai atins limita de ${d.total / 1_000_000} MB pentru documente în cont.`);
  const amprenta = await sha(b);
  await d.pune(c.id, id, await cripteaza(env, c.id, b));
  await env.DB.prepare("INSERT INTO documente (cont, id, tip, marime, amprenta) VALUES (?1, ?2, ?3, ?4, ?5) ON CONFLICT (cont, id) DO UPDATE SET tip = ?3, marime = ?4, amprenta = ?5").bind(c.id, id, tip, b.length, amprenta).run();
  return json({ amprenta });
}
// Stripe
async function stripe(env, metoda, cale, campuri = {}, odata) {
  if (!env.STRIPE_CHEIE) throw new Eroare(503, "Plata nu este pornită încă.");
  const p = new URLSearchParams(campuri).toString();
  const r = await fetch(`https://api.stripe.com/v1/${cale}${metoda === "GET" && p ? `?${p}` : ""}`, {
    method: metoda, headers: { Authorization: `Bearer ${env.STRIPE_CHEIE}`, "Stripe-Version": "2025-09-30.clover", "Content-Type": "application/x-www-form-urlencoded", ...(odata ? { "Idempotency-Key": odata } : {}) }, body: metoda === "POST" ? p : undefined,
  });
  const x = await r.json();
  if (!r.ok) { console.error("stripe", cale.split("/")[0], r.status, x.error?.code); throw Object.assign(new Eroare(502, "Plata nu a putut fi verificată acum. Încearcă mai târziu."), { stripe: x.error?.code }); }
  return x;
}
/** Citește abonamentul din Stripe și îl scrie în cont. Întrebăm mereu Stripe, pentru că anunțurile pot veni în altă ordine. */
async function actualizeazaAbonament(env, idAbonament) {
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(idAbonament)}`);
  const cont = s.metadata?.cont;
  if (!cont) return;
  // Două pagini de plată deschise pot face două abonamente, iar una se poate termina după ștergerea contului. Cel în plus se oprește pe loc, cu banii înapoi.
  if (["active", "trialing", "past_due"].includes(s.status)) {
    const c = await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(cont).first();
    // Pagina Stripe a rămas deschisă, iar între timp omul s-a abonat în App Store: abonamentul acela e plătit, deci cel nou de aici se întoarce.
    if (c && c.abonament !== s.id && c.apple_mediu === "Production" && appleViu(c, acum()) && s.status !== "past_due") { await anuntaDublu(env, c, s, await inchideInPlus(env, s)); return; }
    if (!c || c.abonament && c.abonament !== s.id && ["active", "trialing"].includes(c.stare) && ["active", "trialing"].includes((await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`)).status)) return inchideInPlus(env, s);
  }
  const rand = s.items?.data?.[0], inceput = rand?.current_period_start ?? s.current_period_start ?? 0, sfarsit = rand?.current_period_end ?? s.current_period_end ?? 0;
  // Prima plată, cea de după cele 24 de ore, trebuie să treacă pe loc; altfel contul se închide. La reînnoiri, 3 zile cât Stripe mai încearcă.
  const prima = !!s.trial_end && inceput <= s.trial_end;
  const pana = s.status === "past_due" ? (prima ? 0 : inceput + 3 * ZI) : ["active", "trialing"].includes(s.status) ? sfarsit + ORA : 0;
  const plan = rand?.price?.id ? (rand.price.id === env.PRET_LUNAR ? "lunar" : "anual") : null;
  // Un abonament vechi oprit nu are voie să închidă accesul dat de unul nou.
  const scris = await env.DB.prepare("UPDATE conturi SET client_stripe = ?1, abonament = ?2, stare = ?3, platit_pana = ?4, se_opreste = ?5, plan = COALESCE(?7, plan), taxare = ?8, proba_luata = MAX(proba_luata, ?9) WHERE id = ?6 AND (abonament IS NULL OR abonament = ?2 OR ?4 > platit_pana)")
    .bind(typeof s.customer === "string" ? s.customer : s.customer.id, s.id, s.status, pana, s.cancel_at_period_end || s.cancel_at ? 1 : 0, cont, plan, sfarsit, s.trial_end ? 1 : 0).run();
  if (scris.meta.changes) await anuntaStarea(env, cont, s, plan ?? "anual", sfarsit, prima);
}
/** Întâi banii, apoi închiderea: dacă Stripe cade la mijloc, la reluare abonamentul e încă deschis și terminăm de unde am rămas. */
async function inchideInPlus(env, s) {
  console.error("abonament în plus", s.status); const intors = await intoarceUltima(env, s); await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(s.id)}`); return intors;
}
/** Un singur email despre abonamentul cu cardul închis de noi. Cel obișnuit de oprire, pentru aceeași perioadă, nu mai pleacă și el. */
async function anuntaDublu(env, c, s, intors, pana) {
  await env.DB.prepare("INSERT INTO limite (cheie, pana, n) VALUES (?, ?, 1) ON CONFLICT (cheie) DO NOTHING").bind(`email:oprit:${s.id}:${sfarsitul(s)}`, acum() + 60 * ZI).run();
  await anunta(env, c.email, `dublu:${s.id}`, EMAILURI.dublu(intors, pana));
}
/** Banii ultimei facturi se întorc, iar una neplătită se anulează. Cheia face ca o reluare să nu întoarcă banii de două ori; după o zi, când Stripe o uită, spune chiar el că sunt deja întorși. */
async function intoarceUltima(env, s) {
  let suma = 0; const f = typeof s.latest_invoice === "string" ? s.latest_invoice : s.latest_invoice?.id; if (!f) return suma;
  const i = await stripe(env, "GET", `invoices/${encodeURIComponent(f)}`, { "expand[0]": "payments" }); if (i.status === "open") await stripe(env, "POST", `invoices/${encodeURIComponent(f)}/void`);
  for (const y of i.payments?.data ?? []) { const q = y.payment?.payment_intent, id = typeof q === "string" ? q : q?.id; if (y.status !== "paid" || !id) continue; try { await stripe(env, "POST", "refunds", { payment_intent: id }, `retur-${id}`); } catch (e) { if (e?.stripe !== "charge_already_refunded") throw e; } await tineIncasarea(env, `retur:${id}`, -y.amount_paid); suma += y.amount_paid; }
  return suma;
}
const sfarsitul = (s) => s.items?.data?.[0]?.current_period_end ?? s.current_period_end ?? 0;
/**
 * Omul s-a abonat în App Store, deși avea și abonament Stripe. Pe cel Apple nu îl putem opri noi, deci oprim Stripe:
 * în primele 14 zile se închide și banii se întorc, mai târziu doar nu se mai reînnoiește. O plată picată nu se mai încearcă.
 */
async function opresteStripe(env, c) {
  if (!c.abonament || !["active", "trialing", "past_due", "unpaid", "incomplete"].includes(c.stare) || c.se_opreste && ["active", "trialing"].includes(c.stare)) return;
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`), viu = ["active", "trialing"].includes(s.status), nou = s.status === "trialing" || (s.start_date ?? s.created) > acum() - 14 * ZI;
  if (viu && !nou) { await stripe(env, "POST", `subscriptions/${encodeURIComponent(s.id)}`, { cancel_at_period_end: "true" }); await anuntaDublu(env, c, s, 0, sfarsitul(s)); }
  else if (viu) await anuntaDublu(env, c, s, await inchideInPlus(env, s));
  else await inchidePicat(env, s);
  await actualizeazaAbonament(env, c.abonament);
}
/** O plată picată nu se mai încearcă: abonamentul se închide și factura se anulează. */
async function inchidePicat(env, s) {
  if (s.status !== "canceled") await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(s.id)}`);
  const f = typeof s.latest_invoice === "string" ? s.latest_invoice : s.latest_invoice?.id;
  if (f && (await stripe(env, "GET", `invoices/${encodeURIComponent(f)}`)).status === "open") await stripe(env, "POST", `invoices/${encodeURIComponent(f)}/void`);
}
/** Spune omului ce s-a schimbat la abonament. */
async function anuntaStarea(env, cont, s, plan, sfarsit, prima) {
  if (!sePoate(env)) return;
  const c = await env.DB.prepare("SELECT email FROM conturi WHERE id = ?").bind(cont).first(), seOpreste = !!(s.cancel_at_period_end || s.cancel_at);
  if (s.status === "past_due") await anunta(env, c.email, `picata:${s.id}:${sfarsit}`, prima ? EMAILURI.picata(plan) : EMAILURI.nereinnoita(plan));
  else if (seOpreste && ["trialing", "active"].includes(s.status)) await anunta(env, c.email, `oprit:${s.id}:${sfarsit}`, EMAILURI.oprit(sfarsit));
  else if (s.status === "trialing") await anunta(env, c.email, `proba:${s.id}`, EMAILURI.proba(plan, sfarsit));
}
/** Doar suma și momentul, pentru graficele administratorului. Același id nu se numără de două ori. */
const tineIncasarea = (env, id, suma, la = acum()) => env.DB.prepare("INSERT INTO incasari (id, la, suma) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING").bind(id, la, suma).run();
/** Stripe a încasat o factură a noastră. Contul Stripe e folosit și de altă aplicație, deci ne uităm întâi al cui e abonamentul. */
async function facturaPlatita(env, f) {
  const d = f.parent?.subscription_details, id = typeof d?.subscription === "string" ? d.subscription : d?.subscription?.id;
  if (!id || !d.metadata?.cont || !(f.amount_paid > 0)) return;
  await tineIncasarea(env, f.id, f.amount_paid, f.status_transitions?.paid_at ?? acum());
  await env.DB.prepare("UPDATE conturi SET a_platit = 1 WHERE id = ?").bind(d.metadata.cont).run();
  await actualizeazaAbonament(env, id);
  const c = await env.DB.prepare("SELECT email, plan, taxare FROM conturi WHERE id = ? AND abonament = ?").bind(d.metadata.cont, id).first();
  if (!c) return;
  // O plată întoarsă deja (abonamentul s-a închis) nu mai primește mulțumiri.
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(id)}`); if (!["active", "trialing"].includes(s.status)) return;
  await anunta(env, c.email, `platita:${f.id}`, EMAILURI.platita(c.plan ?? "anual", f.amount_paid, c.taxare, (s.start_date ?? s.created) > acum() - 14 * ZI));
}
/** Din oră în oră: cui i se ia curând prima plată și cui i se reînnoiește abonamentul anual peste o săptămână. */
async function amintiri(env) {
  if (!sePoate(env)) return;
  const t = acum();
  for (const c of (await env.DB.prepare("SELECT email, plan, taxare, abonament FROM conturi WHERE stare = 'trialing' AND se_opreste = 0 AND taxare > ? AND taxare <= ? LIMIT 200").bind(t + ORA, t + 3 * ORA + 600).all()).results) {
    let card; try { card = (await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`, { "expand[0]": "default_payment_method" })).default_payment_method?.card?.last4; } catch {}
    await anunta(env, c.email, `curand:${c.abonament}`, EMAILURI.curand(c.plan ?? "anual", c.taxare, card));
  }
  for (const c of (await env.DB.prepare("SELECT email, plan, taxare, abonament FROM conturi WHERE stare = 'active' AND plan = 'anual' AND se_opreste = 0 AND taxare > ? AND taxare <= ? LIMIT 200").bind(t + 6 * ZI, t + 7 * ZI).all()).results)
    await anunta(env, c.email, `reinnoire:${c.abonament}:${c.taxare}`, EMAILURI.reinnoire(c.plan, c.taxare));
}
/** La sfârșitul celor 24 de ore, Stripe lasă factura o oră în așteptare. O încasăm pe loc. */
async function incaseazaAcum(env, idAbonament) {
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(idAbonament)}`);
  if (!s.metadata?.cont || s.status !== "active" || !s.latest_invoice) return;
  const f = encodeURIComponent(typeof s.latest_invoice === "string" ? s.latest_invoice : s.latest_invoice.id), i = await stripe(env, "GET", `invoices/${f}`);
  if (i.status !== "draft" || !(i.amount_due > 0)) return;
  // Dacă banca refuză, Stripe trece abonamentul pe „neplătit”, iar noi citim starea imediat după.
  try { await stripe(env, "POST", `invoices/${f}/finalize`, { auto_advance: "true" }); await stripe(env, "POST", `invoices/${f}/pay`); } catch (e) { if (!(e instanceof Eroare)) throw e; }
}
/** Abonamentul din App Store se schimbă doar la Apple. */
function nuDinApple(c, plus = "") { if (sursaCont(c) === "apple") throw new Eroare(409, `Abonamentul tău este din App Store. Îl schimbi sau îl oprești de pe iPhone: Configurări, numele tău, Abonamente.${plus}`); }
/** Oprește sau reia plata automată. În cele 24 de ore, oprirea înseamnă că nu se ia niciun ban. */
async function opreste(env, c, da) {
  nuDinApple(c);
  if (!c.abonament || c.platit_pana <= acum()) throw new Eroare(404, "Nu ai un abonament activ.");
  await stripe(env, "POST", `subscriptions/${encodeURIComponent(c.abonament)}`, { cancel_at_period_end: String(da) });
  await actualizeazaAbonament(env, c.abonament);
  const n = await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(c.id).first();
  return json(vedere(env, n, await revizia(env, c.id)));
}
async function plata(cerere, env, c, baza) {
  if (esteAdmin(env, c)) throw new Eroare(409, "Contul de administrator nu plătește.");
  if (dinApple(c)) throw new Eroare(409, "Ai deja un abonament activ, din App Store. Îl schimbi sau îl oprești de pe iPhone: Configurări, numele tău, Abonamente.");
  if (sursaCont(c) === "apple") throw new Eroare(409, "Apple nu a putut lua plata abonamentului din App Store și mai încearcă. Ca să nu plătești de două ori, repară plata sau oprește abonamentul de pe iPhone: Configurări, numele tău, Abonamente.");
  if (c.platit_pana > acum()) throw new Eroare(409, "Ai deja un abonament activ.");
  const plan = (await corp(cerere)).plan === "lunar" ? "lunar" : "anual", stare = stareCont(c), proba = !!env.CARD_INTAI && stare === "nou";
  // Plata picată se înlocuiește cu una nouă: abonamentul vechi se închide, ca Stripe să nu mai ia bani și pentru el.
  if (stare === "picata" && c.abonament) {
    const v = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`);
    if (["active", "trialing"].includes(v.status)) { await actualizeazaAbonament(env, c.abonament); throw new Eroare(409, "Plata tocmai a trecut. Contul este deschis din nou."); }
    await inchidePicat(env, v);
  }
  const s = await stripe(env, "POST", "checkout/sessions", {
    mode: "subscription", locale: "ro", "line_items[0][price]": plan === "lunar" ? env.PRET_LUNAR : env.PRET_ANUAL, "line_items[0][quantity]": "1",
    client_reference_id: c.id, "subscription_data[metadata][cont]": c.id, "subscription_data[description]": "ȚinCont",
    ...(proba ? { "subscription_data[trial_period_days]": "1", payment_method_collection: "always" } : {}),
    ...(c.client_stripe ? { customer: c.client_stripe } : { customer_email: c.email }),
    // Pagina de plată: simplă, în culorile aplicației, doar cu cardul (și Apple Pay sau Google Pay, unde există).
    "branding_settings[display_name]": "ȚinCont", "branding_settings[background_color]": "#2337e0", "branding_settings[button_color]": "#ff9447",
    "branding_settings[border_style]": "pill", "branding_settings[font_family]": "inter",
    "branding_settings[icon][type]": "url", "branding_settings[icon][url]": "https://raw.githubusercontent.com/ItsRagnarok/evidenta-pfa-ios/main/App/Assets.xcassets/AppIcon.appiconset/icon.png",
    "payment_method_types[0]": "card", "wallet_options[link][display]": "never", "adaptive_pricing[enabled]": "false", billing_address_collection: "required",
    "custom_text[submit][message]": proba ? `Azi plătești 0 lei. După 24 de ore se iau ${PRETURI[plan]}, dacă nu oprești din aplicație până atunci. Ai și 14 zile în care te poți retrage, cu toți banii înapoi.`
      : "Oprești oricând din aplicație. În primele 14 zile te poți retrage și primești toți banii înapoi.",
    success_url: `${baza}/gata?s={CHECKOUT_SESSION_ID}`, cancel_url: `${baza}/gata?anulat=1`,
  });
  return json({ adresa: s.url });
}
async function portal(env, c, baza) {
  nuDinApple(c);
  if (!c.client_stripe) throw new Eroare(404, "Nu ai un abonament.");
  return json({ adresa: (await stripe(env, "POST", "billing_portal/sessions", { customer: c.client_stripe, return_url: `${baza}/gata`, locale: "ro", ...(env.PORTAL ? { configuration: env.PORTAL } : {}) })).url });
}
/** Retragerea din contract în 14 zile de la prima plată: abonamentul se oprește pe loc și banii se întorc. */
async function retragere(env, c) {
  nuDinApple(c, " Banii înapoi se cer de la Apple, la reportaproblem.apple.com.");
  if (!c.abonament || c.platit_pana <= acum()) throw new Eroare(404, "Nu ai un abonament activ.");
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`);
  if ((s.start_date ?? s.created) < acum() - 14 * ZI) throw new Eroare(409, "Au trecut cele 14 zile. Poți opri oricând reînnoirea, din Abonament.");
  const plati = (await stripe(env, "GET", "charges", { customer: c.client_stripe, limit: "10", "created[gte]": String(s.start_date ?? s.created) })).data.filter((p) => p.paid && !p.refunded);
  for (const p of plati) { await stripe(env, "POST", "refunds", { charge: p.id }); await tineIncasarea(env, `retur:${p.id}`, -(p.amount - (p.amount_refunded ?? 0))); }
  if (s.status !== "canceled") await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(c.abonament)}`);
  await actualizeazaAbonament(env, c.abonament);
  const intors = plati.reduce((t, p) => t + p.amount - (p.amount_refunded ?? 0), 0);
  if (intors > 0) await anunta(env, c.email, `retragere:${c.abonament}`, EMAILURI.retragere(intors));
  return json({ intors });
}
async function anuntStripe(cerere, env) {
  const b = new TextDecoder().decode(await octeti(cerere, 1_000_000));
  const parti = (cerere.headers.get("Stripe-Signature") ?? "").split(",").map((x) => x.trim().split("="));
  const t = parti.find(([k]) => k === "t")?.[1], semnaturi = parti.filter(([k]) => k === "v1").map(([, v]) => v);
  const bun = env.STRIPE_ANUNTURI && t && Math.abs(acum() - Number(t)) < 300 && await (async () => { const a = await hmac(env.STRIPE_ANUNTURI, `${t}.${b}`); return semnaturi.some((s) => egale(s, a)); })();
  if (!bun) throw new Eroare(400, "Semnătură greșită.");
  const e = JSON.parse(b), o = e.data.object;
  if (e.type === "customer.subscription.updated" && e.data.previous_attributes?.status === "trialing" && o.status === "active") await incaseazaAcum(env, o.id);
  if (e.type.startsWith("customer.subscription.")) await actualizeazaAbonament(env, o.id);
  else if (e.type === "invoice.paid") await facturaPlatita(env, o);
  else if (e.type === "checkout.session.completed" && o.subscription) await actualizeazaAbonament(env, o.subscription);
  return json({ ok: true });
}

async function stergeCont(env, c) {
  // Pe cel din App Store nu îl putem opri noi. Aplicația și emailul spun asta, iar contul se șterge oricum.
  const laApple = ["active", "trialing", "past_due"].includes(c.apple_stare) && !c.apple_opreste;
  // Întâi abonamentul: dacă nu se poate opri, contul rămâne, ca omul să nu plătească pentru ceva șters.
  // Și o plată picată trebuie oprită: Stripe ar mai încerca să ia banii.
  if (c.abonament && !["canceled", "incomplete_expired"].includes(c.stare)) await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(c.abonament)}`);
  await depozit(env).stergeTot(c.id);
  await env.DB.batch([...TABELE, "istoric", "evidente", "documente", "sesiuni"].map((t) => env.DB.prepare(`DELETE FROM ${t} WHERE cont = ?`).bind(c.id)).concat(env.DB.prepare("DELETE FROM conturi WHERE id = ?").bind(c.id)));
  if (sePoate(env) && !recenzent(env, c.email)) try { await trimite(env, c.email, EMAILURI.sters(!!c.abonament, laApple)); } catch (e) { console.error("email sters", e?.message); }
  return json({ ok: true });
}

const unelteApple = (env) => ({ Eroare, acum, limiteaza, opresteStripe: (c) => opresteStripe(env, c) });
const unelteFacturare = (env, c) => ({ depozit, esteAdmin, Eroare, corp, octeti, acum, sha, hmac, cripteaza, decripteaza, limiteaza, areAcces, platitor: esteAdmin(env, c) || stareCont(c) === "activ", json });

/** La întoarcerea de la Stripe citim direct abonamentul, fără să așteptăm anunțul lor. */
async function dupaPlata(env, sesiune) {
  if (!/^cs_[A-Za-z0-9_]{10,200}$/.test(sesiune ?? "")) return;
  try { const x = await stripe(env, "GET", `checkout/sessions/${sesiune}`); if (x.status === "complete" && x.subscription) await actualizeazaAbonament(env, typeof x.subscription === "string" ? x.subscription : x.subscription.id); } catch (e) { console.error("gata", e?.message); }
}

const pagina = (titlu, mesaj) => new Response(`<!doctype html><html lang="ro"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${titlu}</title><style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#2337e0;color:#fff;font:18px system-ui;text-align:center}main{padding:32px;max-width:420px}h1{font-size:32px}a{display:block;margin-top:28px;padding:16px;border-radius:16px;background:#fff;color:#11132b;font-weight:700;text-decoration:none}</style><main><h1>${titlu}</h1><p>${mesaj}</p><a href="tincont://gata">Înapoi în aplicație</a></main></html>`,
  { headers: { "Content-Type": "text/html; charset=utf-8", "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'", "Referrer-Policy": "no-referrer" } });

async function raspunde(cerere, env) {
  const u = new URL(cerere.url), ruta = `${cerere.method} ${u.pathname}`;
  switch (ruta) {
    // Aplicațiile arată intrarea cu email doar când emailurile chiar pleacă.
    case "GET /": return json({ serviciu: "ȚinCont", email: sePoate(env), ...(env.GOOGLE_APLICATIE ? { googleAplicatie: env.GOOGLE_CLIENT.split(",")[0] } : {}) });
    // De la ANAF, omul se întoarce în aplicația din browser, unde se vede în ce cont este. Codul stă după #, deci nu ajunge în jurnale.
    case "GET /spv/gata": {
      const s = (n, l = 4000) => encodeURIComponent((u.searchParams.get(n) ?? "").slice(0, l)), cod = s("code"), motiv = (u.searchParams.get("error") ?? "").replace(/[^\w.-]/g, "").slice(0, 60); if (!cod) console.error("anaf refuz la legare", motiv || "fără motiv", (u.searchParams.get("error_description") ?? "").slice(0, 200));
      return new Response(null, { status: 302, headers: { Location: `${u.origin}/app/#/spv/${cod ? `${cod}/${s("state") || "-"}` : `refuzat/${motiv || "-"}`}`, "Cache-Control": "no-store", "Referrer-Policy": "no-referrer" } });
    }
    case "GET /gata": return u.searchParams.has("anulat") ? pagina("Plata nu s-a făcut", "Nu s-a luat niciun ban. Poți încerca din nou din aplicație.") : (await limiteaza(env, `gata:${await deUnde(cerere)}`, 30, ORA).then(() => dupaPlata(env, u.searchParams.get("s")), () => {}), pagina("Mulțumim!", "Contul tău este gata. Întoarce-te în aplicație."));
    case "POST /cod": return trimiteCod(cerere, env);
    case "POST /intra": return intra(cerere, env);
    case "POST /google": return intraGoogle(cerere, env);
    case "POST /stripe": return anuntStripe(cerere, env);
    case "POST /apple/anunturi": await apple(env, unelteApple(env)).anunt((await corp(cerere, 100_000)).signedPayload); return json({ ok: true });
  }
  // Public: formularul gol de la ANAF, fără nimic despre cont.
  if (ruta.startsWith("GET /formular/")) { const r = await formular(u.pathname.slice(10)); if (r) return r; throw new Eroare(404, "Adresa nu există."); }
  const c = await autentifica(cerere, env);
  switch (ruta) {
    case "GET /cont": return json(vedere(env, await apple(env, unelteApple(env)).laZi(c), await revizia(env, c.id)));
    case "POST /apple": {
      await limiteaza(env, `apple:${c.id}`, 60, ORA); await apple(env, unelteApple(env)).leaga(c, (await corp(cerere, 50_000)).jws);
      return json(vedere(env, await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(c.id).first(), await revizia(env, c.id)));
    }
    case "GET /evidenta": return json(await citesteEvidenta(env, c));
    case "PUT /evidenta": return scrieEvidenta(cerere, env, c);
    case "GET /documente": return documente(cerere, env, c, null);
    case "POST /firma": await limiteaza(env, `firma:${c.id}`, 30, ORA); return json(await cautaFirma((await corp(cerere)).cui, new Date().toISOString().slice(0, 10), Eroare));
    case "POST /plata": return plata(cerere, env, c, u.origin);
    case "POST /portal": return portal(env, c, u.origin);
    case "POST /retragere": return retragere(env, c);
    case "POST /opreste": return opreste(env, c, true);
    case "POST /reia": return opreste(env, c, false);
    case "POST /iesire": await env.DB.prepare("DELETE FROM sesiuni WHERE amprenta = ?").bind(c.sesiune).run(); return json({ ok: true });
    // Un telefon pierdut: rămâne conectat doar dispozitivul de pe care se cere.
    case "GET /dispozitive": return json({ dispozitive: (await env.DB.prepare("SELECT amprenta, dispozitiv, folosita FROM sesiuni WHERE cont = ? ORDER BY folosita DESC LIMIT 50").bind(c.id).all()).results.map((s) => ({ nume: s.dispozitiv, folosita: s.folosita, acesta: s.amprenta === c.sesiune })) });
    // Plățile și cardul, doar ce arată Stripe: ultimele patru cifre și legătura chitanței.
    case "GET /plati": {
      if (!c.client_stripe) return json({ plati: [], card: "" });
      await limiteaza(env, `plati:${c.id}`, 60, ORA); const p = (await stripe(env, "GET", "charges", { customer: c.client_stripe, limit: "24" })).data.filter((y) => y.paid);
      // Cardul de pe abonament, nu cel de la ultima plată: omul îl poate schimba între timp.
      let k = p[0]?.payment_method_details?.card; if (c.abonament) try { const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`, { "expand[0]": "default_payment_method", "expand[1]": "customer.invoice_settings.default_payment_method" }); k = s.default_payment_method?.card ?? s.customer?.invoice_settings?.default_payment_method?.card ?? k; } catch { /* rămâne cardul ultimei plăți */ }
      return json({ plati: p.map((y) => ({ data: ziua(y.created), ce: y.refunded ? "Întoarsă pe card" : y.amount > 10000 ? "Abonament anual" : "Abonament lunar", suma: lei(y.amount).replace(" lei", ""), chitanta: /^https:\/\/[a-z.]*stripe\.com\//.test(y.receipt_url ?? "") ? y.receipt_url : null })), card: k && sursaCont(c) !== "apple" ? `${k.brand === "visa" ? "Visa" : k.brand === "mastercard" ? "Mastercard" : "Card"}, se termină în ${k.last4}` : "" });
    }
    case "POST /iesire-peste-tot": return json({ iesite: (await env.DB.prepare("DELETE FROM sesiuni WHERE cont = ? AND amprenta <> ?").bind(c.id, c.sesiune).run()).meta.changes });
    case "DELETE /cont": return stergeCont(env, c);
  }
  if (/^\/admin(\/|$)/.test(u.pathname) && esteAdmin(env, c)) return json(await administrare(cerere, env, ruta, u, c, { stareCont, sursaCont, vedere, stripe, actualizeazaAbonament, stergeCont, anunta, tineIncasarea, corp, acum, Eroare }));
  if (/^\/(facturare|facturi|primite|spv)(\/|$)/.test(u.pathname)) return facturare(cerere, env, u, c, unelteFacturare(env, c));
  const d = /^\/documente\/([1-9]\d{0,8})$/.exec(u.pathname);
  if (d) return documente(cerere, env, c, Number(d[1]));
  throw new Eroare(404, "Adresa nu există.");
}

export default {
  async fetch(cerere, env) {
    try { return await raspunde(cerere, env); } catch (e) {
      if (e instanceof Eroare) return json({ eroare: e.message, ...e.extra }, e.cod);
      console.error("neașteptat", e?.stack ?? e);
      return json({ eroare: "Serverul nu a putut răspunde acum. Încearcă mai târziu." }, 500);
    }
  },
  /** Din cinci în cinci minute: facturile spre ANAF. Din oră în oră: codurile și limitele expirate, sesiunile nefolosite de 180 de zile, amintirile de plată, apoi câteva abonamente Apple. */
  async scheduled(cand, env) {
    const k = { Eroare, acum, sha, cripteaza, decripteaza, anunta, depozit }; if (cand?.cron === "*/5 * * * *") return anafDes(env, k);
    // Facturile primite au ora lor, ca o factură trimisă care așteaptă răspuns să nu le țină pe loc.
    if (cand?.cron === "2-59/10 * * * *") return primiteDes(env, k, (id) => anaf(env, id, k));
    const t = acum();
    await env.DB.batch([env.DB.prepare("DELETE FROM coduri WHERE expira < ?").bind(t), env.DB.prepare("DELETE FROM limite WHERE pana < ?").bind(t), env.DB.prepare("DELETE FROM sesiuni WHERE folosita < ?").bind(t - 180 * ZI)]);
    try { await fotografiaZilei(env, { acum, stareCont, sursaCont }); } catch (e) { console.error("panou", e?.message); }
    await amintiri(env);
    try { await primiteVechi(env, k); } catch (e) { console.error("primite", e?.name); }
    try { await anafSigilii(env, k); } catch (e) { console.error("anaf", e?.name); }
    // La urmă: verificarea semnăturilor Apple cere timp de procesor, iar dacă Cloudflare oprește rularea, restul e deja făcut.
    try { await apple(env, unelteApple(env)).dinOra(); } catch (e) { console.error("apple", e?.name); }
  },
};
