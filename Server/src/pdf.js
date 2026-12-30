// Scrie fișiere PDF: text cu diacritice, linii, dreptunghiuri și o poză JPEG. Atât cât îi trebuie unei facturi, fără biblioteci.
import { FONTURI } from "./fonturi.js";

export const A4 = { l: 595.28, h: 841.89 };
const n = (x) => String(Math.round(x * 100) / 100), hex4 = (x) => x.toString(16).padStart(4, "0");
const octeti = (s) => { const r = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) r[i] = s.charCodeAt(i) & 255; return r; };
const dinB64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
export const rgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16) / 255);
/** Părțile fontului care sunt la fel în orice fișier; se pregătesc o singură dată. */
const pregatite = {};
function partiFont(k) {
  return pregatite[k] ??= (() => {
    const f = FONTURI[k], w = Array(f.n).fill(0); for (const c in f.g) w[f.g[c]] = f.w[c];
    const p = Object.entries(f.g).map(([c, g]) => `<${hex4(g)}> <${hex4(Number(c))}>`), b = []; for (let i = 0; i < p.length; i += 100) b.push(`${Math.min(100, p.length - i)} beginbfchar\n${p.slice(i, i + 100).join("\n")}\nendbfchar`);
    return { fisier: dinB64(f.date), latimi: w.join(" "), unicode: octeti(`/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /U def /CMapType 2 def 1 begincodespacerange <0000> <ffff> endcodespacerange\n${b.join("\n")}\nendcmap CMapName currentdict /CMap defineresource pop end end`) };
  })();
}
/** Alb sau aproape negru, după cum se citește mai bine pe culoarea dată. */
export const pesteCuloare = (h) => { const [r, g, b] = rgb(h).map((x) => x <= .03928 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4), l = .2126 * r + .7152 * g + .0722 * b; return 1.05 / (l + .05) >= (l + .05) / .057 ? "#ffffff" : "#11132b"; };
/** Mărimea unei poze JPEG; null dacă nu e JPEG obișnuit. */
export function marimeJpeg(b) {
  if (b[0] !== 0xff || b[1] !== 0xd8) return null;
  for (let i = 2; i + 9 < b.length;) { if (b[i] !== 0xff) return null; const m = b[i + 1], l = b[i + 2] << 8 | b[i + 3]; if (m >= 0xc0 && m <= 0xc3) return { h: b[i + 5] << 8 | b[i + 6], l: b[i + 7] << 8 | b[i + 8], canale: b[i + 9] }; i += 2 + l; }
  return null;
}

export class Pdf {
  pagini = []; imagini = [];
  pagina() { this.c = []; this.pagini.push(this.c); return this; }
  latime(s, m, gros = false) { const f = FONTURI[gros ? "b" : "r"]; let t = 0; for (const c of String(s)) t += f.w[c.codePointAt(0)] ?? f.w[63]; return t * m / 1000; }
  /** Scrie un rând. La `dr`, x e marginea din dreapta; la `mijloc`, centrul. */
  text(x, y, s, { m = 10, gros = false, c = "#11132b", dr = false, mijloc = false } = {}) {
    s = String(s); if (!s) return; const f = FONTURI[gros ? "b" : "r"], l = dr || mijloc ? this.latime(s, m, gros) : 0;
    this.c.push(`BT /${gros ? "b" : "r"} ${n(m)} Tf ${rgb(c).map(n).join(" ")} rg ${n(x - (mijloc ? l / 2 : l))} ${n(A4.h - y)} Td <${[...s].map((k) => hex4(f.g[k.codePointAt(0)] ?? f.g[63])).join("")}> Tj ET`);
  }
  /** Împarte textul pe rânduri care încap în lățime; un cuvânt prea lung se taie. */
  randuri(s, m, l, gros = false) {
    const r = [];
    for (const p of String(s).split("\n")) { let q = ""; for (let k of p.split(/ +/)) { while (this.latime(k, m, gros) > l && k.length > 1) { let i = k.length; while (i > 1 && this.latime(k.slice(0, i), m, gros) > l) i--; if (q) { r.push(q); q = ""; } r.push(k.slice(0, i)); k = k.slice(i); } if (q && this.latime(`${q} ${k}`, m, gros) > l) { r.push(q); q = k; } else q = q ? `${q} ${k}` : k; } r.push(q); }
    return r;
  }
  /** Scrie pe mai multe rânduri și spune unde a ajuns. */
  bloc(x, y, s, l, o = {}) { const m = o.m ?? 10, inalt = o.rand ?? m * 1.4; for (const r of this.randuri(s, m, l, o.gros)) { this.text(o.dr ? x + l : x, y, r, o); y += inalt; } return y; }
  linie(x1, y1, x2, y2, c = "#d9d9de", g = .7) { this.c.push(`${rgb(c).map(n).join(" ")} RG ${n(g)} w ${n(x1)} ${n(A4.h - y1)} m ${n(x2)} ${n(A4.h - y2)} l S`); }
  cutie(x, y, l, h, c, raza = 0) {
    const s = A4.h - y, r = Math.min(raza, l / 2, h / 2), k = r * .5523, X = x + l, Y = s - h;
    this.c.push(`${rgb(c).map(n).join(" ")} rg ` + (r ? `${n(x + r)} ${n(s)} m ${n(X - r)} ${n(s)} l ${n(X - r + k)} ${n(s)} ${n(X)} ${n(s - r + k)} ${n(X)} ${n(s - r)} c ${n(X)} ${n(Y + r)} l ${n(X)} ${n(Y + r - k)} ${n(X - r + k)} ${n(Y)} ${n(X - r)} ${n(Y)} c ${n(x + r)} ${n(Y)} l ${n(x + r - k)} ${n(Y)} ${n(x)} ${n(Y + r - k)} ${n(x)} ${n(Y + r)} c ${n(x)} ${n(s - r)} l ${n(x)} ${n(s - r + k)} ${n(x + r - k)} ${n(s)} ${n(x + r)} ${n(s)} c f` : `${n(x)} ${n(Y)} ${n(l)} ${n(h)} re f`));
  }
  chenar(x, y, l, h, c = "#d9d9de", g = .7) { this.c.push(`${rgb(c).map(n).join(" ")} RG ${n(g)} w ${n(x)} ${n(A4.h - y - h)} ${n(l)} ${n(h)} re S`); }
  /** Pune poza în spațiul dat, fără să o deformeze. Întoarce cât a ocupat. */
  poza(b, x, y, lMax, hMax, dr = false) {
    const d = marimeJpeg(b); if (!d) return { l: 0, h: 0 }; let i = this.imagini.findIndex((p) => p.b === b); if (i < 0) i = this.imagini.push({ b, d }) - 1;
    const k = Math.min(lMax / d.l, hMax / d.h), l = d.l * k, h = d.h * k; this.c.push(`q ${n(l)} 0 0 ${n(h)} ${n(dr ? x - l : x)} ${n(A4.h - y - h)} cm /I${i} Do Q`); return { l, h };
  }
  gata(titlu, autor) {
    const parti = [], poz = []; let lung = 0, nr = 0;
    const scrie = (x) => { const b = typeof x === "string" ? octeti(x) : x; parti.push(b); lung += b.length; }, ob = (id, cap, corp) => { poz[id] = lung; scrie(`${id} 0 obj\n`); if (corp) { scrie(`<<${cap}/Length ${corp.length}>>stream\n`); scrie(corp); scrie("\nendstream"); } else scrie(cap); scrie("\nendobj\n"); }, nou = () => ++nr;
    const sir = (s) => `<feff${[...String(s)].map((c) => { const p = c.codePointAt(0); return p > 0xffff ? "fffd" : hex4(p); }).join("")}>`;
    scrie("%PDF-1.7\n%\xe2\xe3\xcf\xd3\n"); const radacina = nou(), lista = nou(), info = nou(), fonturi = {};
    for (const k of ["r", "b"]) {
      const f = FONTURI[k], id = fonturi[k] = nou(), cid = nou(), desc = nou(), fis = nou(), uni = nou(), nume = `TINCON+Inter${k === "b" ? "-Bold" : ""}`, g = partiFont(k);
      ob(id, `<</Type/Font/Subtype/Type0/BaseFont/${nume}/Encoding/Identity-H/DescendantFonts[${cid} 0 R]/ToUnicode ${uni} 0 R>>`);
      ob(cid, `<</Type/Font/Subtype/CIDFontType2/BaseFont/${nume}/CIDSystemInfo<</Registry(Adobe)/Ordering(Identity)/Supplement 0>>/FontDescriptor ${desc} 0 R/CIDToGIDMap/Identity/DW 600/W[0[${g.latimi}]]>>`);
      ob(desc, `<</Type/FontDescriptor/FontName/${nume}/Flags 32/FontBBox[-800 -300 2600 1100]/ItalicAngle 0/Ascent ${f.sus}/Descent ${f.jos}/CapHeight ${f.cap}/StemV ${k === "b" ? 140 : 80}/FontFile2 ${fis} 0 R>>`);
      ob(fis, `/Filter/FlateDecode/Length1 ${f.lung}`, g.fisier);
      ob(uni, "", g.unicode);
    }
    const poze = this.imagini.map(({ b, d }) => { const id = nou(); ob(id, `/Type/XObject/Subtype/Image/Width ${d.l}/Height ${d.h}/BitsPerComponent 8/ColorSpace/${d.canale === 1 ? "DeviceGray" : d.canale === 4 ? "DeviceCMYK" : "DeviceRGB"}/Filter/DCTDecode`, b); return id; });
    const pag = this.pagini.map((c) => { const id = nou(), cont = nou(); ob(cont, "", octeti(c.join("\n"))); ob(id, `<</Type/Page/Parent ${lista} 0 R/MediaBox[0 0 ${A4.l} ${A4.h}]/Contents ${cont} 0 R/Resources<</Font<</r ${fonturi.r} 0 R/b ${fonturi.b} 0 R>>${poze.length ? `/XObject<<${poze.map((p, i) => `/I${i} ${p} 0 R`).join("")}>>` : ""}>>>>`); return id; });
    ob(lista, `<</Type/Pages/Count ${pag.length}/Kids[${pag.map((p) => `${p} 0 R`).join(" ")}]>>`); ob(info, `<</Title${sir(titlu)}/Author${sir(autor)}/Producer${sir("ȚinCont")}>>`); ob(radacina, `<</Type/Catalog/Pages ${lista} 0 R/Lang(ro)>>`);
    const xref = lung; scrie(`xref\n0 ${nr + 1}\n0000000000 65535 f \n${Array.from({ length: nr }, (_, i) => `${String(poz[i + 1]).padStart(10, "0")} 00000 n \n`).join("")}trailer\n<</Size ${nr + 1}/Root ${radacina} 0 R/Info ${info} 0 R>>\nstartxref\n${xref}\n%%EOF`);
    const r = new Uint8Array(lung); let i = 0; for (const p of parti) { r.set(p, i); i += p.length; } return r;
  }
}
