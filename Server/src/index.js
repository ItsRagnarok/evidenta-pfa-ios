// Serverul ȚinCont: conturi, copia evidenței fiecărui client și abonamentul Stripe.
// Fiecare cerere vede doar datele contului din token. Evidența stă criptată în bază, cu o cheie diferită pentru fiecare cont.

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
async function cheieCont(env, cont) {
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
const PRETURI = { lunar: "29,99", anual: "249,99" };
/** nou: alege abonamentul și pune cardul; proba: gratuit, cu cardul pus; gratuit: proba veche, fără card; activ; picata: plata nu a trecut; incheiat. */
const stareCont = (c) => {
  if (c.platit_pana > acum()) return c.stare === "trialing" ? "proba" : "activ";
  if (["past_due", "unpaid", "incomplete"].includes(c.stare)) return "picata";
  if (c.proba_pana > acum()) return "gratuit";
  return c.proba_pana || c.proba_luata ? "incheiat" : "nou";
};
const areAcces = (c) => Math.max(c.proba_pana, c.platit_pana) > acum();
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
  await limiteaza(env, `intra-ip:${await sha(cerere.headers.get("CF-Connecting-IP") ?? "")}`, 60, ORA);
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
// Intrarea pe iPhone prin browser: pagina dă un cod bun 5 minute și o singură dată, legat de un secret pe care îl știe doar aplicația care l-a cerut.
async function codTelefon(cerere, env, c) {
  const p = String((await corp(cerere)).provocare ?? "");
  if (!/^[0-9a-f]{64}$/.test(p)) throw new Eroare(400, "Cerere greșită.");
  const d = btoa(String.fromCharCode(...text.encode(JSON.stringify({ c: c.id, e: c.email, p, x: acum() + 300 })))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  return json({ cod: `${d}.${await hmac(env.CHEIE_DATE, `telefon:${d}`)}` });
}
async function intraTelefon(cerere, env) {
  const x = await corp(cerere), [d, s] = String(x.cod ?? "").split("."), nu = () => new Eroare(403, "Codul de intrare nu este bun sau a expirat. Încearcă din nou.");
  await limiteaza(env, `intra-ip:${await sha(cerere.headers.get("CF-Connecting-IP") ?? "")}`, 60, ORA);
  if (!d || !s || !egale(s, await hmac(env.CHEIE_DATE, `telefon:${d}`))) throw nu();
  const v = dinJWT(d);
  if (v.x < acum() || v.p !== await sha(String(x.secret ?? ""))) throw nu();
  try { await limiteaza(env, `bilet:${s}`, 1, ORA); } catch { throw nu(); }
  const c = await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(v.c).first();
  if (!c) throw nu();
  return sesiuneNoua(env, c, x.dispozitiv);
}
async function sesiuneNoua(env, cont, dispozitiv) {
  const token = hex(crypto.getRandomValues(new Uint8Array(32))), t = acum();
  await env.DB.prepare("INSERT INTO sesiuni (amprenta, cont, dispozitiv, creata, folosita) VALUES (?, ?, ?, ?, ?)").bind(await sha(token), cont.id, String(dispozitiv ?? "Telefon").slice(0, 60), t, t).run();
  return json({ token, cont: vedere(cont, await revizia(env, cont.id)) });
}

const vedere = (c, revizie) => ({ email: c.email, stare: stareCont(c), plan: c.plan ?? null, seTaxeaza: c.taxare ?? 0, accesPana: Math.max(c.proba_pana, c.platit_pana), proba: c.platit_pana <= acum(), abonament: c.platit_pana > acum(), seOpreste: !!c.se_opreste, revizie });
const revizia = async (env, id) => (await env.DB.prepare("SELECT revizie FROM evidente WHERE cont = ?").bind(id).first())?.revizie ?? 0;

async function autentifica(cerere, env) {
  const t = /^Bearer ([0-9a-f]{64})$/.exec(cerere.headers.get("Authorization") ?? "")?.[1];
  const c = t && await env.DB.prepare("SELECT c.*, s.amprenta AS sesiune, s.folosita FROM sesiuni s JOIN conturi c ON c.id = s.cont WHERE s.amprenta = ?").bind(await sha(t)).first();
  if (!c || c.folosita < acum() - 180 * ZI) throw new Eroare(401, "Intră din nou în cont.");
  if (c.folosita < acum() - ZI) await env.DB.prepare("UPDATE sesiuni SET folosita = ? WHERE amprenta = ?").bind(acum(), c.sesiune).run();
  return c;
}
function emailCurat(e) {
  const x = String(e ?? "").trim().toLowerCase();
  if (x.length > 254 || !/^[^\s@<>"',;]+@[^\s@<>"',;]+\.[^\s@<>"',;.]{2,}$/.test(x)) throw new Eroare(400, "Adresa de email nu este corectă.");
  return x;
}

// Emailuri
const b64 = (s) => btoa(String.fromCharCode(...text.encode(s)));
const antet = (s) => /^[\x20-\x7e]*$/.test(s) ? s : (s.match(/.{1,12}/gsu) ?? []).map((x) => `=?UTF-8?B?${b64(x)}?=`).join("\r\n ");
const curatHTML = (s) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
/** Mesajul întreg, ca text și ca pagină simplă cu un buton. */
function mesajEmail(env, m) {
  const hotar = `tincont-${crypto.randomUUID()}`, linii = (x) => b64(x).replace(/.{1,76}/g, "$&\r\n");
  const html = `<!doctype html><html lang="ro"><body style="margin:0;background:#f1f2fa;font:17px/1.5 system-ui,-apple-system,Segoe UI,sans-serif;color:#11132b"><div style="max-width:480px;margin:0 auto;padding:28px 20px"><div style="background:#2337e0;color:#fff;font-weight:800;font-size:20px;padding:18px 24px;border-radius:18px 18px 0 0">ȚinCont</div><div style="background:#fff;padding:24px;border-radius:0 0 18px 18px">${m.text.split("\n\n").map((x) => `<p style="margin:0 0 16px">${curatHTML(x).replace(/\n/g, "<br>")}</p>`).join("")}${m.buton ? `<a href="${curatHTML(m.adresa)}" style="display:block;background:#2337e0;color:#fff;text-align:center;text-decoration:none;font-weight:700;padding:16px;border-radius:14px">${curatHTML(m.buton)}</a>` : ""}</div></div></body></html>`;
  return [`From: ${antet("ȚinCont")} <${env.SMTP_CONT}>`, `To: <${m.to}>`, ...(env.EMAIL_CONTACT ? [`Reply-To: <${env.EMAIL_CONTACT}>`] : []), `Subject: ${antet(m.subject)}`, `Date: ${new Date().toUTCString().replace("GMT", "+0000")}`,
    `Message-ID: <${crypto.randomUUID()}@${env.SMTP_CONT.split("@")[1]}>`, "Auto-Submitted: auto-generated", "MIME-Version: 1.0", `Content-Type: multipart/alternative; boundary="${hotar}"`, "",
    `--${hotar}`, "Content-Type: text/plain; charset=utf-8", "Content-Transfer-Encoding: base64", "", linii(m.text + (m.buton ? `\n\n${m.buton}: ${m.adresa}` : "")),
    `--${hotar}`, "Content-Type: text/html; charset=utf-8", "Content-Transfer-Encoding: base64", "", linii(html), `--${hotar}--`].join("\r\n");
}
/** Trimite prin căsuța de email a domeniului, pe conexiune criptată. */
async function smtp(env, m) {
  const connect = env.CONEXIUNE ?? (await import("cloudflare:sockets")).connect;
  const s = connect({ hostname: env.SMTP_SERVER, port: 465 }, { secureTransport: "on" }), w = s.writable.getWriter(), r = s.readable.getReader(), d = new TextDecoder();
  let primit = "";
  const spune = async (linie, bun) => {
    if (linie !== null) await w.write(text.encode(linie + "\r\n"));
    for (;;) {
      const x = /^(?:\d{3}-[^\n]*\n)*(\d{3})(?: [^\n]*)?\r?\n/.exec(primit);
      if (x) { primit = primit.slice(x[0].length); if (x[1] !== bun) throw new Error(`smtp ${x[1]} în loc de ${bun}`); return; }
      const { value, done } = await r.read();
      if (done) throw new Error("smtp închis");
      primit += d.decode(value, { stream: true });
    }
  };
  let ceas;
  try {
    await Promise.race([new Promise((_, nu) => { ceas = setTimeout(() => nu(new Error("smtp fără răspuns")), 20_000); }), (async () => {
      await spune(null, "220"); await spune("EHLO tincont.electrofield.ro", "250"); await spune("AUTH LOGIN", "334"); await spune(b64(env.SMTP_CONT), "334"); await spune(b64(env.SMTP_PAROLA), "235");
      await spune(`MAIL FROM:<${env.SMTP_CONT}>`, "250"); await spune(`RCPT TO:<${m.to}>`, "250"); await spune("DATA", "354"); await spune(mesajEmail(env, m) + "\r\n.", "250");
      try { await w.write(text.encode("QUIT\r\n")); } catch {}
    })()]);
  } finally { clearTimeout(ceas); try { await s.close(); } catch {} }
}
const trimiteEmail = (env, m) => env.SMTP_PAROLA ? smtp(env, m) : env.EMAIL.send({ from: { email: env.EXPEDITOR, name: "ȚinCont" }, to: m.to, subject: m.subject, text: m.text + (m.buton ? `\n\n${m.buton}: ${m.adresa}` : "") });

async function trimiteCod(cerere, env) {
  const email = emailCurat((await corp(cerere)).email);
  await limiteaza(env, `cod-ip:${await sha(cerere.headers.get("CF-Connecting-IP") ?? "")}`, 20, ORA);
  await limiteaza(env, `cod:${email}`, 5, ORA);
  // Fără rest la împărțire: fiecare cod e la fel de probabil.
  let n; do { n = crypto.getRandomValues(new Uint32Array(1))[0]; } while (n >= 4_294_000_000);
  const cod = String(n % 1_000_000).padStart(6, "0");
  await env.DB.prepare("INSERT INTO coduri (email, amprenta, expira, incercari) VALUES (?1, ?2, ?3, 0) ON CONFLICT (email) DO UPDATE SET amprenta = ?2, expira = ?3, incercari = 0")
    .bind(email, await hmac(env.CHEIE_DATE, `${email}:${cod}`), acum() + 600).run();
  try {
    await trimiteEmail(env, {
      to: email, subject: `${cod} este codul tău ȚinCont`,
      text: `Apasă butonul ca să intri în ȚinCont. Dacă ești în aplicația de pe telefon, scrie acolo codul ${cod}.\n\nButonul și codul sunt bune 10 minute. Nu le da nimănui: noi nu le cerem niciodată.\nDacă nu ai cerut tu să intri, ignoră mesajul.`,
      // Adresa și codul stau după #, deci nu ajung la niciun server când se deschide pagina.
      buton: "Intră în cont", adresa: `https://tincont.electrofield.ro/app/#/intra/${encodeURIComponent(email)}/${cod}`,
    });
  } catch (e) { console.error("email", e?.code ?? e?.message); throw new Eroare(502, "Nu am putut trimite emailul. Verifică adresa sau încearcă mai târziu."); }
  return json({ ok: true });
}

async function intra(cerere, env) {
  const x = await corp(cerere), email = emailCurat(x.email), cod = String(x.cod ?? "").replace(/\s/g, "");
  await limiteaza(env, `intra-ip:${await sha(cerere.headers.get("CF-Connecting-IP") ?? "")}`, 60, ORA);
  // Încercarea se numără înainte de verificare, ca mai multe cereri simultane să nu treacă de limită.
  const c = await env.DB.prepare("UPDATE coduri SET incercari = incercari + 1 WHERE email = ? AND expira > ? AND incercari < 5 RETURNING amprenta").bind(email, acum()).first();
  if (!c || !egale(c.amprenta, await hmac(env.CHEIE_DATE, `${email}:${cod}`))) throw new Eroare(403, "Codul nu este bun sau a expirat. Cere altul.");
  const sters = await env.DB.prepare("DELETE FROM coduri WHERE email = ? AND amprenta = ?").bind(email, c.amprenta).run();
  if (!sters.meta.changes) throw new Eroare(403, "Codul a fost deja folosit. Cere altul.");
  const t = acum(), id = crypto.randomUUID();
  await env.DB.prepare("INSERT INTO conturi (id, email, creat, proba_pana) VALUES (?, ?, ?, ?) ON CONFLICT (email) DO NOTHING").bind(id, email, t, probaNoua(env, t)).run();
  const cont = await env.DB.prepare("SELECT * FROM conturi WHERE email = ?").bind(email).first();
  return sesiuneNoua(env, cont, x.dispozitiv);
}

// Evidența
async function citesteEvidenta(env, c) {
  const r = await env.DB.prepare("SELECT revizie, date FROM evidente WHERE cont = ?").bind(c.id).first();
  return r ? { revizie: r.revizie, date: await decomprima(await decripteaza(env, c.id, r.date)) } : { revizie: 0, date: null };
}
async function scrieEvidenta(cerere, env, c) {
  if (!areAcces(c)) throw new Eroare(402, "Contul este închis până la plată. Datele tale rămân în cont.");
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
    await d.sterge(c.id, id);
    await env.DB.prepare("DELETE FROM documente WHERE cont = ? AND id = ?").bind(c.id, id).run();
    return json({ ok: true });
  }
  if (cerere.method !== "PUT") throw new Eroare(405, "Cerere greșită.");
  if (!areAcces(c)) throw new Eroare(402, "Contul este închis până la plată. Datele tale rămân în cont.");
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
async function stripe(env, metoda, cale, campuri = {}) {
  if (!env.STRIPE_CHEIE) throw new Eroare(503, "Plata nu este pornită încă.");
  const p = new URLSearchParams(campuri).toString();
  const r = await fetch(`https://api.stripe.com/v1/${cale}${metoda === "GET" && p ? `?${p}` : ""}`, {
    method: metoda, headers: { Authorization: `Bearer ${env.STRIPE_CHEIE}`, "Stripe-Version": "2025-09-30.clover", "Content-Type": "application/x-www-form-urlencoded" }, body: metoda === "POST" ? p : undefined,
  });
  const x = await r.json();
  if (!r.ok) { console.error("stripe", cale.split("/")[0], r.status, x.error?.code); throw new Eroare(502, "Stripe nu a putut răspunde acum. Încearcă mai târziu."); }
  return x;
}
/** Citește abonamentul din Stripe și îl scrie în cont. Întrebăm mereu Stripe, pentru că anunțurile pot veni în altă ordine. */
async function actualizeazaAbonament(env, idAbonament) {
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(idAbonament)}`);
  const cont = s.metadata?.cont;
  if (!cont) return;
  const rand = s.items?.data?.[0], inceput = rand?.current_period_start ?? s.current_period_start ?? 0, sfarsit = rand?.current_period_end ?? s.current_period_end ?? 0;
  // Prima plată, cea de după cele 24 de ore, trebuie să treacă pe loc; altfel contul se închide. La reînnoiri, 3 zile cât Stripe mai încearcă.
  const prima = !!s.trial_end && inceput <= s.trial_end;
  const pana = s.status === "past_due" ? (prima ? 0 : inceput + 3 * ZI) : ["active", "trialing"].includes(s.status) ? sfarsit + ORA : 0;
  const plan = rand?.price?.id ? (rand.price.id === env.PRET_LUNAR ? "lunar" : "anual") : null;
  // Un abonament vechi oprit nu are voie să închidă accesul dat de unul nou.
  const scris = await env.DB.prepare("UPDATE conturi SET client_stripe = ?1, abonament = ?2, stare = ?3, platit_pana = ?4, se_opreste = ?5, plan = COALESCE(?7, plan), taxare = ?8, proba_luata = MAX(proba_luata, ?9) WHERE id = ?6 AND (abonament IS NULL OR abonament = ?2 OR ?4 > platit_pana)")
    .bind(typeof s.customer === "string" ? s.customer : s.customer.id, s.id, s.status, pana, s.cancel_at_period_end || s.cancel_at ? 1 : 0, cont, plan, sfarsit, s.trial_end ? 1 : 0).run();
  if (scris.meta.changes) await anunta(env, cont, s, plan ?? "anual", sfarsit, prima);
}
const candva = (t) => new Date(t * 1000).toLocaleString("ro-RO", { timeZone: "Europe/Bucharest", day: "numeric", month: "long", hour: "2-digit", minute: "2-digit" }).replace(/,? (?:la )?(?=\d\d:)/, ", ora ");
/** Emailurile despre plată, fiecare o singură dată. Dacă emailul nu pleacă, abonamentul merge mai departe. */
async function anunta(env, cont, s, plan, sfarsit, prima) {
  const ce = s.status === "trialing" && !s.cancel_at_period_end && !s.cancel_at ? "proba" : s.status === "past_due" ? "picata" : null;
  if (!ce || !env.EMAILURI) return;
  const nou = await env.DB.prepare("INSERT INTO limite (cheie, pana, n) VALUES (?, ?, 1) ON CONFLICT (cheie) DO NOTHING").bind(`email:${ce}:${s.id}:${ce === "picata" ? sfarsit : ""}`, acum() + 60 * ZI).run();
  if (!nou.meta.changes) return;
  const c = await env.DB.prepare("SELECT email FROM conturi WHERE id = ?").bind(cont).first(), lei = `${PRETURI[plan]} lei`, adresa = "https://tincont.electrofield.ro/app/#/abonament";
  try {
    await trimiteEmail(env, ce === "proba"
      ? { to: c.email, subject: "Ai 24 de ore gratuite în ȚinCont", text: `Salut!\n\nFolosești tot ce are ȚinCont, gratuit, până pe ${candva(sfarsit)}. Atunci se iau ${lei} de pe card, pentru abonamentul ${plan}.\n\nNu vrei să continui? Oprești din aplicație, de la Abonament, și nu plătești nimic.`, buton: "Vezi sau oprește abonamentul", adresa }
      : { to: c.email, subject: "Plata pentru ȚinCont nu a trecut", text: `Salut!\n\nBanca nu a aprobat plata de ${lei} pentru abonamentul ${plan}.\n\n${prima ? "Contul tău este închis până la plată. Datele sunt păstrate în siguranță, iar contul se redeschide imediat ce plătești." : "Mai încercăm câteva zile. Verifică dacă ai bani pe card sau schimbă cardul, ca să nu se închidă contul."}`, buton: prima ? "Plătește și redeschide contul" : "Verifică abonamentul", adresa });
  } catch (e) { console.error("email", e?.message); }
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
/** Oprește sau reia plata automată. În cele 24 de ore, oprirea înseamnă că nu se ia niciun ban. */
async function opreste(env, c, da) {
  if (!c.abonament || c.platit_pana <= acum()) throw new Eroare(404, "Nu ai un abonament activ.");
  await stripe(env, "POST", `subscriptions/${encodeURIComponent(c.abonament)}`, { cancel_at_period_end: String(da) });
  await actualizeazaAbonament(env, c.abonament);
  const n = await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(c.id).first();
  return json(vedere(n, await revizia(env, c.id)));
}
async function plata(cerere, env, c, baza) {
  if (c.platit_pana > acum()) throw new Eroare(409, "Ai deja un abonament activ.");
  const plan = (await corp(cerere)).plan === "lunar" ? "lunar" : "anual", stare = stareCont(c), proba = !!env.CARD_INTAI && stare === "nou";
  // Plata picată se înlocuiește cu una nouă: abonamentul vechi se închide, ca Stripe să nu mai ia bani și pentru el.
  if (stare === "picata" && c.abonament) {
    const v = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`);
    if (["active", "trialing"].includes(v.status)) { await actualizeazaAbonament(env, c.abonament); throw new Eroare(409, "Plata tocmai a trecut. Contul este deschis din nou."); }
    if (v.status !== "canceled") await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(c.abonament)}`);
    const f = typeof v.latest_invoice === "string" ? v.latest_invoice : v.latest_invoice?.id;
    if (f && (await stripe(env, "GET", `invoices/${encodeURIComponent(f)}`)).status === "open") await stripe(env, "POST", `invoices/${encodeURIComponent(f)}/void`);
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
    "custom_text[submit][message]": proba ? `Azi plătești 0 lei. După 24 de ore se iau ${PRETURI[plan]} lei, dacă nu oprești din aplicație până atunci. Ai și 14 zile în care te poți retrage, cu toți banii înapoi.`
      : "Oprești oricând din aplicație. În primele 14 zile te poți retrage și primești toți banii înapoi.",
    success_url: `${baza}/gata?s={CHECKOUT_SESSION_ID}`, cancel_url: `${baza}/gata?anulat=1`,
  });
  return json({ adresa: s.url });
}
async function portal(env, c, baza) {
  if (!c.client_stripe) throw new Eroare(404, "Nu ai un abonament.");
  return json({ adresa: (await stripe(env, "POST", "billing_portal/sessions", { customer: c.client_stripe, return_url: `${baza}/gata`, locale: "ro", ...(env.PORTAL ? { configuration: env.PORTAL } : {}) })).url });
}
/** Retragerea din contract în 14 zile de la prima plată: abonamentul se oprește pe loc și banii se întorc. */
async function retragere(env, c) {
  if (!c.abonament || c.platit_pana <= acum()) throw new Eroare(404, "Nu ai un abonament activ.");
  const s = await stripe(env, "GET", `subscriptions/${encodeURIComponent(c.abonament)}`);
  if ((s.start_date ?? s.created) < acum() - 14 * ZI) throw new Eroare(409, "Au trecut cele 14 zile. Poți opri oricând reînnoirea din Gestionează abonamentul.");
  const plati = (await stripe(env, "GET", "charges", { customer: c.client_stripe, limit: "10", "created[gte]": String(s.start_date ?? s.created) })).data.filter((p) => p.paid && !p.refunded);
  for (const p of plati) await stripe(env, "POST", "refunds", { charge: p.id });
  if (s.status !== "canceled") await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(c.abonament)}`);
  await actualizeazaAbonament(env, c.abonament);
  return json({ intors: plati.reduce((t, p) => t + p.amount - (p.amount_refunded ?? 0), 0) });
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
  else if (e.type === "checkout.session.completed" && o.subscription) await actualizeazaAbonament(env, o.subscription);
  return json({ ok: true });
}

async function stergeCont(env, c) {
  // Întâi abonamentul: dacă nu se poate opri, contul rămâne, ca omul să nu plătească pentru ceva șters.
  // Și o plată picată trebuie oprită: Stripe ar mai încerca să ia banii.
  if (c.abonament && !["canceled", "incomplete_expired"].includes(c.stare)) await stripe(env, "DELETE", `subscriptions/${encodeURIComponent(c.abonament)}`);
  await depozit(env).stergeTot(c.id);
  await env.DB.batch(["istoric", "evidente", "documente", "sesiuni"].map((t) => env.DB.prepare(`DELETE FROM ${t} WHERE cont = ?`).bind(c.id)).concat(env.DB.prepare("DELETE FROM conturi WHERE id = ?").bind(c.id)));
  return json({ ok: true });
}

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
    case "GET /": return json({ serviciu: "ȚinCont", email: !!(env.SMTP_PAROLA || env.EMAIL_PORNIT) });
    case "GET /gata": return u.searchParams.has("anulat") ? pagina("Plata nu s-a făcut", "Nu s-a luat niciun ban. Poți încerca din nou din aplicație.") : (await dupaPlata(env, u.searchParams.get("s")), pagina("Mulțumim!", "Contul tău este gata. Întoarce-te în aplicație."));
    case "POST /cod": return trimiteCod(cerere, env);
    case "POST /intra": return intra(cerere, env);
    case "POST /google": return intraGoogle(cerere, env);
    case "POST /telefon/intra": return intraTelefon(cerere, env);
    case "POST /stripe": return anuntStripe(cerere, env);
  }
  const c = await autentifica(cerere, env);
  switch (ruta) {
    case "GET /cont": return json(vedere(c, await revizia(env, c.id)));
    case "GET /evidenta": return json(await citesteEvidenta(env, c));
    case "PUT /evidenta": return scrieEvidenta(cerere, env, c);
    case "GET /documente": return documente(cerere, env, c, null);
    case "POST /telefon": return codTelefon(cerere, env, c);
    case "POST /plata": return plata(cerere, env, c, u.origin);
    case "POST /portal": return portal(env, c, u.origin);
    case "POST /retragere": return retragere(env, c);
    case "POST /opreste": return opreste(env, c, true);
    case "POST /reia": return opreste(env, c, false);
    case "POST /iesire": await env.DB.prepare("DELETE FROM sesiuni WHERE amprenta = ?").bind(c.sesiune).run(); return json({ ok: true });
    case "DELETE /cont": return stergeCont(env, c);
  }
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
  /** În fiecare noapte: coduri și limite expirate, sesiuni nefolosite de 180 de zile. */
  async scheduled(_, env) {
    const t = acum();
    await env.DB.batch([env.DB.prepare("DELETE FROM coduri WHERE expira < ?").bind(t), env.DB.prepare("DELETE FROM limite WHERE pana < ?").bind(t), env.DB.prepare("DELETE FROM sesiuni WHERE folosita < ?").bind(t - 180 * ZI)]);
  },
};
