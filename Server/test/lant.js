// Un App Store de probă: lanț de certificate făcut pe loc, semnături ca ale lor și App Store Server API cu abonamente ținute în memorie.
import { createSign, createVerify, generateKeyPairSync, sign } from "node:crypto";

/** Certificate publice adevărate, din probele bibliotecii Apple (app-store-server-library): cel care semnează și cel din mijloc. */
export const ADEVARATE = ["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"];

// ---- certificate scrise în DER
const d = (fel, ...p) => { const b = Buffer.concat(p.map((x) => Buffer.isBuffer(x) ? x : Buffer.from(x))), n = b.length, l = n < 128 ? [n] : n < 256 ? [0x81, n] : [0x82, n >> 8, n & 255]; return Buffer.concat([Buffer.from([fel, ...l]), b]); };
const oid = (s) => { const [a, b, ...r] = s.split(".").map(Number); return d(6, [a * 40 + b, ...r.flatMap((n) => { const o = [n & 127]; while (n >>= 7) o.unshift(n & 127 | 128); return o; })]); };
const nume = (n) => d(0x30, d(0x31, d(0x30, oid("2.5.4.3"), d(0x0c, n)))), ora = (t) => d(0x17, new Date(t).toISOString().replace(/^20|[-:T]|\.\d+/g, ""));
const ext = (o, ...b) => d(0x30, oid(o), d(4, ...b)), ALG = d(0x30, oid("1.2.840.10045.4.3.3"));
export const FRUNZA = "1.2.840.113635.100.6.11.1", MIJLOC = "1.2.840.113635.100.6.2.1", AN = 365 * 864e5;
export const cheie = (curba = "P-256") => generateKeyPairSync("ec", { namedCurve: curba });
/** Un certificat semnat de cheia dată. */
export function certificat({ subiect, emitent, k, cu, ca = false, semn, de = Date.now() - AN, pana = Date.now() + AN }) {
  const tbs = d(0x30, d(0xa0, d(2, [2])), d(2, [1]), ALG, nume(emitent), d(0x30, ora(de), ora(pana)), nume(subiect), k.publicKey.export({ type: "spki", format: "der" }), d(0xa3, d(0x30, d(0x30, oid("2.5.29.19"), d(1, [0xff]), d(4, ca ? d(0x30, d(1, [0xff])) : d(0x30))), ...(semn ? [ext(semn, d(5))] : []))));
  return d(0x30, tbs, ALG, d(3, [0], sign("sha384", tbs, cu.privateKey)));
}
/** Rădăcina, mijlocul și frunza. o: ce e greșit, pentru probe. */
export function lant(o = {}) {
  const r = o.radacina ?? cheie("P-384"), m = cheie("P-384"), f = cheie(o.curba), rad = certificat({ subiect: "R", emitent: "R", k: r, cu: r, ca: true });
  const mij = certificat({ subiect: "M", emitent: o.emitentMijloc ?? "R", k: m, cu: r, ca: o.ca ?? true, semn: "mijloc" in o ? o.mijloc : MIJLOC, ...o.zileMijloc }), fr = certificat({ subiect: "F", emitent: "M", k: f, cu: m, semn: "frunza" in o ? o.frunza : FRUNZA, ca: o.frunzaCA, ...o.zile });
  return { rad, x5c: [fr, mij, rad].map((x) => x.toString("base64")), f, r };
}
const b64 = (x) => Buffer.from(typeof x === "string" ? x : JSON.stringify(x)).toString("base64url");
export const jws = (l, corp, cap = {}) => { const c = `${b64({ alg: "ES256", x5c: l.x5c, ...cap })}.${b64({ signedDate: Date.now(), ...corp })}`; return `${c}.${createSign("SHA256").update(c).sign({ key: l.f.privateKey, dsaEncoding: "ieee-p1363" }).toString("base64url")}`; };

// ---- App Store
export const PACHET = "ro.evidentapfa.EvidentaPFA";
export function magazin(cheieApi) {
  const l = lant(), x = { l, ab: {}, cereri: [], cade: false, tx: {} }; let nr = 2_000_000_000_000;
  /** Cumpără un abonament. Întoarce ce primește telefonul. */
  x.cumpara = (o = {}) => {
    const { mediu = "Production", plan = "anual", proba = false, token, zile = plan === "anual" ? 365 : 30, pret = plan === "anual" ? 249_990 : 29_990, orig = String(++nr), ...rest } = o, t = Date.now();
    const a = x.ab[orig] = { status: 1, mediu, t: { bundleId: PACHET, environment: mediu, type: "Auto-Renewable Subscription", inAppOwnershipType: "PURCHASED", productId: `ro.evidentapfa.pro.${plan}`, originalTransactionId: orig, transactionId: String(++nr), purchaseDate: t, expiresDate: t + (proba ? 3 : zile) * 864e5, price: proba ? 0 : pret, currency: "RON", ...(proba ? { offerType: 1, offerDiscountType: "FREE_TRIAL" } : {}), ...(token ? { appAccountToken: token } : {}), ...rest }, r: { originalTransactionId: orig, environment: mediu, autoRenewStatus: 1, renewalPrice: pret, currency: "RON" } };
    x.tx[a.t.transactionId] = a.t; return { orig, a, jws: x.semneaza(a.t) };
  };
  x.reinnoieste = (orig, zile = 365) => { const a = x.ab[orig], t = Date.now(); a.status = 1; a.t = { ...a.t, transactionId: String(++nr), purchaseDate: t, expiresDate: t + zile * 864e5, price: a.r.renewalPrice }; delete a.t.offerType; delete a.t.offerDiscountType; x.tx[a.t.transactionId] = a.t; };
  x.semneaza = (c, cap) => jws(l, c, cap);
  x.anunt = (fel, orig, o = {}) => { const a = x.ab[orig], t = o.t ?? a.t; return x.semneaza({ notificationType: fel, notificationUUID: "u", version: "2.0", data: { bundleId: PACHET, environment: a.mediu, appAppleId: 123, status: a.status, signedTransactionInfo: x.semneaza(t), signedRenewalInfo: x.semneaza(a.r), ...o.data } }); };
  /** Răspunde ca App Store Server API; null dacă cererea nu e pentru Apple. Biletul se verifică la fiecare cerere. */
  x.raspunde = (adresa, o) => {
    const m = /^https:\/\/api\.storekit(-sandbox)?\.apple\.com\/inApps\/v1\/(.+)$/.exec(adresa); if (!m) return null;
    const mediu = m[1] ? "Sandbox" : "Production", p = m[2].split("/"); x.cereri.push({ mediu, m: o.method, cale: m[2], corp: o.body && JSON.parse(o.body) }); if (x.cade) throw new Error("fără legătură");
    const [a, b, s] = o.headers.Authorization.replace("Bearer ", "").split("."), cap = JSON.parse(Buffer.from(a, "base64url")), c = JSON.parse(Buffer.from(b, "base64url")), t = Date.now() / 1000;
    if (!createVerify("SHA256").update(`${a}.${b}`).verify({ key: cheieApi.publicKey, dsaEncoding: "ieee-p1363" }, Buffer.from(s, "base64url")) || cap.alg !== "ES256" || cap.kid !== "CHEIA1" || c.iss !== "emitent-1" || c.aud !== "appstoreconnect-v1" || c.bid !== PACHET || !(c.exp > t && c.exp <= c.iat + 3600)) return new Response("Unauthenticated", { status: 401 });
    if (p[2] === "appAccountToken" && o.method === "PUT") { x.ab[p[1]].t.appAccountToken = JSON.parse(o.body).appAccountToken; return new Response(null, { status: 200 }); }
    if (p[0] === "transactions") { const y = x.tx[p[1]]; return y?.environment === mediu ? Response.json({ signedTransactionInfo: x.semneaza(y) }) : Response.json({ errorCode: 4040010 }, { status: 404 }); }
    const y = x.ab[p[1]]; if (!y || y.mediu !== mediu) return Response.json({ errorCode: 4040010 }, { status: 404 });
    return Response.json({ environment: mediu, bundleId: PACHET, data: [{ subscriptionGroupIdentifier: "1", lastTransactions: [{ originalTransactionId: "1", status: 2, signedTransactionInfo: "a.b.c", signedRenewalInfo: "a.b.c" }, { originalTransactionId: p[1], status: y.status, signedTransactionInfo: x.semneaza({ ...y.t, ...y.semnat }), signedRenewalInfo: x.semneaza({ ...y.r, ...y.semnat }) }] }] });
  };
  return x;
}
