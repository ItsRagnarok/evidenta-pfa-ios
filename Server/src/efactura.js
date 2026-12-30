// Factura în formatul cerut de RO e-Factura: UBL 2.1, CIUS-RO 1.0.1. Pentru neplătitori de TVA: categoria „O”, în afara sferei TVA.
import { codJudet } from "./firma.js";

const x = (s) => String(s ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, "");
const bani = (b) => `${b < 0 ? "-" : ""}${Math.floor(Math.abs(b) / 100)}.${String(Math.abs(b) % 100).padStart(2, "0")}`;
const cant = (m) => String(m / 1000);
// Unitățile de măsură au coduri internaționale (UN/ECE Rec. 20).
const UM = { buc: "H87", bucata: "H87", ora: "HUR", ore: "HUR", h: "HUR", zi: "DAY", zile: "DAY", luna: "MON", luni: "MON", an: "ANN", kg: "KGM", g: "GRM", l: "LTR", m: "MTR", mp: "MTK", mc: "MTQ", km: "KMT", set: "SET", serv: "C62" };
export const codUM = (u) => UM[String(u ?? "").normalize("NFD").replace(/[\u0300-\u036f.]/g, "").toLowerCase().trim()] ?? "C62";

/** Sectorul din București, 1 la 6, scris la localitate sau în adresă; null dacă nu e. */
export const sector = (p) => (/(?<!\d)[1-6](?!\d)/.exec(p.oras ?? "") ?? /sector(?:ul)?\s*([1-6])(?!\d)/i.exec(p.adresa ?? ""))?.at(-1) ?? null;
/** Ce lipsește ca ANAF să primească factura; null dacă e tot. */
export function lipsaXml(d) {
  for (const [p, cine] of [[d.furnizor, "ta"], [d.client, "clientului"]]) { if (p.tara && p.tara !== "RO") continue; if (!p.adresa || !p.oras || !codJudet(p.judet)) return `Pentru e-Factura trebuie adresa completă a ${cine === "ta" ? "activității tale" : cine}: strada, localitatea și județul.`; if (codJudet(p.judet) === "B" && !sector(p)) return `Pentru e-Factura trebuie sectorul ${cine === "ta" ? "tău" : cine}, la localitate. De exemplu: Sector 3.`; }
  return !d.furnizor.cui ? "Pentru e-Factura trebuie CUI-ul tău." : null;
}
function adresa(p) {
  const t = p.tara || "RO", j = codJudet(p.judet), oras = j === "B" ? `SECTOR${sector(p)}` : p.oras;
  return `<cac:PostalAddress><cbc:StreetName>${x(String(p.adresa ?? "").slice(0, 150))}</cbc:StreetName><cbc:CityName>${x(oras)}</cbc:CityName>${t === "RO" ? `<cbc:CountrySubentity>RO-${j}</cbc:CountrySubentity>` : ""}<cac:Country><cbc:IdentificationCode>${x(t)}</cbc:IdentificationCode></cac:Country></cac:PostalAddress>`;
}
const contact = ({ telefon, email }) => contactul({ telefon, email: String(email ?? "").length > 100 ? "" : email });
const contactul = (p) => p.telefon || p.email ? `<cac:Contact>${p.telefon ? `<cbc:Telephone>${x(p.telefon)}</cbc:Telephone>` : ""}${p.email ? `<cbc:ElectronicMail>${x(p.email)}</cbc:ElectronicMail>` : ""}</cac:Contact>` : "";
const TVA = (e) => `<cac:${e}><cbc:ID>O</cbc:ID>`;

// La categoria „O” regula BR-O-02 interzice codul de TVA al clientului; CUI-ul lui stă la identificatorul legal, de unde îl ia ANAF.
export function xmlFactura(d) {
  const m = x(d.moneda), storno = d.tip === "storno", sc = (e, b) => `<cbc:${e} currencyID="${m}">${bani(b)}</cbc:${e}>`, c = d.client, cui = String(c.cui ?? "").trim(), schema = `<cac:TaxScheme><cbc:ID>VAT</cbc:ID></cac:TaxScheme>`;
  return `<?xml version="1.0" encoding="UTF-8"?>
<Invoice xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2" xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2" xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
<cbc:CustomizationID>urn:cen.eu:en16931:2017#compliant#urn:efactura.mfinante.ro:CIUS-RO:1.0.1</cbc:CustomizationID><cbc:ID>${x(`${d.serie} ${d.numar}`)}</cbc:ID><cbc:IssueDate>${d.emisa}</cbc:IssueDate>${d.scadenta && !storno ? `<cbc:DueDate>${d.scadenta}</cbc:DueDate>` : ""}<cbc:InvoiceTypeCode>380</cbc:InvoiceTypeCode>${d.mentiuni ? `<cbc:Note>${x(String(d.mentiuni).slice(0, 300))}</cbc:Note>` : ""}<cbc:DocumentCurrencyCode>${m}</cbc:DocumentCurrencyCode>${d.moneda !== "RON" ? "<cbc:TaxCurrencyCode>RON</cbc:TaxCurrencyCode>" : ""}
${storno && d.referinta ? `<cac:BillingReference><cac:InvoiceDocumentReference><cbc:ID>${x(d.referintaNumar ?? d.referinta)}</cbc:ID>${d.referintaData ? `<cbc:IssueDate>${d.referintaData}</cbc:IssueDate>` : ""}</cac:InvoiceDocumentReference></cac:BillingReference>` : ""}
<cac:AccountingSupplierParty><cac:Party>${adresa(d.furnizor)}<cac:PartyTaxScheme><cbc:CompanyID>${x(d.furnizor.cui)}</cbc:CompanyID><cac:TaxScheme/></cac:PartyTaxScheme><cac:PartyLegalEntity><cbc:RegistrationName>${x(d.furnizor.denumire)}</cbc:RegistrationName><cbc:CompanyID>${x(d.furnizor.regCom || d.furnizor.cui)}</cbc:CompanyID></cac:PartyLegalEntity>${contact(d.furnizor)}</cac:Party></cac:AccountingSupplierParty>
<cac:AccountingCustomerParty><cac:Party>${adresa(c)}<cac:PartyLegalEntity><cbc:RegistrationName>${x(c.nume)}</cbc:RegistrationName><cbc:CompanyID>${x(cui || "0000000000000")}</cbc:CompanyID></cac:PartyLegalEntity>${contact(c)}</cac:Party></cac:AccountingCustomerParty>
<cac:PaymentMeans><cbc:PaymentMeansCode>${d.furnizor.iban ? 30 : 1}</cbc:PaymentMeansCode>${d.furnizor.iban ? `<cac:PayeeFinancialAccount><cbc:ID>${x(d.furnizor.iban.replace(/\s/g, ""))}</cbc:ID></cac:PayeeFinancialAccount>` : ""}</cac:PaymentMeans>
<cac:TaxTotal>${sc("TaxAmount", 0)}<cac:TaxSubtotal>${sc("TaxableAmount", d.total)}${sc("TaxAmount", 0)}${TVA("TaxCategory")}<cbc:TaxExemptionReasonCode>VATEX-EU-O</cbc:TaxExemptionReasonCode><cbc:TaxExemptionReason>${x(d.temei)}</cbc:TaxExemptionReason>${schema}</cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal>${d.moneda !== "RON" ? `<cac:TaxTotal><cbc:TaxAmount currencyID="RON">0.00</cbc:TaxAmount></cac:TaxTotal>` : ""}
<cac:LegalMonetaryTotal>${sc("LineExtensionAmount", d.total)}${sc("TaxExclusiveAmount", d.total)}${sc("TaxInclusiveAmount", d.total)}${sc("PayableAmount", d.total)}</cac:LegalMonetaryTotal>
${d.linii.map((r, i) => `<cac:InvoiceLine><cbc:ID>${i + 1}</cbc:ID><cbc:InvoicedQuantity unitCode="${codUM(r.um)}">${cant(r.cant)}</cbc:InvoicedQuantity>${sc("LineExtensionAmount", r.valoare)}<cac:Item><cbc:Name>${x(String(r.nume).slice(0, 100))}</cbc:Name>${TVA("ClassifiedTaxCategory")}${schema}</cac:ClassifiedTaxCategory></cac:Item><cac:Price>${sc("PriceAmount", r.pret)}</cac:Price></cac:InvoiceLine>`).join("\n")}
</Invoice>`;
}
