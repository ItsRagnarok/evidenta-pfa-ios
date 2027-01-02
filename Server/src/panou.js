// Panoul administratorului: cifrele și graficele, din conturi, încasări și fotografia zilnică. Doar numere, fără datele clienților.
import { lei } from "./emailuri.js";

const ZI = 86400, LUNI = ["ian.", "feb.", "mar.", "apr.", "mai", "iun.", "iul.", "aug.", "sept.", "oct.", "nov.", "dec."];
const zona = new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Bucharest", year: "numeric", month: "2-digit", day: "2-digit" });
/** Ziua din România, ca „2026-12-30”. */
export const cheieZi = (t) => zona.format(new Date(t * 1000));
const numeZi = (z) => `${Number(z.slice(8))} ${LUNI[Number(z.slice(5, 7)) - 1]}`;
const numeLuna = (l) => `${LUNI[Number(l.slice(5, 7)) - 1]} ${l.slice(0, 4)}`;
const zileInapoi = (azi, n) => { const d = Date.parse(azi + "T12:00:00Z"); return Array.from({ length: n }, (_, i) => new Date(d - (n - 1 - i) * ZI * 1000).toISOString().slice(0, 10)); };
const luniInapoi = (azi, n) => { const a = Number(azi.slice(0, 4)), l = Number(azi.slice(5, 7)) - 1; return Array.from({ length: n }, (_, i) => { const x = a * 12 + l - (n - 1 - i); return `${Math.floor(x / 12)}-${String(x % 12 + 1).padStart(2, "0")}`; }); };
const PERIOADE = { 7: "7 zile", 30: "30 de zile", 365: "12 luni" };
const om = (n) => n === 1 ? "client" : n % 100 > 0 && n % 100 < 20 || n === 0 ? "clienți" : "de clienți";

/** Prețul din App Store vine de la Apple, cu abonamentul. La Stripe e cel din aplicație. */
const pret = (c) => c.suma || (c.plan === "lunar" ? 2999 : 24999);
/** conturi: {creat, acum, plan, suma, se_opreste, taxare, cuCard, a_platit, folosit}; plati: {la, suma}; zile: {zi, abonati, activi}. */
export function panou({ conturi, plati, zile }, t, perioada, stari) {
  const p = PERIOADE[perioada] ? Number(perioada) : 30, azi = cheieZi(t), peLuni = p === 365;
  const chei = peLuni ? luniInapoi(azi, 12) : zileInapoi(azi, p), nume = peLuni ? numeLuna : numeZi, grupa = (la) => { const z = cheieZi(la); return peLuni ? z.slice(0, 7) : z; };
  // Perioada dinainte, la fel de lungă, pentru comparație.
  const vechi = new Set(peLuni ? luniInapoi(azi, 24).slice(0, 12) : zileInapoi(azi, 2 * p).slice(0, p)), aduna = (l, f) => { const m = new Map(chei.map((k) => [k, 0])); let inainte = 0; for (const x of l) { const k = grupa(x.la); if (m.has(k)) m.set(k, m.get(k) + f(x)); else if (vechi.has(k)) inainte += f(x); } return [m, inainte]; };
  const fata = (acum, inainte, scrie) => { const d = acum - inainte; return inainte || acum ? `${d === 0 ? "La fel ca" : `${d > 0 ? "+" : "−"}${scrie(Math.abs(d))} față de`} ${p === 365 ? "anul dinainte" : `cele ${PERIOADE[p]} dinainte`}` : `În ultimele ${PERIOADE[p]}`; };
  const coloane = (cheie, titlu, m, scrie, extra) => ({ cheie, tip: "coloane", titlu, puncte: [...m].map(([k, v]) => ({ nume: nume(k), valoare: v, text: scrie(v) })), ...extra });
  const total = (m) => [...m.values()].reduce((a, b) => a + b, 0);

  const [bani, baniVechi] = aduna(plati, (x) => x.suma), [noi, noiVechi] = aduna(conturi.map((c) => ({ la: c.creat })), () => 1);
  // Nivelurile zilnice: pe luni rămâne ultima zi din lună, iar azi vine din starea de acum.
  const abonati = conturi.filter((c) => c.acum === "activ"), activi = (n) => conturi.filter((c) => c.folosit > t - n * ZI).length;
  const nivel = (camp, acum) => { const m = new Map(chei.map((k) => [k, 0])); for (const z of [...zile].sort((a, b) => a.zi < b.zi ? -1 : 1)) { const k = peLuni ? z.zi.slice(0, 7) : z.zi; if (m.has(k)) m.set(k, z[camp]); } m.set(chei.at(-1), acum); return m; };
  const mAbonati = nivel("abonati", abonati.length), mActivi = nivel("activi", activi(1));
  const platesc = abonati.filter((c) => !c.se_opreste), lunar = platesc.filter((c) => c.plan === "lunar").length, anual = platesc.length - lunar;
  const urmeaza = conturi.filter((c) => ["activ", "proba"].includes(c.acum) && !c.se_opreste && c.taxare > t && c.taxare <= t + 7 * ZI), picate = conturi.filter((c) => c.acum === "picata").length;
  const n = conturi.length, card = conturi.filter((c) => c.cuCard).length, platit = conturi.filter((c) => c.a_platit).length, la100 = (x) => n ? `${x}, adică ${Math.round(x * 100 / n)}%` : "0", numar = (v) => String(v);
  return {
    perioade: Object.entries(PERIOADE).map(([cheie, nume]) => ({ cheie, nume })), perioada: String(p),
    cifre: [
      { nume: "Venit pe lună", valoare: lei(Math.round(platesc.reduce((s, c) => s + (c.plan === "lunar" ? pret(c) : pret(c) / 12), 0))), detaliu: `${lunar} pe lună, ${anual} pe an. Înainte de comisioane și taxe.` },
      { nume: "Abonați", valoare: numar(abonati.length), detaliu: `din ${n} ${om(n)}` },
      { nume: "De încasat în 7 zile", valoare: lei(urmeaza.reduce((s, c) => s + pret(c), 0)), detaliu: urmeaza.length === 1 ? "o plată" : `${urmeaza.length} plăți` },
      { nume: "Plăți picate", valoare: numar(picate), detaliu: picate ? "Contul lor e închis" : "Totul e în regulă" },
    ],
    grafice: [
      coloane("incasari", "Încasări", bani, lei, { total: lei(total(bani)), detaliu: fata(total(bani), baniVechi, lei), gol: "Prima încasare apare aici." }),
      coloane("noi", "Clienți noi", noi, (v) => `${v} ${om(v)}`, { total: numar(total(noi)), detaliu: fata(total(noi), noiVechi, numar), gol: "Clienții noi apar aici, zi de zi." }),
      coloane("abonati", "Abonați", mAbonati, (v) => `${v} ${om(v)}`, { total: numar(abonati.length), detaliu: "Câți plătesc acum", gol: "Primul abonat apare aici." }),
      coloane("activi", "Folosesc aplicația", mActivi, (v) => `${v} ${om(v)}`, { total: numar(activi(1)), detaliu: `Azi. În ultimele 7 zile, ${activi(7)}.`, gol: "Aici vezi câți intră în fiecare zi." }),
      { cheie: "drum", tip: "bare", titlu: "De la cont la plată", total: n ? `${Math.round(platit * 100 / n)}%` : "0%", detaliu: "Câți dintre cei cu cont au plătit", puncte: [["Au făcut cont", n], ["Au pus cardul", card], ["Au plătit", platit]].map(([nume, v]) => ({ nume, valoare: v, text: la100(v) })), gol: "Se umple de la primul client." },
      { cheie: "stari", tip: "bare", titlu: "Unde sunt clienții", total: numar(n), detaliu: "Toate conturile, după stare", puncte: Object.entries(stari).map(([k, nume]) => { const v = conturi.filter((c) => c.acum === k).length; return { nume, valoare: v, text: numar(v) }; }), gol: "Se umple de la primul client." },
    ].map((g) => g.puncte.some((x) => x.valoare > 0) ? { ...g, gol: undefined } : g),
  };
}

/** Un an inventat, mereu același, ca panoul să se poată vedea plin înainte de primii clienți. */
export function exemplu(t) {
  let s = 7; const r = () => (s = s * 16807 % 2147483647) / 2147483647, conturi = [], plati = [];
  for (let z = 364; z >= 0; z--) {
    const la = t - z * ZI, cati = Math.floor(r() * (1 + (364 - z) / 90) + (364 - z) / 500);
    for (let i = 0; i < cati; i++) {
      const plan = r() < .62 ? "lunar" : "anual", cuCard = r() < .74, bun = cuCard && z > 0 && r() < .8, plecat = bun && plan === "lunar" && r() < .3, luni = plecat ? 1 + Math.floor(r() * 4) : 99;
      const c = { creat: la - Math.floor(r() * 3e4), plan, cuCard, a_platit: bun, se_opreste: 0, taxare: 0, folosit: t - Math.floor(r() * r() * 12 * ZI), acum: "incheiat" };
      if (bun) {
        const pas = plan === "lunar" ? 30 : 365; let k = 0; for (; k < luni && la + ZI + k * pas * ZI <= t; k++) plati.push({ la: la + ZI + k * pas * ZI, suma: plan === "lunar" ? 2999 : 24999 });
        c.taxare = la + ZI + k * pas * ZI; c.acum = k < luni ? "activ" : "incheiat"; c.pana = c.taxare;
      } else if (cuCard && z === 0) { c.acum = "proba"; c.taxare = t + 20 * 3600; } else if (cuCard) c.acum = r() < .25 && z < 40 ? "picata" : "incheiat"; else c.acum = "nou";
      conturi.push(c);
    }
  }
  const zile = Array.from({ length: 365 }, (_, i) => { const la = t - (364 - i) * ZI, a = conturi.filter((c) => c.a_platit && c.creat + ZI <= la && c.pana > la).length; return { zi: cheieZi(la), abonati: a, activi: Math.round(a * (.45 + r() * .25)) }; });
  return { conturi, plati, zile };
}
