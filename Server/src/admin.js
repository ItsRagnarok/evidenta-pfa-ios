// Administrarea ȚinCont: conturile, abonamentele și plățile. Registrul și documentele clienților nu se văd aici.
// Serverul trimite textele gata scrise și acțiunile permise, iar aplicațiile doar le arată.
import { EMAILURI, cuOra, lei, ziua } from "./emailuri.js";
import { recenzent } from "./recenzie.js";
import { cheieZi, exemplu, panou } from "./panou.js";

const ZI = 86400, PE_PAGINA = 50;
const STARI = { activ: "Abonat", proba: "În cele 24 de ore", picata: "Plată picată", gratuit: "Acces gratuit", nou: "Fără card", incheiat: "Închis" };
const PLATI = { succeeded: "plătit", failed: "refuzată de bancă", pending: "în lucru" };
const vorba = (n, unu, multe) => `${n} ${n === 1 ? unu : multe}`;

/** Starea pe înțeles: la App Store, proba are altă lungime, iar cumpărările de probă nu sunt bani. */
const stareText = (c, stare, apple) => apple && stare === "proba" ? "În proba App Store" : STARI[stare], DE_PROBA = " (probă, fără bani)";
const pretul = (c, apple) => apple && c.apple_suma || ((apple ? c.apple_plan : c.plan) === "lunar" ? 2999 : 24999);

export async function administrare(cerere, env, ruta, u, eu, x) {
  switch (ruta) {
    case "GET /admin": return lista(env, u, eu, x);
    case "GET /admin/cont": return detalii(env, await gaseste(env, u.searchParams.get("id"), x), eu, x);
    case "POST /admin/actiune": {
      const c = await x.corp(cerere), cont = await gaseste(env, c.id, x);
      // Se acceptă doar ce era voie și pe ecran.
      // Zilele gratuite se aleg liber, între limitele trimise.
      const d = await detalii(env, cont, eu, x), zile = /^gratuit-(0|[1-9]\d{0,3})$/.exec(c.cheie ?? ""), n = zile && Number(zile[1]), a = zile && d.zile && n >= d.zile.min && n <= d.zile.max ? { cheie: c.cheie } : d.actiuni.find((y) => y.cheie === c.cheie);
      if (!a) throw new x.Eroare(409, "Acțiunea nu se mai poate face. Deschide din nou contul.");
      const mesaj = await fa(env, cont, a, x);
      return { mesaj };
    }
  }
  throw new x.Eroare(404, "Adresa nu există.");
}
async function gaseste(env, id, x) {
  const c = await env.DB.prepare("SELECT * FROM conturi WHERE id = ?").bind(String(id ?? "")).first();
  if (!c) throw new x.Eroare(404, "Contul nu mai există.");
  return c;
}
async function conturiSiBani(env, x, faraId, deLa) {
  const [c, p, z] = await env.DB.batch([
    env.DB.prepare("SELECT c.id, c.email, c.creat, c.proba_pana, c.platit_pana, c.stare, c.plan, c.taxare, c.proba_luata, c.se_opreste, c.a_platit, c.abonament IS NOT NULL AS cuCard, c.apple_tx, c.apple_mediu, c.apple_stare, c.apple_plan, c.apple_pana, c.apple_taxare, c.apple_opreste, c.apple_suma, (SELECT MAX(folosita) FROM sesiuni s WHERE s.cont = c.id) AS folosit FROM conturi c WHERE c.id != ? ORDER BY c.creat DESC LIMIT 10000").bind(faraId),
    env.DB.prepare("SELECT la, suma FROM incasari WHERE la >= ?").bind(deLa), env.DB.prepare("SELECT zi, abonati, activi FROM zile ORDER BY zi DESC LIMIT 731"),
  ]);
  return [c.results.map((y) => unit(env, y, x)), p.results, z.results];
}
/** Abonamentul de acum, de oriunde e, în aceleași câmpuri. deProba: cumpărări Sandbox și conturile de recenzie, care nu intră în cifre. */
function unit(env, y, x) {
  const apple = x.sursaCont(y) === "apple", deProba = !!recenzent(env, y.email) || !!y.apple_tx && y.apple_mediu !== "Production" && !y.cuCard;
  return { ...y, acum: x.stareCont(y), apple, deProba, cuCard: y.cuCard || (y.apple_mediu === "Production" ? 1 : 0), ...(apple ? { plan: y.apple_plan, taxare: y.apple_taxare, se_opreste: y.apple_opreste, platit_pana: y.apple_pana, suma: y.apple_suma } : {}) };
}
/** Din oră în oră: câți abonați și câți oameni activi sunt azi. Din ele ies graficele pe zile. */
export async function fotografiaZilei(env, x) {
  const t = x.acum(), admin = env.ADMIN && await env.DB.prepare("SELECT id FROM conturi WHERE email = ?").bind(env.ADMIN.trim().toLowerCase()).first(), [toate] = await conturiSiBani(env, x, admin?.id ?? "", t), c = toate.filter((y) => !y.deProba);
  await env.DB.prepare("INSERT INTO zile (zi, abonati, activi) VALUES (?1, ?2, ?3) ON CONFLICT (zi) DO UPDATE SET abonati = ?2, activi = MAX(activi, ?3)").bind(cheieZi(t), c.filter((y) => y.acum === "activ").length, c.filter((y) => y.folosit > t - ZI).length).run();
}
async function lista(env, u, eu, x) {
  const t = x.acum(), cauta = (u.searchParams.get("cauta") ?? "").trim().toLowerCase(), stare = u.searchParams.get("stare") ?? "", de = Math.max(0, Number(u.searchParams.get("de")) || 0), perioada = u.searchParams.get("perioada");
  if (u.searchParams.get("exemplu") === "1") return { ...panou(exemplu(t), t, perioada, STARI), exemplu: true, filtre: [], conturi: [], total: 0 };
  const [toate, plati, zile] = await conturiSiBani(env, x, eu.id, t - 731 * ZI);
  const numara = (f) => toate.filter(f).length, gasite = toate.filter((c) => (!stare || c.acum === stare) && c.email.includes(cauta));
  return {
    ...panou({ conturi: toate.filter((c) => !c.deProba), plati, zile }, t, perioada, STARI),
    filtre: [{ cheie: "", nume: "Toate", n: toate.length }, ...Object.entries(STARI).map(([cheie, nume]) => ({ cheie, nume, n: numara((c) => c.acum === cheie) }))],
    conturi: gasite.slice(de, de + PE_PAGINA).map((c) => ({ id: c.id, email: c.email, stare: c.acum, stareText: stareText(c, c.acum, c.apple) + (c.apple && c.deProba ? DE_PROBA : ""), detaliu: `Din ${ziua(c.creat)}`, din: ziua(c.creat),
      pana: ["activ", "proba"].includes(c.acum) && c.platit_pana > t ? ziua(c.platit_pana) : c.acum === "gratuit" ? ziua(c.proba_pana) : "", suma: c.cuCard && ["activ", "proba", "picata"].includes(c.acum) ? lei(c.suma || (c.plan === "lunar" ? 2999 : 24999)).replace(" lei", "") : "" })),
    intamplari: [
      ...toate.slice(0, 8).map((c) => ({ la: c.creat, id: c.id, nume: c.email, ce: "Cont nou", fel: "b" })),
      ...[...plati].sort((a, b) => b.la - a.la).slice(0, 8).map((p) => ({ la: p.la, nume: p.suma < 0 ? "Bani întorși" : "Plată primită", ce: `${p.suma < 0 ? "−" : ""}${lei(Math.abs(p.suma))}`, fel: p.suma < 0 ? "a" : "v" })),
    ].sort((a, b) => b.la - a.la).slice(0, 8).map(({ la, ...y }) => ({ ...y, cand: cuOra(la) })),
    total: gasite.length,
  };
}
async function plati(env, c, x) {
  if (!c.client_stripe) return [];
  return (await x.stripe(env, "GET", "charges", { customer: c.client_stripe, limit: "10" })).data;
}
async function detalii(env, c, eu, x) {
  const t = x.acum(), stare = x.stareCont(c), alMeu = c.id === eu.id;
  const [s, d, e] = (await env.DB.batch([
    env.DB.prepare("SELECT COUNT(*) AS n, MAX(folosita) AS f FROM sesiuni WHERE cont = ?").bind(c.id), env.DB.prepare("SELECT COUNT(*) AS n, COALESCE(SUM(marime), 0) AS m FROM documente WHERE cont = ?").bind(c.id), env.DB.prepare("SELECT la FROM evidente WHERE cont = ?").bind(c.id),
  ])).map((r) => r.results[0]);
  let p = [], faraStripe = false; try { p = await plati(env, c, x); } catch { faraStripe = true; }
  const platite = p.filter((y) => y.paid && !y.refunded), ultima = platite[0], intors = ultima && ultima.amount - (ultima.amount_refunded ?? 0), apple = x.sursaCont(c) === "apple", suma = pretul(c, apple), plan = apple ? c.apple_plan : c.plan, taxare = apple ? c.apple_taxare : c.taxare;
  // platit: cât ține plata de acum. deschis: un abonament Stripe pe care îl putem schimba de aici; la cel din App Store nu avem voie.
  const platit = Math.max(c.platit_pana, c.apple_pana ?? 0) > t, deschis = !!c.abonament && !["canceled", "incomplete_expired", null].includes(c.stare);
  const randuri = [
    ["Stare", alMeu ? "Administrator" : stareText(c, stare, apple)], ["Cont făcut pe", ziua(c.creat)],
    ...(deschis || apple ? [["Abonament", `${lei(suma)}, ${plan === "lunar" ? "pe lună" : "pe an"}`]] : []),
    ...(apple ? [["Plătit prin", `App Store${c.apple_mediu === "Production" ? "" : DE_PROBA}`]] : []),
    ...((deschis || apple) && platit ? [[(apple ? c.apple_opreste : c.se_opreste) ? "Se închide pe" : stare === "proba" ? "Prima plată" : "Următoarea plată", cuOra(taxare)]] : []),
    ...(stare === "gratuit" ? [["Gratuit până pe", `${ziua(c.proba_pana)}`]] : []),
    ["Dispozitive conectate", String(s.n)], ["Folosit ultima oară", s.f ? ziua(s.f) : "nu e conectat"],
    ["Ultima salvare", e?.la ? ziua(e.la) : "nimic salvat"], ["Documente", d.n ? `${d.n}, ${Math.max(1, Math.round(d.m / 1e6))} MB` : "0"],
  ].map(([nume, valoare]) => ({ nume, valoare }));
  const a = [], pune = (cheie, nume, intrebare, periculos = false) => a.push({ cheie, nume, intrebare, periculos });
  if (!alMeu) {
    if (!platit) for (const [z, n] of [[7, "7 zile"], [30, "30 de zile"], [365, "un an"]]) pune(`gratuit-${z}`, `Dă acces gratuit ${n}`, `${c.email} folosește tot, fără să plătească, până pe ${ziua(t + z * ZI)}.`);
    if (!platit && c.proba_pana > t) pune("gratuit-0", "Oprește accesul gratuit", "Contul se închide acum, până când clientul plătește. Datele lui rămân.", true);
    if (deschis && c.platit_pana > t && !(apple && c.se_opreste)) c.se_opreste ? pune("reia", "Repornește abonamentul", `Pe ${cuOra(c.taxare)} se iau din nou bani de pe card.`) : pune("opreste", "Oprește reînnoirea", `Nu se mai iau bani. Clientul are acces până pe ${cuOra(c.taxare)}.`);
    if (deschis) pune("inchide", "Închide abonamentul acum", "Abonamentul se oprește pe loc, fără bani înapoi. Contul se închide, iar datele rămân.", true);
    if (ultima && intors > 0) pune("banii", `Dă înapoi ${lei(intors)}`, `Ultima plată se întoarce pe cardul clientului${deschis ? ", iar abonamentul se închide" : ""}. Nu se poate anula.`, true);
    if (s.n) pune("deconecteaza", "Deconectează toate dispozitivele", "Clientul intră din nou cu emailul sau cu Google. Nu pierde nimic din ce e salvat în cont.");
    pune("sterge", "Șterge contul", `Se șterg definitiv contul ${c.email}, registrul și documentele lui${deschis ? ", iar abonamentul se oprește" : ""}. Nu se pot recupera.${apple ? " Abonamentul din App Store nu se oprește singur: îl oprește doar clientul, de pe iPhone." : ""}`, true);
  }
  const inProba = stare === "proba" && deschis && !apple, sfarsit = inProba ? c.taxare : c.proba_pana, ramase = Math.max(0, Math.ceil((sfarsit - t) / ZI));
  const zile = alMeu || platit && !inProba ? undefined : { acum: ramase, min: inProba || !ramase ? 1 : 0, max: inProba ? 700 : 3650, text: inProba ? `Prima plată este pe ${cuOra(c.taxare)}. Ce scrii aici se numără de acum, iar banii se iau după aceea.` : ramase ? `Acum e gratuit până pe ${cuOra(c.proba_pana)}. Ce scrii aici se numără de acum: poți da mai mult sau mai puțin, iar 0 închide contul.` : "Contul nu are acces gratuit. Ce scrii aici se numără de acum." };
  return { ...(zile ? { zile } : {}), ...(alMeu ? {} : { vedere: x.vedere(env, c, 0) }), id: c.id, email: c.email, stare, stareText: alMeu ? "Administrator" : stareText(c, stare, apple), randuri, actiuni: a,
    plati: p.map((y) => ({ nume: ziua(y.created), valoare: lei(y.amount), detaliu: y.refunded ? "întoarsă clientului" : y.amount_refunded ? `întors ${lei(y.amount_refunded)}` : PLATI[y.status] ?? y.status })), ...(faraStripe ? { nota: "Stripe nu răspunde acum, deci plățile nu se văd." } : apple ? { nota: "Plățile din App Store, oprirea și banii înapoi se fac doar la Apple." } : {}) };
}
async function fa(env, c, a, x) {
  const t = x.acum(), abonament = c.abonament && `subscriptions/${encodeURIComponent(c.abonament)}`;
  if (a.cheie.startsWith("gratuit-")) {
    const z = Number(a.cheie.slice(8));
    if (c.platit_pana > t) { await x.stripe(env, "POST", abonament, { trial_end: String(t + z * ZI), proration_behavior: "none" }); await x.actualizeazaAbonament(env, c.abonament); return `Prima plată se mută pe ${cuOra(t + z * ZI)}.`; }
    await env.DB.prepare("UPDATE conturi SET proba_pana = ? WHERE id = ?").bind(z ? t + z * ZI : t, c.id).run();
    return z ? `Acces gratuit până pe ${ziua(t + z * ZI)}.` : "Accesul gratuit este oprit.";
  }
  switch (a.cheie) {
    case "opreste": case "reia":
      await x.stripe(env, "POST", abonament, { cancel_at_period_end: String(a.cheie === "opreste") }); await x.actualizeazaAbonament(env, c.abonament);
      return a.cheie === "opreste" ? "Abonamentul nu se mai reînnoiește." : "Abonamentul merge mai departe.";
    case "inchide": await x.stripe(env, "DELETE", abonament); await x.actualizeazaAbonament(env, c.abonament); return "Abonamentul este închis.";
    case "banii": {
      const p = (await plati(env, c, x)).find((y) => y.paid && !y.refunded), intors = p.amount - (p.amount_refunded ?? 0);
      await x.stripe(env, "POST", "refunds", { charge: p.id });
      await x.tineIncasarea(env, `retur:${p.id}`, -intors);
      if (c.abonament && c.stare !== "canceled") { await x.stripe(env, "DELETE", abonament); await x.actualizeazaAbonament(env, c.abonament); }
      await x.anunta(env, c.email, `banii:${p.id}`, EMAILURI.retragere(intors, true));
      return `${lei(intors)} se întorc pe cardul clientului.`;
    }
    case "deconecteaza": { const n = (await env.DB.prepare("DELETE FROM sesiuni WHERE cont = ?").bind(c.id).run()).meta.changes; return `Am deconectat ${vorba(n, "dispozitiv", "dispozitive")}.`; }
    case "sterge": await x.stergeCont(env, c); return "Contul este șters.";
  }
}
