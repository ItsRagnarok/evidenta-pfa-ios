// Scrie paginile site-ului ȚinCont ca fișiere: FIRMA="…" VERSIUNE=11 node pagini.js <folder>. Datele firmei nu stau în repo.
import { writeFileSync } from "node:fs";
const LOGO = `<svg viewBox="0 0 1024 1024" role="img" aria-label="ȚinCont"><path d="M272 190H752Q792 190 792 230V366H608V684L560 634L512 684L464 634L416 684V366H232V230Q232 190 272 190Z" fill="#fff"/><path d="M452 746H588L540 866H436Z" fill="#ff9447"/></svg>`;
const STIL = `*{box-sizing:border-box;margin:0}:root{--c:#2337e0;--p:#ff9447;--l:#dfe4ff;--n:#11132b}
body{font:18px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:var(--n);background:#fbfbff}a{color:inherit}
.m{max-width:1080px;margin:auto;padding:0 24px}header{background:var(--c);color:#fff}
.b{display:flex;align-items:center;gap:12px;padding:20px 0;font-weight:800;font-size:22px;letter-spacing:-.02em;text-decoration:none}.b svg{width:44px;height:44px}
.e{display:grid;grid-template-columns:1.25fr 1fr;gap:56px;align-items:end;padding-top:40px}
h1{font-size:clamp(42px,7vw,76px);line-height:1.02;letter-spacing:-.045em;font-weight:800;text-wrap:balance}.e p{font-size:21px;max-width:32ch;margin:22px 0 30px}
.k{display:inline-block;background:#fff;color:var(--n);font-weight:700;padding:16px 26px;border-radius:16px;text-decoration:none}.k{margin:0 8px 10px 0}.n{display:flex;align-items:center;justify-content:space-between}.n>a:last-child{font-weight:650;padding:12px 0}.e small{display:block;margin:14px 0 52px;opacity:.9}
.t{border-radius:34px 34px 0 0;overflow:hidden;border:9px solid var(--n);border-bottom:0;font-weight:500}.t div{padding:16px 20px}.t b{display:block;font-weight:800;letter-spacing:-.04em;line-height:1.1}.t b i{font-style:normal;font-size:.45em;letter-spacing:0}
.t .u{background:#2c40ea;padding-top:90px}.t .u b{font-size:58px}.t .d{background:var(--p);color:var(--n)}.t .d b{font-size:40px}.t .h{background:var(--l);color:var(--n)}.t .h b{font-size:28px}
h2{font-size:clamp(30px,4.4vw,46px);line-height:1.08;letter-spacing:-.035em;margin:84px 0 28px;text-wrap:balance}
.f{display:grid;grid-template-columns:1fr 1fr;gap:26px 56px}.f h3,.f p{max-width:44ch}h3{font-size:21px;letter-spacing:-.01em;margin-bottom:4px}
.r{display:grid;grid-template-columns:1fr 1fr;border-radius:28px;overflow:hidden}.r div{padding:30px}.r b{display:block;font-size:46px;font-weight:800;letter-spacing:-.04em;line-height:1.15}.r div:first-child{background:var(--l)}.r div:last-child{background:var(--p)}
footer{margin-top:90px;padding:34px 0 50px;border-top:1px solid #d9dcef;font-size:15px}footer .m>a{margin-right:20px}footer p{margin-top:14px;color:#50536b;max-width:75ch}
.x{max-width:720px;padding-top:44px}.x h1{font-size:44px}.x h2{font-size:24px;margin:36px 0 8px;letter-spacing:-.02em}.x p,.x li{margin:10px 0}.x ul{padding-left:22px}
a:focus-visible{outline:3px solid var(--p);outline-offset:3px}@media(max-width:760px){.e,.f{grid-template-columns:1fr}
/* Pe telefon: bara de sus rămâne la vedere, butoanele sunt mari, iar textul e mai strâns. */
body{font-size:17px;line-height:1.5}.m{padding:0 20px}.b{font-size:20px;gap:8px;padding:12px 0}.b svg{width:40px;height:40px;margin-left:-6px}
.n{position:fixed;z-index:1;top:0;left:0;right:0;background:var(--c);padding:0 20px}.n>a:last-child{background:#fff;color:var(--n);text-decoration:none;font-size:16px;line-height:44px;padding:0 18px;border-radius:14px}
.e{gap:0;padding-top:84px}h1,.x h1{font-size:clamp(34px,11.2vw,46px)}.e p{font-size:19px;line-height:1.45;margin:14px 0 22px}.k{display:block;text-align:center;margin:0}.e small{font-size:15px;margin:14px 0 30px}
.t{border-width:8px}.t div{padding:12px 18px}.t .u{padding-top:34px}.t .u b{font-size:clamp(42px,14vw,56px)}.t .d b{font-size:36px}.t .h b{font-size:26px}
h2{font-size:29px;margin:52px 0 14px}.f{gap:0}.f div{padding:16px 0;border-top:1px solid #d9dcef}.f div:first-child{border:0;padding-top:4px}h3{font-size:19px;line-height:1.3}
.r{border-radius:22px}.r div{padding:18px 16px;font-size:15px}.r b{font-size:clamp(23px,7.4vw,32px);line-height:1.35}
footer{margin-top:52px;padding:14px 0 44px}footer .m>a{display:flex;align-items:center;min-height:46px;margin:0}.x{padding-top:28px}.x h2{font-size:22px;margin:28px 0 6px}}`;

const curat = (s) => String(s ?? "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const firma = (env) => curat(env.FIRMA).replace(/[\w.+-]+@[\w-]+\.[\w.-]*\w/g, (e) => `<a href="mailto:${e}">${e}</a>`);
const subsol = (env) => `<footer><div class="m"><a href="/termeni">Termeni</a><a href="/confidentialitate">Confidențialitate</a><a href="https://anpc.ro/ce-este-sal/">ANPC, soluționarea litigiilor</a><p>${firma(env)}</p><p>ȚinCont este un instrument de evidență. Sumele sunt estimări și le verifici înainte să depui declarațiile.</p></div></footer>`;
const pagina = (env, titlu, descriere, corp) => `<!doctype html><html lang="ro"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${titlu}</title><meta name="description" content="${descriere}"><meta name="color-scheme" content="only light"><meta name="theme-color" content="#2337e0"><link rel="icon" href="/logo.svg"><style>${STIL}</style></head><body>${corp}${subsol(env)}</body></html>`;
const sus = `<a class="b" href="/">${LOGO}ȚinCont</a>`;
const text = (env, titlu, corp) => pagina(env, `${titlu}, ȚinCont`, `${titlu} pentru aplicația ȚinCont.`, `<header><div class="m">${sus}</div></header><main class="m x"><h1>${titlu}</h1>${corp}</main>`);

const acasa = (env) => pagina(env, "ȚinCont: îți ții singur evidența activității", "Pentru PFA, II, IF și cabinete: registru, taxe și termene, explicate pas cu pas. În browser și pe telefon.", `<header><div class="m"><div class="n">${sus}<a href="/app/">Intră în cont</a></div><div class="e"><div><h1>Îți ții singur evidența</h1><p>ȚinCont îți spune ce ai de făcut, când, unde și cu ce sume.</p><a class="k" href="/descarca">Descarcă pentru Android</a><small>Același cont și aceleași date peste tot. Primele 24 de ore plătești 0 lei.</small></div>
<div class="t" role="img" aria-label="Exemplu din aplicație: 75.330 lei îți rămân, 44.670 lei pui deoparte pentru taxe, 30.000 lei cheltuieli"><div class="u"><b>75.330<i>,00 lei</i></b>îți rămân după taxe</div><div class="d"><b>44.670<i>,00 lei</i></b>pui deoparte pentru taxe</div><div class="h"><b>30.000<i>,00 lei</i></b>cheltuieli deductibile</div></div></div></div></header>
<main class="m"><h2>Știi mereu cât e al tău și cât e al statului</h2><div class="f">
<div><h3>Taxele, la zi</h3><p>CAS, CASS și impozitul se recalculează la fiecare încasare și plată. Vezi și din ce ies.</p></div>
<div><h3>Termene explicate</h3><p>Declarația unică, D301, D390, inventarul: primești pașii, sumele și locul unde depui.</p></div>
<div><h3>Bonul se citește singur</h3><p>Îl fotografiezi sau alegi PDF-ul. Aplicația completează suma, data și furnizorul, iar tu confirmi.</p></div>
<div><h3>Facturi făcute direct aici</h3><p>Cinci modele, cu sigla, culoarea și seriile tale. Scrii CUI-ul clientului și datele vin de la ANAF. Proforme, chitanțe, storno și stoc, dacă vrei.</p></div>
<div><h3>Facturile se leagă singure de bancă</h3><p>Vezi cine nu ți-a plătit, iar când vine extrasul, aplicația găsește factura. Merge și cu facturile din Oblio.</p></div>
<div><h3>Registrele obligatorii</h3><p>Registrul de încasări și plăți, inventarul și evidența fiscală ies în PDF, gata de semnat.</p></div>
<div><h3>Datele rămân ale tale</h3><p>Fiecare client are contul lui, criptat separat. Lucrezi pe laptop, continui pe telefon.</p></div></div>
<h2>Un singur abonament, cu tot inclus</h2><div class="r"><div>Pe lună<b>29,99 lei</b>Îl oprești oricând.</div><div>Pe an<b>249,99 lei</b>Adică 20,83 lei pe lună.</div></div>
<h2>Pentru cine este</h2><div class="f">
<div><h3>PFA, II și IF</h3><p>Persoane fizice autorizate, întreprinderi individuale și familiale, în sistem real sau la normă de venit.</p></div>
<div><h3>Profesii liberale</h3><p>Cabinete individuale și cabinete asociate: medici, avocați, psihologi, arhitecți, notari și alte profesii reglementate.</p></div></div>
<p style="max-width:66ch;margin-top:26px">Sunt formele care țin contabilitate în partidă simplă, pe care legea te lasă să o faci singur. Acum aplicația merge pentru neplătitori de TVA, fără angajați. Un SRL are nevoie prin lege de cineva calificat în contabilitate, deci ȚinCont nu e pentru SRL. Declarațiile le depui tu, iar aplicația îți arată exact cum.</p></main>`);

const termeni = (env) => text(env, "Termeni și condiții", `<p>Actualizați la 31 decembrie 2026.</p><h2>Cine oferă serviciul</h2><p>${firma(env)}</p>
<h2>Ce este ȚinCont</h2><p>O aplicație, în browser și pe telefon, cu care îți ții singur evidența în partidă simplă: PFA, II, IF și cabinete ale profesiilor liberale. Nu e pentru SRL sau alte societăți. Calculează taxele estimativ, amintește termenele, pregătește registrele și face facturile tale. Nu depune declarații, nu trimite singură facturile la ANAF și nu înlocuiește verificarea ta. Tu răspunzi de datele introduse și de ce depui la ANAF.</p>
<h2>Contul</h2><p>Intri cu contul Google sau cu un cod primit pe email. Contul e doar al tău. Intri de pe orice telefon sau calculator și îți găsești datele.</p>
<h2>Perioada gratuită</h2><p>La primul cont primești 24 de ore gratuite, cu tot inclus. Le pornești după ce alegi abonamentul și pui cardul. În ziua aceea plătești 0 lei. Vezi dinainte ora la care se ia prima plată și suma, iar noi îți trimitem și un email. Dacă oprești din aplicație, la Abonament, înainte de ora aceea, nu se ia niciun ban.</p>
<h2>Prețul și reînnoirea</h2><p>29,99 lei pe lună sau 249,99 lei pe an, prin Stripe. Abonamentul se reînnoiește singur până îl oprești. Îl oprești din aplicație, la Setări, Abonament, Gestionează abonamentul. Rămâne activ până la sfârșitul perioadei plătite. Dacă prima plată nu trece, contul se închide până plătești. La reînnoiri, mai încercăm 3 zile înainte să se închidă. Dacă schimbăm prețul, te anunțăm cu cel puțin 30 de zile înainte și poți renunța.</p>
<h2>Retragerea în 14 zile</h2><p>În primele 14 zile de la prima plată te poți retrage fără motiv, din aplicație, la Setări, Abonament, Retrage-te din contract, sau printr-un email. Primești toți banii înapoi pe cardul cu care ai plătit.</p>
<h2>După ce se termină accesul</h2><p>Contul se închide, dar datele rămân păstrate. Le poți descărca și le poți șterge oricând, împreună cu contul, chiar dacă nu plătești. Contul se redeschide imediat după plată, cu tot ce aveai în el.</p>
<h2>Greșeli și întreruperi</h2><p>Lucrăm ca aplicația să fie corectă și disponibilă, dar regulile fiscale se schimbă și serviciile altora se pot opri. Verifică sumele înainte să depui. Dacă găsești o greșeală, scrie-ne și o reparăm. Nimic de aici nu îți limitează drepturile pe care ți le dă legea ca și consumator.</p>
<h2>Legea și reclamațiile</h2><p>Se aplică legea română. Scrie-ne întâi nouă. Dacă nu rezolvăm, te poți adresa <a href="https://anpc.ro/ce-este-sal/">ANPC</a>.</p>`);

const confidentialitate = (env) => text(env, "Confidențialitate", `<p>Actualizată la 31 decembrie 2026.</p><p><b>Pe scurt: datele sunt ale tale. Stau criptate în contul tău și, dacă folosești aplicația de telefon, pe telefonul tău, separat de al oricui altcuiva. Nu le vindem și nu le folosim pentru reclame.</b></p><h2>Cine răspunde de date</h2><p>${firma(env)}</p>
<h2>Ce păstrăm în cont</h2><ul><li>adresa de email și, dacă intri cu Google, codul contului tău Google, ca să te recunoaștem;</li><li>registrul, profilul și setările, criptate cu o cheie diferită pentru fiecare cont, plus câte o copie pe zi, ultimele 60 de zile;</li><li>documentele atașate, criptate la fel;</li><li>dacă facturezi de aici: facturile, chitanțele, clienții, produsele, stocul și sigla, criptate la fel. Seria, numărul și data facturii stau necriptate, ca numerele să nu se repete;</li><li>starea abonamentului și dispozitivele de pe care ai intrat.</li></ul>
<p>Le păstrăm ca să îți putem oferi serviciul pe care l-ai cerut. Datele stau la Cloudflare, cu baza de date în Uniunea Europeană. Serverul le poate deschide ca să ți le trimită, dar nu le citim decât dacă ne ceri ajutorul sau ne obligă legea.</p>
<h2>Cine mai primește date</h2><ul><li><b>Google</b>, dacă intri cu Google: ne confirmă adresa ta. Nu primim parola și nu cerem acces la Gmail sau Drive.</li><li><b>Stripe</b>: plata. Datele cardului ajung la ei, nu la noi. Le trimitem emailul contului.</li><li><b>Oblio</b>, doar dacă îți legi contul. Pe telefon, aplicația vorbește direct cu ei, iar cheia rămâne pe telefon. În browser, cheia stă doar în browserul tău și trece criptat prin serverul nostru, fără să o păstrăm. Aplicația emite facturi și marchează încasări în contul tău Oblio doar când apeși tu.</li><li><b>ANAF</b>: când scrii un CUI și apeși butonul, îl căutăm în registrul public, fără date despre tine.</li><li><b>Clientul tău</b>, doar când apeși Trimite pe email: primește factura și adresa ta de email, ca să îți poată răspunde.</li><li><b>BNR și Banca Centrală Europeană</b>: descărcăm cursul valutar, fără date despre tine.</li><li><b>Google ML Kit</b>, pe Android: citește bonurile pe telefon. Documentul nu pleacă, dar componenta poate trimite la Google date tehnice, de exemplu modelul telefonului și erori.</li></ul><p>Ca la orice conexiune, serverele văd adresa IP. Extrasele bancare, bonurile și facturile se citesc pe dispozitivul tău, nu pe server. Pe Android, aplicația întreabă zilnic site-ul acesta dacă există o versiune nouă, fără date despre tine. Site-ul nu numără vizitatori și nu are cookie-uri de reclame. Când intri în cont în browser, folosim doar cookie-urile necesare: unul care te ține conectat 30 de zile și, dacă legi Oblio, unul cu cheia lui. Se șterg când ieși din cont.</p>
<h2>Cât timp</h2><p>Cât există contul, inclusiv după ce se termină abonamentul. Când ștergi contul din Setări, ștergem registrul, copiile zilnice, documentele, facturile făcute de tine și emailul. Salvează-ți întâi facturile: legea îți cere să le păstrezi. Facturile noastre către tine și plățile se păstrează cât cere legea.</p>
<h2>Drepturile tale</h2><p>Poți vedea, corecta, exporta și șterge datele din aplicație sau ne poți scrie. Te poți plânge la <a href="https://www.dataprotection.ro">Autoritatea pentru Protecția Datelor</a>.</p>`);


const logo = LOGO.replace("<svg ", '<svg xmlns="http://www.w3.org/2000/svg" ').replace("><path", '><rect width="1024" height="1024" rx="220" fill="#2337e0"/><path');
const env = process.env, dosar = process.argv[2];
if (!env.FIRMA || !/^\d+$/.test(env.VERSIUNE ?? "") || !dosar) throw new Error("Lipsesc FIRMA, VERSIUNE sau folderul.");
for (const [nume, continut] of Object.entries({
  "index.html": acasa(env), "termeni.html": termeni(env), "confidentialitate.html": confidentialitate(env),
  "404.html": text(env, "Pagina nu există", `<p><a href="/">Înapoi la ȚinCont</a></p>`),
  "logo.svg": logo, "robots.txt": "User-agent: *\nDisallow: /api/\n",
  "versiune.json": JSON.stringify({ versiune: Number(env.VERSIUNE), pagina: "https://tincont.electrofield.ro/descarca" }),
})) writeFileSync(`${dosar}/${nume}`, continut);
