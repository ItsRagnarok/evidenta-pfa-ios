// Probele au date din 2026. ZIUA=2026-12-30T10:00:00Z mută ceasul serverului de probă, al probei și al browserului în ziua aceea.
const Z = process.env.ZIUA, D = Date, dif = Z ? D.parse(Z) - D.now() : 0;
const muta = (dif) => { const D = Date; globalThis.Date = class Date extends D { constructor(...a) { if (a.length) super(...a); else super(D.now() + dif); } static now() { return D.now() + dif; } }; };
if (Z) muta(dif);
/** Fiecare fereastră a browserului primește același ceas. */
module.exports = (b) => { if (Z) { const nou = b.newContext.bind(b); b.newContext = async (o) => { const c = await nou(o); await c.addInitScript(muta, dif); return c; }; } return b; };
