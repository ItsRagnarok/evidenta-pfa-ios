// Citirea documentelor direct în browser. Bibliotecile mari se încarcă doar când e nevoie de ele.
const incarca = (src) => new Promise((da, nu) => { const s = document.createElement("script"); s.src = src; s.onload = da; s.onerror = () => { s.remove(); nu(new Error("nu s-a încărcat " + src)); }; document.head.append(s); });
const estePDF = async (b) => { const o = new Uint8Array(await b.slice(0, 4).arrayBuffer()); return o[0] === 0x25 && o[1] === 0x50 && o[2] === 0x44 && o[3] === 0x46; };

let pdf;
const pdfjs = async () => { if (!pdf) { pdf = await import("/app/pdf/pdf.min.mjs"); pdf.GlobalWorkerOptions.workerSrc = "/app/pdf/pdf.worker.min.mjs"; } return pdf; };
const deschide = async (b) => (await pdfjs()).getDocument({ data: new Uint8Array(await b.arrayBuffer()), standardFontDataUrl: "/app/pdf/", isEvalSupported: false }).promise;

function panza(w, h) { const c = document.createElement("canvas"); c.width = Math.max(1, Math.round(w)); c.height = Math.max(1, Math.round(h)); const x = c.getContext("2d"); x.fillStyle = "#fff"; x.fillRect(0, 0, c.width, c.height); return [c, x]; }

/** Un PDF rămâne neschimbat; o poză devine JPEG de cel mult 2.200 de puncte, în poziția în care a fost făcută. */
globalThis.tincontPregateste = async (f) => {
  if (await estePDF(f)) { const d = await deschide(f); if (d.numPages < 1) throw new Error("gol"); return new Blob([await f.arrayBuffer()], { type: "application/pdf" }); }
  const i = await createImageBitmap(f, { imageOrientation: "from-image" }), k = Math.min(1, 2200 / Math.max(i.width, i.height));
  const [c, x] = panza(i.width * k, i.height * k); x.drawImage(i, 0, 0, c.width, c.height); i.close();
  return new Promise((da, nu) => c.toBlob((b) => (b ? da(b) : nu(new Error("poză"))), "image/jpeg", 0.8));
};

let motor;
function cititor() {
  motor ??= (async () => {
    if (!globalThis.Tesseract) await incarca("/app/ocr/tesseract.min.js");
    return Tesseract.createWorker(["ron", "eng"], 1, { workerPath: "/app/ocr/worker.min.js", corePath: "/app/ocr", langPath: "/app/ocr", workerBlobURL: false });
  })();
  motor.catch(() => { motor = undefined; });
  return motor;
}
async function dinImagine(c, pagina) {
  const { data } = await (await cititor()).recognize(c, {}, { text: false, blocks: true });
  return (data.blocks ?? []).flatMap((b) => b.paragraphs).flatMap((p) => p.lines).filter((l) => l.text.trim() && l.confidence > 20)
    .map(({ text, bbox: b }) => ({ text: text.trim(), x: b.x0 / c.width, y: pagina + (b.y0 + b.y1) / 2 / c.height, inaltime: (b.y1 - b.y0) / c.height }));
}
/** Textul dintr-un PDF vine în bucăți mici; cele lipite una de alta sunt același cuvânt. */
function lipeste(b) {
  const r = [];
  for (const f of b.sort((a, c) => (Math.abs(a.y - c.y) < Math.max(a.inaltime, c.inaltime) * 0.4 ? a.x - c.x : a.y - c.y))) {
    const u = r.at(-1), h = u && Math.max(u.h, f.h), gol = u && f.px - u.sfarsit;
    if (u && Math.abs(u.y - f.y) < Math.max(u.inaltime, f.inaltime) * 0.4 && gol > -h && gol < h * 1.2) { u.text += (gol > h * 0.18 && !u.text.endsWith(" ") ? " " : "") + f.text; u.sfarsit = f.sfarsit; } else r.push({ ...f });
  }
  return r.map(({ text, x, y, inaltime }) => ({ text: text.trim(), x, y, inaltime }));
}
globalThis.tincontCiteste = async (b) => {
  if (b.type !== "application/pdf") {
    const i = await createImageBitmap(b), [c, x] = panza(i.width, i.height); x.drawImage(i, 0, 0); i.close();
    return dinImagine(c, 0);
  }
  const d = await deschide(b), tot = [];
  for (let n = 0; n < Math.min(d.numPages, 5); n++) {
    const p = await d.getPage(n + 1), v = p.getViewport({ scale: 1 });
    const l = (await p.getTextContent()).items.filter((i) => i.str?.trim()).map((i) => {
      const [x, y] = v.convertToViewportPoint(i.transform[4], i.transform[5]), h = i.height || Math.hypot(i.transform[2], i.transform[3]) || 10;
      return { text: i.str, px: x, sfarsit: x + i.width, h, x: x / v.width, y: n + (y - h / 2) / v.height, inaltime: h / v.height };
    });
    if (l.reduce((s, i) => s + i.text.length, 0) > 40) { tot.push(...lipeste(l)); continue; }
    // Factură scanată: nu are text, deci se citește ca o poză.
    const s = Math.min(3, 3000 / Math.max(v.width, v.height)), m = p.getViewport({ scale: s }), [c, x] = panza(m.width, m.height);
    await p.render({ canvasContext: x, viewport: m, canvas: c }).promise;
    tot.push(...(await dinImagine(c, n)));
  }
  d.destroy?.();
  return tot;
};

/** Arată documentul pe pagină: poza sau primele pagini din PDF, cu textele cerute puse pe galben. */
globalThis.tincontArata = async (el, b, marcheaza = []) => {
  // O desenare mai veche care termină târziu nu o acoperă pe cea nouă.
  const rand = el.rand = (el.rand ?? 0) + 1, vechi = () => el.rand !== rand;
  try {
    const lat = Math.max(280, el.clientWidth || 480), k = Math.min(2, devicePixelRatio || 1), pune = (c) => { c.style.width = "100%"; const f = document.createElement("div"); f.append(c); el.append(f); return f; };
    if (!(await estePDF(b))) { const i = await createImageBitmap(b), [c, x] = panza(lat * k, lat * k * i.height / i.width); x.drawImage(i, 0, 0, c.width, c.height); i.close(); if (vechi()) return; el.replaceChildren(); pune(c); return; }
    const d = await deschide(b), caut = marcheaza.filter((t) => t.length > 1); const nou = document.createDocumentFragment();
    for (let n = 1; n <= Math.min(d.numPages, 4); n++) {
      if (vechi()) { d.destroy?.(); return; }
      const p = await d.getPage(n), s = lat / p.getViewport({ scale: 1 }).width, v = p.getViewport({ scale: s * k }), [c, x] = panza(v.width, v.height); await p.render({ canvasContext: x, viewport: v, canvas: c }).promise;
      c.style.width = "100%"; const f = document.createElement("div"); f.append(c); nou.append(f);
      if (caut.length) for (const i of (await p.getTextContent()).items) if (i.str?.trim() && caut.some((t) => i.str.includes(t))) { const [px, py] = v.convertToViewportPoint(i.transform[4], i.transform[5]), h = (i.height || 10) * s * k, m = document.createElement("mark"); m.style.cssText = `left:${(px - 3) / v.width * 100}%;top:${(py - h) / v.height * 100}%;width:${(i.width * s * k + 6) / v.width * 100}%;height:${h * 1.25 / v.height * 100}%`; f.append(m); }
    }
    if (!vechi()) el.replaceChildren(nou); d.destroy?.();
  } catch (e) { if (vechi()) return; console.error(e); el.replaceChildren(Object.assign(document.createElement("p"), { textContent: "Documentul nu poate fi arătat aici. Îl poți deschide într-o filă nouă." })); }
};

/** Un extras bancar ca text; null dacă e PDF. Unele bănci folosesc încă setul de caractere vechi al Windows. */
globalThis.tincontText = async (f) => {
  if (await estePDF(f)) return null;
  const b = await f.arrayBuffer();
  try { return new TextDecoder("utf-8", { fatal: true }).decode(b); } catch { return new TextDecoder("windows-1250").decode(b); }
};

/** Butonul oficial „Continuă cu Google”. */
globalThis.tincontGoogle = async (el, gata, nu) => {
  try {
    if (!globalThis.google?.accounts?.id) await incarca("https://accounts.google.com/gsi/client?hl=ro");
    google.accounts.id.initialize({ client_id: document.querySelector("meta[name=google-client]").content, callback: (r) => gata(r.credential), ux_mode: "popup", itp_support: true });
    google.accounts.id.renderButton(el, { type: "standard", theme: "outline", size: "large", text: "continue_with", shape: "pill", locale: "ro", width: Math.min(360, el.clientWidth || 320) });
  } catch (e) { console.error(e); nu(); }
};
