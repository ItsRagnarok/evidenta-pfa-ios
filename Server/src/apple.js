// Abonamentele din App Store: semnătura Apple, starea cerută de la Apple și anunțurile lor.
// Ce vine de pe telefon sau dintr-un anunț spune doar despre ce abonament e vorba. Starea o cerem mereu de la Apple, deci un anunț vechi, repetat sau venit târziu nu strică nimic.
// Lanțul de certificate se verifică după aceiași pași ca în biblioteca publică Apple, app-store-server-library (jws_verification).

/** Apple Root CA - G3, de la apple.com/certificateauthority. SHA-256: 63343ABFB89A6A03EBB57E9B3F5FA7BE7C4F5C756F3017B3A8C488C3653E9179. */
export const RADACINA = "MIICQzCCAcmgAwIBAgIILcX8iNLFS5UwCgYIKoZIzj0EAwMwZzEbMBkGA1UEAwwSQXBwbGUgUm9vdCBDQSAtIEczMSYwJAYDVQQLDB1BcHBsZSBDZXJ0aWZpY2F0aW9uIEF1dGhvcml0eTETMBEGA1UECgwKQXBwbGUgSW5jLjELMAkGA1UEBhMCVVMwHhcNMTQwNDMwMTgxOTA2WhcNMzkwNDMwMTgxOTA2WjBnMRswGQYDVQQDDBJBcHBsZSBSb290IENBIC0gRzMxJjAkBgNVBAsMHUFwcGxlIENlcnRpZmljYXRpb24gQXV0aG9yaXR5MRMwEQYDVQQKDApBcHBsZSBJbmMuMQswCQYDVQQGEwJVUzB2MBAGByqGSM49AgEGBSuBBAAiA2IABJjpLz1AcqTtkyJygRMc3RCV8cWjTnHcFBbZDuWmBSp3ZHtfTjjTuxxEtX/1H7YyYl3J6YRbTzBPEVoA/VhYDKX1DyxNB0cTddqXl5dvMVztK517IDvYuVTZXpmkOlEKMaNCMEAwHQYDVR0OBBYEFLuw3qFYM4iapIqZ3r6966/ayySrMA8GA1UdEwEB/wQFMAMBAf8wDgYDVR0PAQH/BAQDAgEGMAoGCCqGSM49BAMDA2gAMGUCMQCD6cHEFl4aXTQY2e3v9GwOAEZLuN+yRhHFD/3meoyhpmvOwgPUnPWTxnS4at+qIxUCMG1mihDK1A3UT82NQz60imOlM27jbdoXt2QfyFMm+YhidDkLF1vLUagM6BgD56KyKA==";
export const APLICATIA = "ro.evidentapfa.EvidentaPFA", PRODUSE = { "ro.evidentapfa.pro.lunar": "lunar", "ro.evidentapfa.pro.anual": "anual" };
const SERVERE = { Production: "https://api.storekit.apple.com", Sandbox: "https://api.storekit-sandbox.apple.com" };
const ORA = 3600, ZI = 86400, PE_ORA = 4, text = new TextEncoder();
/** Se schimbă doar din probe, cu o rădăcină făcută pe loc. Nicio variabilă și nicio cerere nu ajung aici. */
let radacina = RADACINA;
export const radacinaDeProba = (der) => { radacina = der ?? RADACINA; };

// ---- certificatele
const hex = (b) => [...b].map((x) => x.toString(16).padStart(2, "0")).join("");
const dinB64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0)), dinB64Url = (s) => { if (!/^[\w-]+$/.test(s)) throw new Error("bază 64 greșită"); return dinB64(s.replace(/-/g, "+").replace(/_/g, "/")); };
const inB64Url = (b) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
/** Un element DER: felul, conținutul și locul lui. */
function der(b, i, sfarsit) {
  const fel = b[i]; let n = b[i + 1], j = i + 2; if (n === undefined || i + 2 > sfarsit) throw new Error("certificat tăiat");
  if (n & 128) { const k = n & 127; if (k < 1 || k > 3) throw new Error("certificat greșit"); n = 0; for (let q = 0; q < k; q++) n = n * 256 + b[j++]; }
  if (!(j + n <= sfarsit)) throw new Error("certificat tăiat"); return { fel, de: i, in: j, pana: j + n, b: b.subarray(j, j + n), tot: b.subarray(i, j + n) };
}
const copii = (b, x) => { const r = []; for (let i = x.in; i < x.pana;) { const y = der(b, i, x.pana); r.push(y); i = y.pana; } return r; };
const cere = (x, fel) => { if (x?.fel !== fel) throw new Error("certificat greșit"); return x; };
const data = (x) => { const s = String.fromCharCode(...x.b), m = /^(\d{2}|\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)Z$/.exec(s); if (!m || (x.fel === 0x17) !== (m[1].length === 2) || ![0x17, 0x18].includes(x.fel)) throw new Error("dată greșită"); const a = Number(m[1]); return Date.UTC(x.fel === 0x17 ? a + (a < 50 ? 2000 : 1900) : a, m[2] - 1, m[3], m[4], m[5], m[6]); };
const CURBE = { "2a8648ce3d030107": ["P-256", 32], "2b81040022": ["P-384", 48] }, AMPRENTE = { "2a8648ce3d040302": "SHA-256", "2a8648ce3d040303": "SHA-384" };
/** Semnele puse de Apple: 1.2.840.113635.100.6.11.1 pe certificatul care semnează, 1.2.840.113635.100.6.2.1 pe cel din mijloc. */
const SEMN_FRUNZA = "2a864886f76364060b01", SEMN_MIJLOC = "2a864886f76364060201", LIMITE_CA = "551d13";
export function certificat(octeti) {
  const c = cere(der(octeti, 0, octeti.length), 0x30); if (c.pana !== octeti.length) throw new Error("certificat greșit");
  const [tbs, alg, semn, ...rest] = copii(octeti, c); if (rest.length) throw new Error("certificat greșit"); cere(tbs, 0x30); cere(semn, 0x03);
  const t = copii(octeti, tbs), [, algIn, emitent, valabil, subiect, cheie, ...extra] = cere(t[0], 0xa0) && t.slice(1), [de, pana] = copii(octeti, cere(valabil, 0x30)).map(data);
  const amprenta = AMPRENTE[hex(copii(octeti, cere(alg, 0x30))[0].b)], curba = CURBE[hex(copii(octeti, copii(octeti, cere(cheie, 0x30))[0])[1]?.b ?? [])];
  if (!amprenta || !curba || hex(alg.tot) !== hex(algIn.tot) || semn.b[0] !== 0) throw new Error("certificat cu altă semnătură");
  const ext = {}; for (const e of extra.filter((x) => x.fel === 0xa3).flatMap((x) => copii(octeti, copii(octeti, x)[0]))) { const p = copii(octeti, e), n = hex(cere(p[0], 0x06).b); if (n in ext) throw new Error("certificat greșit"); ext[n] = cere(p.at(-1), 0x04); }
  const ca = ext[LIMITE_CA] && copii(octeti, der(octeti, ext[LIMITE_CA].in, ext[LIMITE_CA].pana))[0];
  return { tbs: tbs.tot, emitent: hex(cere(emitent, 0x30).tot), subiect: hex(cere(subiect, 0x30).tot), cheie: cheie.tot, curba, amprenta, semn: semn.b.subarray(1), de, pana, ext, ca: ca?.fel === 0x01 && ca.b[0] === 0xff };
}
const cheiePublica = (c) => crypto.subtle.importKey("spki", c.cheie, { name: "ECDSA", namedCurve: c.curba[0] }, false, ["verify"]);
/** E semnat certificatul de cel de deasupra? Semnătura din certificat are două numere DER; aici se cer lipite, la lungime fixă. */
async function semnatDe(c, sus) {
  const s = cere(der(c.semn, 0, c.semn.length), 0x30), nr = copii(c.semn, s), l = sus.curba[1], r = new Uint8Array(2 * l); if (nr.length !== 2 || c.emitent !== sus.subiect) return false;
  for (const [i, n] of nr.entries()) { let b = cere(n, 0x02).b; while (b.length > l && b[0] === 0) b = b.subarray(1); if (b.length > l) return false; r.set(b, (i + 1) * l - b.length); }
  return crypto.subtle.verify({ name: "ECDSA", hash: c.amprenta }, await cheiePublica(sus), r, c.tbs);
}
/** Lanțurile dovedite bune, cu cheia frunzei și cât țin certificatele: Apple semnează luni la rând cu același, iar verificarea lui e partea scumpă. Aici ajunge doar ce a trecut toată verificarea. */
const lanturi = new Map();
const laData = ({ de, pana }, laMs) => { if (de > laMs + 60_000 || pana < laMs - 60_000) throw new Error("certificat expirat"); };
/** Lanțul: frunza semnată de cel din mijloc, acela de rădăcina fixată la noi, toate bune la data semnăturii. Întoarce cheia frunzei. */
export async function verificaLant(x5c, laMs, rad = radacina) {
  if (!Array.isArray(x5c) || x5c.length !== 3 || !x5c.every((x) => typeof x === "string" && x.length < 6000)) throw new Error("lanț greșit");
  const n = [rad, x5c[0], x5c[1]].join("|"), stiut = lanturi.get(n); if (stiut) { laData(stiut, laMs); return stiut.cheie; }
  const [frunza, mijloc] = x5c.slice(0, 2).map((x) => certificat(dinB64(x))), sus = certificat(dinB64(rad));
  if (!await semnatDe(mijloc, sus) || !await semnatDe(frunza, mijloc) || !mijloc.ca || frunza.ca || !(SEMN_FRUNZA in frunza.ext) || !(SEMN_MIJLOC in mijloc.ext)) throw new Error("lanț străin");
  const l = { de: Math.max(frunza.de, mijloc.de, sus.de), pana: Math.min(frunza.pana, mijloc.pana, sus.pana) }; laData(l, laMs);
  if (frunza.curba[0] !== "P-256") throw new Error("lanț greșit"); l.cheie = await cheiePublica(frunza);
  if (lanturi.size > 20) lanturi.clear(); lanturi.set(n, l); return l.cheie;
}
/** Ce a semnat Apple, după ce semnătura și lanțul s-au dovedit bune. Altfel aruncă. */
export async function verificaJWS(jws, acumMs = Date.now()) {
  const p = typeof jws === "string" && jws.length < 60_000 ? jws.split(".") : []; if (p.length !== 3) throw new Error("fără semnătură");
  const [cap, d] = p.slice(0, 2).map((x) => JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(dinB64Url(x)))); if (cap?.alg !== "ES256" || !d || typeof d !== "object" || !Number.isSafeInteger(d.signedDate) || d.signedDate > acumMs + 300_000) throw new Error("semnătură de alt fel");
  const k = await verificaLant(cap.x5c, d.signedDate), s = dinB64Url(p[2]); if (s.length !== 64 || !await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, k, s, text.encode(`${p[0]}.${p[1]}`))) throw new Error("semnătură greșită");
  return d;
}

// ---- starea unui abonament
/** E o cumpărare a aplicației noastre, a unui abonament al nostru? */
const aNoastra = (t) => t.bundleId === APLICATIA && Object.hasOwn(PRODUSE, t.productId) && t.type === "Auto-Renewable Subscription" && t.inAppOwnershipType !== "FAMILY_SHARED" && Object.hasOwn(SERVERE, t.environment) && /^\d{1,30}$/.test(t.originalTransactionId ?? "") && /^\d{1,30}$/.test(t.transactionId ?? "");
/** Prețul Apple vine în miimi; noi ținem bani. Alte monede nu se adună cu leii. */
const bani = (pret, moneda) => moneda === "RON" && Number.isSafeInteger(pret) && pret > 0 ? Math.round(pret / 10) : 0;
/**
 * Din răspunsul Apple, ca la Stripe: trialing, active, past_due sau canceled, și până când e deschis contul.
 * 1 activ, 2 expirat, 3 plata nu trece, 4 plata nu trece dar Apple lasă câteva zile, 5 banii întorși.
 */
export function stareaDin(status, t, r) {
  const sfarsit = Math.floor(t.expiresDate / 1000), opreste = r.autoRenewStatus !== 1; if (!Number.isSafeInteger(sfarsit) || ![1, 2, 3, 4, 5].includes(status)) throw new Error("stare Apple necunoscută");
  const x = { orig: t.originalTransactionId, mediu: t.environment, plan: PRODUSE[t.productId], opreste: opreste ? 1 : 0, suma: bani(r.renewalPrice ?? t.price, r.currency ?? t.currency), semnat: Math.max(t.signedDate, r.signedDate), taxare: sfarsit };
  if (status === 5 || t.revocationDate || status === 2) return { ...x, stare: "canceled", pana: 0 };
  if (status === 3) return { ...x, stare: "past_due", pana: 0 };
  if (status === 4) { const g = Math.floor(r.gracePeriodExpiresDate / 1000); return { ...x, stare: "past_due", pana: Number.isSafeInteger(g) ? g : 0, taxare: Number.isSafeInteger(g) ? g : sfarsit }; }
  // O oră în plus doar dacă se reînnoiește: răspunsul Apple poate întârzia puțin.
  return { ...x, stare: t.offerType === 1 && t.offerDiscountType === "FREE_TRIAL" ? "trialing" : "active", pana: sfarsit + (opreste ? 0 : ORA) };
}

export const pornit = (env) => !!(env.APPLE_CHEIE && env.APPLE_CHEIE_ID && env.APPLE_EMITENT);
export const appleViu = (c, t) => (c.apple_pana ?? 0) > t;
/** Apple mai încearcă să ia banii: cât timp nu e oprit acolo, un al doilea abonament s-ar putea plăti dublu. */
export const appleReincearca = (c, t) => !appleViu(c, t) && c.apple_stare === "past_due" && !c.apple_opreste;

/** k: Eroare, acum, limiteaza și opresteStripe (ce facem cu abonamentul Stripe când vine unul Apple plătit). */
export function apple(env, k) {
  const { Eroare, acum, limiteaza } = k, sql = (s, ...v) => env.DB.prepare(s).bind(...v), nuRaspunde = () => new Eroare(503, "App Store nu răspunde acum. Cumpărarea ta nu se pierde: încearcă din nou peste câteva minute.");
  async function bilet() {
    const d = dinB64(env.APPLE_CHEIE.replace(/-----[A-Z ]+-----/g, "").replace(/\\n|\s/g, "")), c = await crypto.subtle.importKey("pkcs8", d, { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]), t = acum();
    const x = [{ alg: "ES256", kid: env.APPLE_CHEIE_ID.trim(), typ: "JWT" }, { iss: env.APPLE_EMITENT.trim(), iat: t, exp: t + 300, aud: "appstoreconnect-v1", bid: APLICATIA }].map((y) => inB64Url(text.encode(JSON.stringify(y)))).join(".");
    return `${x}.${inB64Url(new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, c, text.encode(x))))}`;
  }
  /** O cerere la App Store Server API. Orice nu iese bine înseamnă „nu știm”, nu „nu are abonament”. */
  async function api(mediu, metoda, cale, corp) {
    let r, x = null; try {
      r = await fetch(`${SERVERE[mediu]}/inApps/v1/${cale}`, { method: metoda, headers: { Authorization: `Bearer ${await bilet()}`, Accept: "application/json", ...(corp ? { "Content-Type": "application/json" } : {}) }, body: corp && JSON.stringify(corp), signal: AbortSignal.timeout(8000) });
      if (metoda === "GET" || !r.ok) x = await r.json().catch(() => null);
    } catch (e) { console.error("apple", cale.split("/")[0], e?.name); throw nuRaspunde(); }
    if (!r.ok || metoda === "GET" && !x) { console.error("apple", cale.split("/")[0], mediu, r.status, x?.errorCode); throw nuRaspunde(); } return x;
  }
  /** Ce a venit de la Apple trece prin aceeași verificare a semnăturii ca orice altceva. */
  const tranzactie = async (jws, mediu, orig) => { const t = await verificaJWS(jws); if (!aNoastra(t) || t.environment !== mediu || orig && t.originalTransactionId !== orig) throw new Error("tranzacție străină"); return t; };
  async function starea(orig, mediu) {
    const x = await api(mediu, "GET", `subscriptions/${orig}`); try {
      const l = (x.data ?? []).flatMap((g) => g.lastTransactions ?? []).find((y) => y.originalTransactionId === orig), t = await tranzactie(l.signedTransactionInfo, mediu, orig), r = await verificaJWS(l.signedRenewalInfo); if (r.originalTransactionId !== orig || r.environment !== mediu) throw new Error("reînnoire străină");
      return { ...stareaDin(l.status, t, r), tranzactie: t };
    } catch (e) { console.error("apple stare", e?.message); throw nuRaspunde(); }
  }
  /** Banii adevărați, pentru graficele administratorului. Probele Apple (Sandbox) nu intră niciodată. proaspat: tranzacția e cerută acum de la Apple. */
  async function tineBanii(t, proaspat) {
    const suma = bani(t.price, t.currency), n = `apple:${t.transactionId}`, retur = `apple-retur:${t.transactionId}`; if (t.environment !== "Production" || !suma) return;
    const parte = Number.isSafeInteger(t.revocationPercentage) ? Math.min(100_000, Math.max(0, t.revocationPercentage)) : 100_000, pune = "INSERT INTO incasari (id, la, suma) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING";
    await env.DB.batch([sql(pune, n, Math.floor(t.purchaseDate / 1000) || acum(), suma), ...(t.revocationDate ? [sql(pune, retur, Math.floor(t.revocationDate / 1000), -Math.round(suma * parte / 100_000))] : proaspat ? [sql("DELETE FROM incasari WHERE id = ?", retur)] : [])]);
  }
  const cont = (id) => sql("SELECT * FROM conturi WHERE id = ?", id).first();
  /**
   * Citește abonamentul de la Apple și îl scrie în contul lui. Al cui este: întâi contul pus la cumpărare (appAccountToken),
   * apoi cel legat deja, apoi cel care îl cere acum. Un abonament stă într-un singur cont.
   */
  async function aduce(orig, mediu, cerut) {
    const s = await starea(orig, mediu); await tineBanii(s.tranzactie, true);
    const semn = String(s.tranzactie.appAccountToken ?? "").toLowerCase(), alSemnului = semn && (await sql("SELECT id FROM conturi WHERE id = ?", semn).first())?.id, detinator = (await sql("SELECT id FROM conturi WHERE apple_tx = ?", orig).first())?.id, id = alSemnului || detinator || cerut;
    const altul = () => new Eroare(409, "Abonamentul din App Store este legat de alt cont ȚinCont. Intră în contul cu care l-ai cumpărat.");
    if (!id) return null; if (cerut && id !== cerut) throw altul();
    const c = await cont(id), t = acum(); if (!c) return null;
    // Contul are deja alt abonament Apple, deschis: rămâne cel mai bun. Unul de probă nu ia niciodată locul unuia plătit.
    if (c.apple_tx && c.apple_tx !== orig) { const rang = (m) => m === "Production" ? 1 : 0, a = rang(s.mediu) - rang(c.apple_mediu); if (!(s.pana > t && (!appleViu(c, t) || a > 0 || a === 0 && s.pana > c.apple_pana))) return c; }
    try {
      await env.DB.batch([...(alSemnului ? [sql("UPDATE conturi SET apple_tx = NULL, apple_mediu = NULL, apple_stare = 'canceled', apple_pana = 0 WHERE apple_tx = ? AND id <> ?", orig, id)] : []),
        // Un răspuns mai vechi decât cel scris deja nu se pune peste el.
        sql("UPDATE conturi SET apple_tx = ?1, apple_mediu = ?2, apple_stare = ?3, apple_plan = ?4, apple_pana = ?5, apple_taxare = ?6, apple_opreste = ?7, apple_suma = ?8, apple_semnat = ?9, proba_luata = 1, a_platit = MAX(a_platit, ?10) WHERE id = ?11 AND (apple_tx IS NOT ?1 OR apple_semnat <= ?9)", orig, s.mediu, s.stare, s.plan, s.pana, s.taxare, s.opreste, s.suma, s.semnat, s.mediu === "Production" && s.tranzactie.price > 0 ? 1 : 0, id)]);
    } catch (e) { if (/UNIQUE/.test(e?.message)) throw altul(); throw e; }
    // Cumpărat din afara aplicației sau dintr-un cont șters: îi spunem lui Apple contul de acum, ca reînnoirile să vină cu el.
    if (!alSemnului && detinator !== id) try { await api(mediu, "PUT", `transactions/${orig}/appAccountToken`, { appAccountToken: id }); } catch {}
    const n = await cont(id); if (n?.apple_mediu === "Production" && ["active", "trialing"].includes(n.apple_stare) && appleViu(n, t)) try { await k.opresteStripe(n); } catch (e) { console.error("apple și stripe", e?.message); }
    return n && cont(id);
  }
  return {
    /** Cumpărarea trimisă de telefon. Telefonul o închide la Apple doar după ce răspundem bine. */
    async leaga(c, jws) {
      if (!pornit(env)) throw new Eroare(503, "Abonamentul din App Store nu este pornit încă. Cumpărarea ta nu se pierde.");
      let t; try { t = await verificaJWS(jws); if (!aNoastra(t)) throw new Error("altă aplicație sau alt produs"); } catch (e) { console.error("apple refuzat", e?.message); throw new Eroare(400, "App Store nu a confirmat cumpărarea. Încearcă din nou."); }
      await aduce(t.originalTransactionId, t.environment, c.id);
    },
    /** App Store Server Notifications V2. Un răspuns rău îl face pe Apple să încerce din nou, mai târziu. */
    async anunt(jws) {
      if (!pornit(env)) throw new Eroare(503, "Abonamentul din App Store nu este pornit încă.");
      const nu = (m) => { console.error("apple anunț", m); return new Eroare(400, "Anunț greșit."); };
      let d; try { d = await verificaJWS(jws); } catch (e) { throw nu(e?.message); }
      if (typeof d.notificationType !== "string") throw nu("nu e un anunț"); const x = d.data; if (!x) return; // rezumate și alte feluri, fără un abonament anume
      if (x.bundleId !== APLICATIA || !Object.hasOwn(SERVERE, x.environment) || x.environment === "Production" && env.APPLE_APLICATIE && String(x.appAppleId) !== env.APPLE_APLICATIE.trim()) throw nu("altă aplicație");
      if (d.notificationType === "TEST" || !x.signedTransactionInfo) return;
      let t; try { t = await verificaJWS(x.signedTransactionInfo); if (t.bundleId !== APLICATIA || t.environment !== x.environment) throw new Error("tranzacție străină"); } catch (e) { throw nu(e?.message); }
      if (!aNoastra(t)) return;
      await tineBanii(t, false);
      // Banii întorși pot fi pentru o plată mai veche decât ultima, deci o cerem pe aceea.
      if (["REFUND", "REFUND_REVERSED"].includes(d.notificationType) && t.environment === "Production") { const r = await api(t.environment, "GET", `transactions/${t.transactionId}`); let y; try { y = await tranzactie(r.signedTransactionInfo, t.environment, t.originalTransactionId); } catch (e) { console.error("apple retur", e?.message); throw nuRaspunde(); } await tineBanii(y, true); }
      await aduce(t.originalTransactionId, t.environment);
    },
    /** La deschiderea aplicației: dacă a trecut termenul și nu știm dacă s-a reînnoit, întrebăm pe loc, cel mult din cinci în cinci minute. */
    async laZi(c) {
      const t = acum(); if (!pornit(env) || !c.apple_tx || c.apple_stare === "canceled" || c.apple_taxare > t || c.apple_semnat / 1000 > t - 300) return c;
      // Dacă Apple nu răspunde, aplicația nu așteaptă după el la fiecare deschidere.
      try { await limiteaza(env, `apple-azi:${c.id}`, 1, 300); await aduce(c.apple_tx, c.apple_mediu); } catch { return c; } return await cont(c.id) ?? c;
    },
    /**
     * Din oră în oră, puține odată: planul gratuit Cloudflare dă 10 ms de procesor la o rulare. Pe rând, una ajunsă la termen și una neverificată de o zi.
     * E doar plasa de siguranță: schimbările vin prin anunțuri și la deschiderea aplicației. În Sandbox, Apple trimite fiecare anunț o singură dată.
     */
    async dinOra() {
      if (!pornit(env)) return; const t = acum();
      // Un abonament Stripe rămas pornit lângă unul Apple plătit, dacă Stripe nu a răspuns atunci. Și dacă omul l-a oprit între timp pe cel Apple: e tot plătit.
      for (const c of (await sql("SELECT * FROM conturi WHERE apple_mediu = 'Production' AND apple_pana > ?1 AND apple_stare IN ('active', 'trialing') AND abonament IS NOT NULL AND (stare IN ('active', 'trialing') AND se_opreste = 0 OR stare IN ('past_due', 'unpaid', 'incomplete')) ORDER BY random() LIMIT 3", t).all()).results) try { await k.opresteStripe(c); } catch (e) { console.error("apple și stripe", e?.cod ?? e?.name); }
      const deVazut = `SELECT apple_tx, apple_mediu, la_termen, ROW_NUMBER() OVER (PARTITION BY la_termen ORDER BY random()) AS rand FROM (SELECT *, apple_taxare BETWEEN ?1 AND ?2 AS la_termen FROM conturi WHERE apple_tx IS NOT NULL AND apple_stare <> 'canceled') WHERE apple_semnat < 1000 * CASE WHEN la_termen THEN ?3 ELSE ?4 END ORDER BY rand, la_termen DESC LIMIT ${PE_ORA}`;
      for (const c of (await sql(deVazut, t - 3 * ZI, t + ORA, t - 3000, t - ZI).all()).results) try { await aduce(c.apple_tx, c.apple_mediu); } catch (e) { console.error("apple din oră în oră", e?.cod ?? e?.name); }
    },
  };
}
