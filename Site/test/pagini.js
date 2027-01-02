// Paginile pe care le deschid aplicațiile și App Store: node pagini.js <folderul scris de ../pagini.js>
import assert from "node:assert/strict"; import { readFileSync } from "node:fs"; import { join } from "node:path";
const citeste = (n) => readFileSync(join(process.argv[2], n + ".html"), "utf8"), leg = (h) => [...h.matchAll(/href="([^"]*)"/g)].map((x) => x[1]), toate = ["index", "ajutor", "termeni", "confidentialitate", "404"];
for (const n of toate) { const h = citeste(n); for (const c of ["/ajutor", "/termeni", "/confidentialitate"]) assert(leg(h).includes(c), `${n}: lipsește ${c}`); assert(!/undefined|null|\$\{/.test(h), `${n}: text rupt`); assert(h.includes("mailto:"), `${n}: lipsește emailul`); }
for (const n of ["ajutor", "termeni", "confidentialitate"]) {
  const h = citeste(n);
  // Se deschid din aplicația de iPhone, unde se cumpără doar prin Apple: fără prețuri și fără drum spre pagina cu ele.
  assert(!/[1-9]\d*(,\d\d)? lei/.test(h), `${n}: are preț`); assert.deepEqual(leg(h).filter((x) => x === "/" || /^\/(app|descarca|deschide)/.test(x) || /stripe/i.test(x)), [], `${n}: duce la plată`);
  for (const c of ["Apple", "ANAF"]) assert(h.includes(c), `${n}: lipsește ${c}`);
}
for (const c of ["Interesul nostru legitim", "În afara Uniunii Europene", "cel puțin la fel", "dataprotection.ro", "Cât timp", "Stripe", "Cloudflare"]) assert(citeste("confidentialitate").includes(c), `confidențialitate: lipsește ${c}`);
for (const c of ["14 zile", "Ștergerea contului ȚinCont nu oprește abonamentul Apple", "Prețul se vede înainte de plată", "Ai deja un abonament plătit cu cardul:</b> îl oprim noi"]) assert(citeste("termeni").includes(c), `termeni: lipsește ${c}`);
console.log("paginile sunt bune");
