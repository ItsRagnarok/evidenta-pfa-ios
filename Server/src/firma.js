// Datele unei activități după CUI, din serviciul public ANAF: https://static.anaf.ro/static/10/Anaf/Informatii_R/Servicii_web/doc_WS_V9.txt
const fara = (s) => [...String(s ?? "")].map((c) => c.normalize("NFD")[0]).join("").toUpperCase();
const curat = (s) => String(s ?? "").replace(/ş/g, "ș").replace(/ţ/g, "ț").replace(/Ş/g, "Ș").replace(/Ţ/g, "Ț").replace(/\s+/g, " ").trim();

/** Cifra de control a unui CUI. */
export function cuiValid(c) {
  if (!/^\d{2,10}$/.test(c)) return false;
  const s = [...c.slice(0, -1).padStart(9, "0")].reduce((t, x, i) => t + Number(x) * [7, 5, 3, 2, 1, 7, 5, 3, 2][i], 0);
  return s * 10 % 11 % 10 === Number(c.at(-1));
}
/** La PFA, II, IF și cabinete ANAF nu completează forma juridică, dar o scrie în denumire. */
export function formaDin(denumire, regCom = "") {
  const n = ` ${fara(denumire).replace(/[^A-Z0-9.]+/g, " ")} `, are = (r) => r.test(n);
  if (are(/ INTREPRINDERE INDIVIDUALA | I\.?I\.? $/)) return "ii";
  if (are(/ (INTREPRINDERE|ASOCIATIE) FAMILIALA | I\.?F\.? $/)) return "if";
  if (are(/ PERSOANA FIZICA AUTORIZATA | P\.?F\.?A\.? /)) return "pfa";
  const liber = are(/ (CABINET\w*|BIROU\w*|AVOCAT\w*|NOTAR\w*|MEDIC\w*|PSIHOLOG\w*|EXPERT\w*|EXECUTOR\w*|ARHITECT\w*|VETERINAR\w*|STOMATOLOG\w*|CONSILIER\w*|TRADUC\w*|EVALUATOR\w*|FARMACI\w*|KINETO\w*) /);
  if (liber && are(/ (ASOCIATE|ASOCIATI|ASOCIATE\w*|ASOCIERE) | SOCIETATE\w* (PROFESIONALA|CIVILA) /)) return "asociate";
  if (liber) return "cabinet";
  return /^F/.test(regCom) ? "pfa" : null;
}
/** „POPESCU ION PERSOANA FIZICA AUTORIZATA” devine „Popescu Ion PFA”. Denumirea oficială rămâne separat. */
export function numeFrumos(denumire) {
  const d = curat(denumire), f = fara(d);
  let n = d;
  for (const [r, cu] of [[/\bPERSOANA FIZICA AUTORIZATA\b/, "PFA"], [/\bINTREPRINDERE INDIVIDUALA\b/, "II"], [/\bINTREPRINDERE FAMILIALA\b/, "IF"]]) { const m = r.exec(f); if (m) { n = `${d.slice(0, m.index)} ${d.slice(m.index + m[0].length)}`.replace(/\s+/g, " ").replace(/^[\s,-]+|[\s,-]+$/g, "") + ` ${cu}`; break; } }
  return n.split(" ").map((c) => /^(PFA|II|IF|P\.F\.A\.|I\.I\.|I\.F\.)$/i.test(c) ? c : c.toLowerCase().replace(/(^|[-."„(])(\p{L})/gu, (_, a, b) => a + b.toUpperCase())).join(" ");
}
export const JUDETE = { AB: "Alba", AR: "Arad", AG: "Argeș", BC: "Bacău", BH: "Bihor", BN: "Bistrița-Năsăud", BT: "Botoșani", BV: "Brașov", BR: "Brăila", B: "București", BZ: "Buzău", CS: "Caraș-Severin", CL: "Călărași", CJ: "Cluj", CT: "Constanța", CV: "Covasna", DB: "Dâmbovița", DJ: "Dolj", GL: "Galați", GR: "Giurgiu", GJ: "Gorj", HR: "Harghita", HD: "Hunedoara", IL: "Ialomița", IS: "Iași", IF: "Ilfov", MM: "Maramureș", MH: "Mehedinți", MS: "Mureș", NT: "Neamț", OT: "Olt", PH: "Prahova", SM: "Satu Mare", SJ: "Sălaj", SB: "Sibiu", SV: "Suceava", TR: "Teleorman", TM: "Timiș", TL: "Tulcea", VS: "Vaslui", VL: "Vâlcea", VN: "Vrancea" };
/** Codul județului dintr-un nume scris oricum; "" dacă nu se recunoaște. */
export function codJudet(j) { const n = fara(j).replace(/^(JUDETUL|JUDET|JUD\.?|MUNICIPIUL|MUN\.?)\s+/, "").trim(), s = (y) => fara(y).replace(/[^A-Z]/g, "").replace("DIMBOVITA", "DAMBOVITA").replace("VILCEA", "VALCEA"); return JUDETE[n] ? n : Object.keys(JUDETE).find((k) => s(JUDETE[k]) === s(n)) ?? (/BUCURESTI|SECTOR/.test(n) ? "B" : ""); }
const titlu = (s) => curat(s).toLowerCase().replace(/(^|[-\s."„(])(\p{L})/gu, (_, a, b) => a + b.toUpperCase());
/** Adresa pe bucăți, cum o cere e-Factura. La București localitatea e sectorul. */
export function adresaDin(x) {
  const a = x.adresa_domiciliu_fiscal ?? {}, s = x.adresa_sediu_social ?? {}, ia = (k) => curat(a[`d${k}`]) || curat(s[`s${k}`]), judet = codJudet(ia("cod_JudetAuto")) || codJudet(ia("denumire_Judet")), loc = ia("denumire_Localitate"), nr = ia("numar_Strada"), det = ia("detalii_Adresa");
  const oras = judet === "B" ? (/sector\w*\s*(\d)/i.exec(`${loc} ${det}`) ?? [])[1]?.replace(/^/, "Sector ") ?? "București" : titlu(loc.replace(/\s*(Mun\.|Orş\.|Oraş|Oraș|Com\.|Sat)\s*/g, " ").trim());
  return { judet, oras, adresa: [ia("denumire_Strada") && titlu(ia("denumire_Strada")), nr && `nr. ${nr}`, det].filter(Boolean).join(", ") || curat(x.date_generale.adresa) };
}
/** Orice firmă sau persoană cu CUI, ca să fie client pe factură. */
export const clientDin = (x) => { const g = x.date_generale, tva = !!x.inregistrare_scop_Tva?.scpTVA; return { nume: curat(g.denumire), cui: `${tva ? "RO" : ""}${g.cui}`, regCom: curat(g.nrRegCom), ...adresaDin(x), tara: "RO", ...(x.stare_inactiv?.statusInactivi ? { atentie: "ANAF îl arată ca inactiv fiscal." } : {}) }; };

/** Răspunsul ANAF, adus la ce îi trebuie aplicației. */
export function dinAnaf(x) {
  const g = x.date_generale, regCom = curat(g.nrRegCom), forma = formaDin(g.denumire, regCom), org = fara(`${g.forma_organizare} ${g.forma_juridica}`);
  const firma = /SOCIETATE|PERSOANA JURIDICA|REGIE|COMPANIE|COOPERATI/.test(org) || /^[JC]/.test(regCom), alta = !firma && !forma && /ASOCIATI|FUNDATI|PERS\. ?JUR|SINDICAT|CULT|INSTITUT/.test(`${org} ${fara(g.denumire)}`);
  const mesaj = firma ? "Acest CUI este al unei firme. ȚinCont este pentru PFA, II, IF și cabinete, nu pentru SRL." : alta ? "Acest CUI este al unei asociații sau instituții. ȚinCont este pentru PFA, II, IF și cabinete."
    : x.stare_inactiv?.dataRadiere ? "ANAF spune că activitatea este radiată." : x.inregistrare_scop_Tva?.scpTVA ? "ANAF spune că ești plătitor de TVA. ȚinCont merge deocamdată doar pentru neplătitori de TVA." : null;
  const atentie = !mesaj && x.stare_inactiv?.statusInactivi ? "ANAF te arată ca inactiv fiscal. Verifică în SPV ce trebuie depus." : null, caen = curat(g.cod_CAEN);
  return { cui: String(g.cui), denumire: curat(g.denumire), nume: numeFrumos(g.denumire), forma, regCom, adresa: curat(g.adresa).slice(0, 300), caen: /^\d{3,4}$/.test(caen) && Number(caen) ? caen : "", deLa: /^\d{4}-\d\d-\d\d$/.test(g.data_inregistrare ?? "") ? g.data_inregistrare : "", potrivit: !mesaj, ...(mesaj ?? atentie ? { mesaj: mesaj ?? atentie } : {}) };
}
const COMUNE = /^(PFA|PERSOANA|FIZICA|AUTORIZATA|INTREPRINDERE|INTREPRINDEREA|INDIVIDUALA|FAMILIALA|CABINET|CABINETUL|INDIVIDUAL|MEDICAL|AVOCAT|AVOCATURA|BIROU|SRL|DE)$/;
/** Numele scris pe factură și cel de la ANAF au măcar un cuvânt propriu comun? Fără cuvinte proprii nu avem ce compara. */
export const seamana = (a, b) => { const c = (x) => fara(x).split(/[^A-Z0-9]+/).filter((y) => y.length > 2 && !COMUNE.test(y)), x = c(a), y = c(b); return !x.length || !y.length || x.some((z) => y.includes(z)); };
export const cautaFirma = async (cui, azi, Eroare) => dinAnaf(await intreabaAnaf(cui, azi, Eroare));
export async function intreabaAnaf(cui, azi, Eroare) {
  const c = String(cui ?? "").toUpperCase().replace(/^\s*RO/, "").replace(/\D/g, "");
  if (!cuiValid(c)) throw new Eroare(400, "CUI-ul nu este corect. Verifică cifrele.");
  let r; try { r = await fetch("https://webservicesp.anaf.ro/api/PlatitorTvaRest/v9/tva", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify([{ cui: Number(c), data: azi }]), signal: AbortSignal.timeout(12_000) }); r = r.ok || r.status === 404 ? await r.json() : null; } catch { r = null; }
  if (!r) throw new Eroare(502, "ANAF nu răspunde acum. Încearcă din nou sau completează singur.");
  const x = r.found?.find((y) => String(y.date_generale?.cui) === String(Number(c)));
  if (!x) throw new Eroare(404, "ANAF nu are acest CUI. Verifică cifrele sau completează singur.");
  return x;
}
