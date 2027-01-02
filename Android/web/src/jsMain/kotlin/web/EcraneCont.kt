package web

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.w3c.dom.*
import org.w3c.files.File
import ro.evidentapfa.core.*
import kotlin.js.Promise
import kotlinx.serialization.json.*

private var email = ""; private var cod = ""; private var trimis = false
/** Serverul spune dacă poate trimite emailuri; null cât nu știm. */
private var cuEmail: Boolean? = null
private suspend fun intraCuCod(e: String, c: String) {
    Server.cere("POST", "/intra", corp("email" to e.trim(), "cod" to c, "dispozitiv" to numeBrowser()))
    tineCodul(null); email = ""; cod = ""; trimis = false; dinLink = null; uitaEcranul(); S.improspateaza()
    if (S.evidenta != null) S.spune("Bine ai revenit"); S.pornesteOblio()
}
/** Butonul din email: intră direct. Codul se șterge din adresă imediat, ca să nu rămână în istoric. */
fun intraDinEmail(ruta: String) {
    val p = ruta.split("/"); val e = try { decodeURIComponent(p.getOrElse(1) { "" }) } catch (_: Throwable) { "" }; val c = p.getOrElse(2) { "" }
    window.history.replaceState(null, "", "#/acasa")
    if (S.cont != null || '@' !in e || c.length != 6) return
    // Linkul poate fi trimis de altcineva, pentru contul lui. Intră direct doar dacă mesajul s-a cerut din acest browser.
    val cerut = try { window.localStorage.getItem("codCerut")?.split("|") } catch (_: Throwable) { null }
    if (cerut != null && cerut[0] == e.trim().lowercase() && acum() - (cerut.getOrNull(1)?.toLongOrNull() ?: 0) < 900) S.fa { intraCuCod(e, c) }
    else { dinLink = e to c; deseneaza() }
}
private var dinLink: Pair<String, String>? = null
private fun tineCodul(e: String?) { try { if (e == null) window.localStorage.removeItem("codCerut") else window.localStorage.setItem("codCerut", "${e.trim().lowercase()}|${acum()}") } catch (_: Throwable) { } }
private external fun decodeURIComponent(s: String): String

/** Cum apare calculatorul acesta în lista de dispozitive. */
fun numeBrowser(): String { val u = window.navigator.userAgent
    val b = when { "Edg/" in u -> "Edge"; "OPR/" in u -> "Opera"; "Firefox/" in u -> "Firefox"; "Chrome/" in u -> "Chrome"; "Safari/" in u -> "Safari"; else -> "Browser" }
    val s = when { "Windows" in u -> "Windows"; "iPhone" in u || "iPad" in u -> "iPhone"; "Android" in u -> "Android"; "Mac OS" in u -> "Mac"; "Linux" in u -> "Linux"; else -> return b }
    return "$b pe $s" }

/** Pe calculator, intrarea și pornirea au jumătatea albastră în stânga și formularul în dreapta. Pe telefon, partea albastră stă sus, pe scurt. */
fun Fel.usa(stanga: Fel.() -> Unit, dreapta: Fel.() -> Unit) { if (!pc) { div("usa mica") { div("usast", f = stanga); dreapta() }; return }
    div("usa") { div("usast") { e("a", "marca3", "href" to "/", "title" to "Pagina principală") { logo(); t("span", null, "ȚinCont") }; div("mijloc3", f = stanga) }; dreapta() } }
fun Fel.usaIntrare() { if (!pc) { e("a", "marca3", "href" to "/", "title" to "Pagina principală") { logo(); t("span", null, "ȚinCont") }; if (dinLink != null || trimis) { t("p", "lozinca", if (dinLink != null) "O secundă." else "Aproape gata."); return } }
    t("p", "lozinca", "Îți ții singur evidența.")
    div("exemplu100") { div { t("b", null, "100 lei"); t("span", null, "încasați de tine") }; div { div { t("b", null, "51,50"); t("span", null, "îți rămân") }; div { t("b", null, "28,90"); t("span", null, "taxe") }; div { t("b", null, "19,60"); t("span", null, "cheltuieli") } } }
    t("small", null, "Exemplu: un PFA la sistem real, cu 160.401 lei încasați într-un an.") }
fun Fel.usaCard() { t("p", "lozinca", "Azi plătești 0 lei."); e("ol", "drum") {
    for ((t, d, v) in listOf(Triple("Azi", "Folosești tot: registru, facturi, taxe.", "0 lei"), Triple(mareLa(candva(acum() + 86_400)), "Se ia abonamentul, dacă nu îl oprești până atunci.", Abonare.pret(anual)), Triple("În 14 zile de la plată", "Te poți retrage, cu toți banii înapoi.", ""))) e("li") { div { t("b", null, t); t("span", null, d) }; t("b", "nr2", v) } } }
fun Fel.usaPasi() { if (!pc) { div("trepte", "role" to "img", "aria-label" to "Pasul ${pas + 1} din 3") { repeat(3) { div(if (it <= pas) "da" else null) } }
        val (t, d) = when { pas == 0 && deMana -> "Cum se numește activitatea?" to "Numele care apare pe acte."; pas == 0 && gasita?.potrivit == false -> "Nu e pentru acest CUI" to null; pas == 0 -> "Scrii CUI-ul, restul vine singur." to null; pas == 1 -> "Ce formă ai?" to if (gasita?.forma != null && !deMana) "Am ales după ANAF. Schimbă doar dacă nu e corect." else "Neplătitor de TVA, fără angajați."; else -> "Cum ești impozitat?" to "Scrie în ultima Declarație unică." }
        t("h1", null, t); if (d != null) t("p", null, d); return }
    t("p", "lozinca", "Trei pași și gata."); e("ol", "trepte3") {
    listOf("Găsim activitatea" to "Scrii doar CUI-ul. Restul vine de la ANAF.", "Alegi impozitarea" to "Sistem real sau normă de venit.", "Spui ce mai ești" to "Angajat, pensionar sau student.").forEachIndexed { i, (t, d) -> e("li", if (i < pas) "gata" else if (i == pas) "acum" else null) { e("span", "cerc") { if (i < pas) simbol("check") else +"${i + 1}" }; div { t("b", null, t); t("span", null, d) } } } } }

fun Fel.intrare() = div("alb") {
    dinLink?.let { (e, c) -> div("foaie") {
        logo(); t("h1", null, "Intri în contul acesta?"); if (pc) t("p", "mare2", e.trim()) else div("cine4") { t("span", "bulina", e.trim().take(1).uppercase()); t("b", null, e.trim()) }; t("p", null, "Mesajul nu a fost cerut din acest browser. Continuă doar dacă adresa e a ta: ce adaugi aici se salvează în contul ei.")
        butonMare("Da, e contul meu") { S.fa { try { intraCuCod(e, c) } catch (x: Refuz) { dinLink = null; throw x } } }
        e("button", "text2", "type" to "button") { +"Nu, intru cu altă adresă"; apasa { dinLink = null; deseneaza() } }
    }; return@div }
    if (trimis) { div("foaie") {
        logo(); t("h1", null, "Verifică emailul"); t("p", "mare2", "Ți-am trimis un mesaj la ${email.trim()}. Apasă butonul din el sau scrie aici codul.")
        campText("Codul din email", cod, "text", "inputmode" to "numeric", "autocomplete" to "one-time-code", "maxlength" to "7") { v -> cod = v.filter { it.isDigit() }.take(6); if (cod.length == 6) S.fa { try { intraCuCod(email, cod) } catch (e: Refuz) { cod = ""; throw e } } }.atribute["class"] = "camp cod6"
        butonMare("Intră", cod.length == 6) { S.fa { intraCuCod(email, cod) } }
        t("p", null, "Nu îl vezi? Caută și în Spam.")
        e("button", "text2", "type" to "button") { +"Schimbă adresa sau cere alt mesaj"; apasa { trimis = false; cod = "" } }
    }; return@div }
    div("foaie") {
        if (pc) t("h1", null, "").apply { copii.clear(); Fel(this).e("a", "casa", "href" to "/", "title" to "Pagina principală") { logo(); +"Intră în cont" } }; if (pc) t("p", "mare2", "Fără parolă. Contul se face singur la prima intrare.")
        div("google") { nod.strain = true; nod.aparut = { el -> window.asDynamic().tincontGoogle(el, { bilet: String -> S.fa {
            Server.cere("POST", "/google", corp("bilet" to bilet, "dispozitiv" to numeBrowser()))
            uitaEcranul(); S.improspateaza()
            if (S.evidenta != null) S.spune("Bine ai revenit"); S.pornesteOblio()
        } }, { S.eroare = "Intrarea cu Google nu s-a încărcat. Oprește blocarea de reclame pentru acest site sau verifică internetul, apoi reîncarcă pagina."; deseneaza() }) } }
        if (cuEmail == null) { cuEmail = false; S.lucru.launch { cuEmail = try { Json.parseToJsonElement(window.fetch("/api/").await().text().await()).jsonObject["email"]?.jsonPrimitive?.booleanOrNull == true } catch (_: Throwable) { null }; if (cuEmail == true) deseneaza() } }
        if (cuEmail == true) {
        div("sau") { t("span", null, "sau") }
        campText("Emailul tău", email, "email", "autocomplete" to "email", "placeholder" to "nume@exemplu.ro") { email = it }
        butonMare("Continuă cu emailul", '@' in email && '.' in email.substringAfter('@')) { S.fa { Server.cere("POST", "/cod", corp("email" to email.trim(), "buton" to "da")); tineCodul(email); cod = ""; trimis = true } }
        }
        if (!pc) t("p", "mijloc4", "24 de ore gratuite. Fără parolă.") else t("p", null, "Primele 24 de ore sunt gratuite: pui cardul, dar plătești 0 lei și poți opri oricând. Folosești același cont și aceleași date ca în aplicația de pe telefon.")
        if (pc) t("p", null, "Pe un calculator care nu este al tău, ieși din cont la final.")
        e("p", if (pc) null else "mijloc4") { e("a", null, "href" to "/confidentialitate") { +"Confidențialitate" }; +"   "; e("a", null, "href" to "/termeni") { +"Termeni" } }
    }
}

private var pas = 0
private var cui = ""
private var gasita: FirmaGasita? = null
private var deMana = false
private suspend fun cautaFirma(cui: String) = FirmaGasita.dinJson(Server.brut("POST", "/firma", corp("cui" to cui).toString()).text().await())
private fun cautaCui() = S.fa { gasita = cautaFirma(cui).also { g -> g.forma?.let { forma = it; if (!it.poateNorma) regim = Regim.real } } }
private var nume = ""
private var forma = Forma.pfa
private var regim = Regim.real
private var norma = ""
private val altele = mutableSetOf<String>()
/** Primii pași: CUI-ul sau ce formă ai, cum ești impozitat și ce altceva mai ești. */
fun Fel.pornire() = div("alb") {
    fun Fel.optiune(t: String, s: String, ales: Boolean, f: () -> Unit) = e("button", "optiune", "type" to "button", "aria-pressed" to "$ales") { div("text") { t("b", null, t); t("span", null, s) }; simbol(if (ales) "check_circle" else "radio_button_unchecked"); apasa(f) }
    val prag = ReguliFiscale.pentru(S.an)?.salarii(6) ?: Bani.lei(24_300)
    div("foaie") {
        fun Fel.oprire() { if (S.cont!!.seOpreste) t("p", null, "Abonamentul este oprit. Nu se ia niciun ban.")
            else if (S.cont!!.apple) t("p", null, "Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic. ${AppStore.cum(false)}: ${AppStore.UNDE}.")
            else { t("p", null, "Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic."); e("button", "text2", "type" to "button") { +"Oprește abonamentul"; apasa { S.fa { S.pune(cerePlata("/opreste")) } } } } }
        fun Fel.regimuri() { optiune("Sistem real", "Plătești în funcție de ce încasezi și ce cheltuiești. Ții registrele complete.", regim == Regim.real) { regim = Regim.real }
            if (!forma.poateNorma) t("p", null, "Profesiile liberale sunt impozitate doar în sistem real.") else optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate.", regim == Regim.norma) { regim = Regim.norma }
            if (regim == Regim.norma) campBani("Norma ta pe ${S.an}, în lei", norma) { norma = it } }
        fun Fel.situatii() { for ((k, t, s) in listOf(Triple("salariu", "Angajat", "Ai salarii de cel puțin ${prag.lei} lei brut în ${S.an}"), Triple("pensionar", "Pensionar", "Nu datorezi CAS"), Triple("elev", "Elev sau student", "Sub 26 de ani"), Triple("propriu", "Sistem propriu de pensii", "De exemplu avocat sau notar"))) optiune(t, s, k in altele) { if (!altele.remove(k)) altele += k } }
        fun Fel.forme() { for (f in Forma.entries) optiune(f.nume, f.explicatie, forma == f) { forma = f; if (!f.poateNorma) regim = Regim.real } }
        if (!pc) when (pas) {
            0 -> if (deMana) { campText("Numele activității", nume) { nume = it }; e("button", "text2", "type" to "button") { +"Caut după CUI"; apasa { deMana = false; gasita = null } } }
                else { div("cu-buton") { campText("CUI", cui, "text", "inputmode" to "numeric", "maxlength" to "14") { cui = it; gasita = null }; bt("Caută", "search", "s", activ = cui.count { it.isDigit() } >= 2) { cautaCui() } }
                    gasita?.let { g -> div("firma") { t("b", null, g.nume); for ((k, v) in g.randuri) div { t("span", null, k); t("span", null, v) } }; g.mesaj?.let { t("p", "atentie", it) }; if (!g.potrivit && S.abonare == StareAbonament.proba) oprire() } }
            1 -> forme()
            else -> { regimuri(); t("h2", null, "Mai ești și…"); situatii() }
        } else when (pas) {
            0 -> if (!deMana && gasita == null) {
                t("h1", null, "Care e CUI-ul tău?"); t("p", null, "Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.")
                campText("CUI", cui, "text", "inputmode" to "numeric", "maxlength" to "14") { cui = it }
                e("button", "text2", "type" to "button") { +"Completez singur"; apasa { deMana = true } }
            } else if (!deMana) gasita!!.let { g ->
                t("h1", null, if (g.potrivit) "Asta e activitatea ta?" else "Nu e pentru acest CUI")
                div("firma") { t("b", null, g.nume); for ((k, v) in g.randuri) div { t("span", null, k); t("span", null, v) } }
                g.mesaj?.let { t("p", "atentie", it) }
                if (g.potrivit && g.forma == null) { t("p", null, "ANAF nu spune ce formă ai. Alege tu:"); forme() }
                // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
                if (!g.potrivit && S.abonare == StareAbonament.proba) oprire()
                div("doua") {
                    e("button", "text2", "type" to "button") { +"Alt CUI"; apasa { gasita = null; cui = "" } }
                    if (g.potrivit) e("button", "text2", "type" to "button") { +"Completez singur"; apasa { deMana = true; nume = g.nume } }
                }
            } else {
                t("h1", null, "Ce formă ai?"); t("p", null, "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                campText("Numele activității", nume) { nume = it }
                forme()
                e("button", "text2", "type" to "button") { +"Caut după CUI"; apasa { deMana = false; gasita = null } }
            }
            1 -> {
                t("h1", null, "Cum ești impozitat?"); t("p", null, "Scrie în Declarația unică depusă anul acesta.")
                regimuri()
            }
            else -> {
                t("h1", null, "Mai ești și altceva?"); t("p", null, "Schimbă contribuțiile minime. Poți sări peste.")
                situatii()
            }
        }
        div("jos2") {
            if (pas > 0) e("button", "text2", "type" to "button") { +"Înapoi"; apasa { pas-- } }
            val gata = if (!pc && pas == 1) true else when (pas) { 0 -> if (deMana) nume.isNotBlank() else gasita?.potrivit ?: (cui.count { it.isDigit() } >= 2); else -> regim == Regim.real || (Bani.citeste(norma) ?: Bani.zero) > Bani.zero }
            // Pe telefon, căutarea are butonul ei lângă CUI.
            if (pc || pas > 0 || deMana || gasita != null) butonMare(if (pas == 0 && !deMana) (if (gasita == null) "Caută" else if (pc) "Da, continuă" else "Da, e activitatea mea") else if (pas < 2) "Continuă" else "Începe", gata) {
                if (pas == 0 && !deMana && gasita == null) cautaCui()
                else if (pas < 2) pas++ else S.fa {
                    var e = Evidenta(nume = nume.trim(), profil = Profil(forma, regim), persoana = SituatiePersonala(pensionar = "pensionar" in altele, elev = "elev" in altele, sistemPropriuDePensii = "propriu" in altele))
                    if (!deMana) gasita?.let { e = e.cuFirma(it.copy(forma = forma)) }
                    if ("salariu" in altele) e = e.cuSalarii(prag, S.an)
                    if (regim == Regim.norma) e = e.copy(norme = mapOf(S.an to Bani.citeste(norma)!!))
                    // Dacă între timp a pornit evidența pe telefon, rămâne aceea.
                    S.modifica { it ?: e }
                    pas = 0; nume = ""; cui = ""; gasita = null; deMana = false; norma = ""; altele.clear(); gataEcran("acasa")
                }
            }
        }
        if (!pc && pas == 0 && !deMana) e("button", "text2", "type" to "button") { +"Completez singur"; apasa { deMana = true; gasita?.let { nume = it.nume } } }
        iesire()
    }
}
suspend fun iesi() { try { Server.brut("POST", "/iesire") } catch (e: Refuz) { if (e.cod != 401) throw e }; js("globalThis.google && google.accounts && google.accounts.id && google.accounts.id.disableAutoSelect()"); anuntaIesirea(); reincarca(null); awaitCancellation() }

private val SUS = listOf(Categorie.materiale to "shopping_cart", Categorie.servicii to "work", Categorie.chirie to "business", Categorie.auto to "directions_car", Categorie.retragere to "account_circle")
/** 409: abonamentul s-a schimbat între timp, de exemplu a fost luat de pe iPhone. Ecranul se pune la zi, iar omul citește de ce. */
private suspend fun cerePlata(cale: String, c: JsonObject = corp()) = try { Server.cere("POST", cale, c) } catch (e: Refuz) { if (e.cod == 409) try { S.improspateaza() } catch (_: Exception) { }; throw e }
private suspend fun mergi(cale: String, vararg c: Pair<String, String>) { window.location.href = cerePlata(cale, corp(*c)).text("adresa") }
private var anual = true
private fun Fel.planuri() = div("planuri", "role" to "radiogroup", "aria-label" to "Abonament") {
    for ((t, d, a) in listOf(Triple("Un an", Abonare.AN_DETALIU, true), Triple("O lună", "Fără obligații", false))) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${anual == a}") { div("text") { t("b", null, t); t("span", null, d) }; t("b", "suma", Abonare.pret(a)); apasa { anual = a } }
}
private fun Fel.iesire() = e("button", "text2", "type" to "button") { +"Ieși din cont (${S.cont!!.email})"; apasa { S.fa { iesi() } } }
private suspend fun verificaPlata() { S.improspateaza(); if (!S.acces) S.spune("Plata nu a ajuns încă. Încearcă peste câteva secunde.") }

/** Contul nou alege abonamentul și pune cardul. Azi plătește 0 lei, iar după 24 de ore se ia suma aleasă. */
fun Fel.cardIntai() = div("alb deschis") {
    div("foaie") {
        logo()
        t("h1", null, if (pc) "Încearcă gratuit" else "Ce urmează după?"); if (pc) t("p", "mare2", "Ai 24 de ore gratuite, cu tot inclus. Alege ce urmează după ele.")
        planuri()
        butonMare("Începe cele 24 de ore gratuite") { S.fa { mergi("/plata", "plan" to if (anual) "anual" else "lunar") } }
        nota(Abonare.EXPLICATIE)
        buton("Am pus cardul, verifică din nou", "refresh") { S.fa { verificaPlata() } }
        e("p") { e("a", null, "href" to "/termeni") { +"Termeni" } }
        iesire()
    }
}


/** Contul închis: datele rămân, se pot descărca, iar plata îl redeschide. Pe calculator motivul e în stânga, pe telefon sus. */
fun Fel.contInchis() { val s = S.cont!!; val st = S.abonare
    div("inchis2") { e("section") {
        div { simbol("lock"); div { t("h1", null, "Contul este închis"); t("p", null, Abonare.motiv(st, s.anual, s.apple)); t("p", null, "Datele tale sunt păstrate în siguranță.") } }
        div {
            if (st == StareAbonament.deVerificat || s.apple) { if (st == StareAbonament.picata) t("p", null, AppStore.PICATA); bt("Verifică din nou", "refresh", "p lat") { S.fa { verificaPlata() } } }
            else { for (a in listOf(s.anual, !s.anual)) bt("Plătește ${Abonare.pret(a)} ${if (a) "pe an" else "pe lună"}", null, if (a == s.anual) "p lat" else "s lat") { S.fa { mergi("/plata", "plan" to if (a) "anual" else "lunar") } }; bt("Am plătit, verifică din nou", "refresh", "g") { S.fa { verificaPlata() } } }
            e("hr"); S.evidenta?.let { e -> bt("Descarcă o copie a datelor", "download", "g") { Export.copie(e) }; bt("Șterge contul", "delete_forever", "g", "sterge") }; bt("Ieși din cont", "logout", "g") { S.fa { iesi() } }; t("small", null, s.email)
        }
    } } }
class AbonamentEcran : Ecran() {
    override val titlu = "Abonament"
    override val inapoi = "setari"

    // ---- pe calculator
    private var plati: List<JsonObject>? = null; private var card = ""; private var cerute = false; private var picate: String? = null
    private fun opreste(s: StareCont) = confirma("Oprești abonamentul?", "Nu se ia niciun ban. Folosești aplicația până ${candva(s.seTaxeaza)}, iar datele rămân în cont.", "Oprește") { S.fa { S.pune(cerePlata("/opreste")); S.spune("Abonamentul e oprit") } }
    private fun reia() = S.fa { S.pune(cerePlata("/reia")); S.spune("Abonamentul continuă") }
    private fun retrage() = confirma("Te retragi din contract?", "Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.", "Retrage-mă") { S.fa { cerePlata("/retragere"); S.improspateaza() } }
    override fun Fel.continutPc() {
        val s = S.cont ?: return; val st = S.abonare; val are = st == StareAbonament.activ || st == StareAbonament.proba
        if (s.apple) { laApple(s, are); return }
        cerePlatile(are)
        if (!are) { div("ca-pe-telefon") { fara(s) }; return }
        capAbonament(s)
        doua2("", { cart("Plățile tale") { val p = plati; val pic = picate; if (pic != null) div("picat") { t("p", null, pic); bt("Încearcă din nou", "refresh") { picate = null; cerute = false } } else if (p == null) t("p", "liniste", "Se încarcă plățile…") else if (p.isEmpty()) t("p", "liniste", if (st == StareAbonament.proba) "Încă nu ai plătit nimic." else "Nicio plată încă.") else tabel("Plățile tale", listOf(Col("Data", 28), Col("Ce", 34), Col("Lei", 20, true), Col("Chitanța", 18, true))) { for (x in p) rd { nume(x.text("data")); c(x.text("ce")); cd(x.text("suma"), "g"); cel("d") { val h = x["chitanta"]?.jsonPrimitive?.contentOrNull; if (h != null) e("a", "leg", "href" to h, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new", "s mic"); +"Deschide" } } } } } }, {
            cart("Card și reînnoire") { perechi(listOfNotNull(card.takeIf { it.isNotEmpty() }?.let { "Card" to it }, (if (s.seOpreste) "Acces până" else if (st == StareAbonament.proba) "Prima plată" else "Următoarea plată") to candva(if (st == StareAbonament.proba) s.seTaxeaza else s.accesPana)))
                div("butoane2 plin2") { bt("Cardul și facturile", "credit_card") { S.fa { mergi("/portal") } }; if (st == StareAbonament.proba) { if (s.seOpreste) bt("Continuă cu abonamentul", "refresh", "p") { reia() } else bt("Oprește, nu vreau să plătesc", "pause_circle", "r") { opreste(s) } } else { if (!s.seOpreste) bt("Oprește reînnoirea", "pause_circle", "r") { S.fa { mergi("/portal") } } else bt("Repornește reînnoirea", "refresh", "p") { S.fa { mergi("/portal") } }; bt("Retrage-te din contract", "undo", "g") { retrage() } } } }
            nota(if (st == StareAbonament.proba) "Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont." else "În primele 14 zile te poți retrage și primești toți banii înapoi.")
        })
    }
    /** Abonamentul de pe iPhone: se vede până când ține și de unde se oprește. */
    private fun Fel.laApple(s: StareCont, are: Boolean) {
        // Zile date de noi peste o plată picată la Apple: cât Apple încearcă din nou, aici nu se mai plătește o dată.
        if (!are) { cart("Plata din App Store nu a trecut") { div("atent") { simbol("warning"); t("span", null, AppStore.PICATA) } }; nota("Ai acces gratuit, ${ramas(s.accesPana)}."); return }
        val proba = S.abonare == StareAbonament.proba
        e("section", "bloc abon") { div { t("span", null, AppStore.titlu(proba, s.seOpreste)); t("h2", null, if (proba) "gratuit până ${candva(s.seTaxeaza)}" else "până pe ${ziua(s.platitPana)}") }; div { t("span", null, AppStore.urmeaza(proba, s.seOpreste, s.anual)) } }
        if (pc) cart(AppStore.cum(s.seOpreste)) { t("p", "liniste", "${AppStore.UNDE}.") } else cart { rt(AppStore.cum(s.seOpreste), AppStore.UNDE, simbol = "phone_android") }
        nota(AppStore.BANI)
    }
    private fun Fel.capAbonament(s: StareCont) { val st = S.abonare
        e("section", "bloc abon") { div { t("span", null, if (st == StareAbonament.proba) (if (s.seOpreste) "Abonament oprit" else "Cele 24 de ore gratuite") else "Abonament ${if (s.anual) "anual" else "lunar"}" + if (s.seOpreste) ", oprit" else ", activ"); t("h2", null, if (st == StareAbonament.proba) "gratuit până ${candva(s.seTaxeaza)}" else "până pe ${ziua(s.accesPana)}") }; div { t("b", "sumamare m34", Abonare.pret(s.anual)); t("span", null, "pe ${if (s.anual) "an" else "lună"}" + if (s.seOpreste) ", nu se mai reînnoiește" else if (st == StareAbonament.proba) ", după perioada gratuită" else ", se reînnoiește singur") } }
    }
    private fun cerePlatile(are: Boolean) { if (!cerute) { cerute = true; if (S.previzualizare) plati = emptyList() else if (are) S.lucru.launch { try { val r = Server.cere("GET", "/plati"); plati = r["plati"]!!.jsonArray.map { it.jsonObject }; card = r.text("card") } catch (e: Throwable) { picate = e.mesaj }; deseneaza() } } }
    /** Zile gratuite, fără abonament încă: ce primește și cât costă. */
    private fun Fel.fara(s: StareCont) {
                div("card oferta") {
                    t("h2", null, "Perioada gratuită: ${ramas(s.accesPana)}")
                    for (t in listOf("Registrul, taxele și termenele, explicate pas cu pas", "Facturi cu seriile și sigla ta, plus cele din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont în browser și pe telefon")) e("p") { simbol("check"); t("span", null, t) }
                }
                planuri()
                butonMare("Continuă la plată") { S.fa { mergi("/plata", "plan" to if (anual) "anual" else "lunar") } }
                nota("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.")
                buton("Am plătit, verifică din nou", "refresh") { S.fa { S.improspateaza(); if (S.cont?.abonament != true) S.spune("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } }
    }

    // ---- pe telefon
    override fun Fel.continut() {
        val s = S.cont ?: return; val st = S.abonare; val are = st == StareAbonament.activ || st == StareAbonament.proba; if (s.apple) { laApple(s, are); return }; cerePlatile(are); if (!are) { fara(s); return }
        capAbonament(s)
        if (st == StareAbonament.proba && s.seOpreste) bt("Continuă cu abonamentul", "refresh", "p") { reia() }
        cart { rt(card.ifEmpty { "Cardul și facturile" }, "Se schimbă pe pagina Stripe", simbol = "credit_card", sageata = true) { S.fa { mergi("/portal") } } }
        cart("Plățile tale") { val p = plati; val pic = picate; if (pic != null) div("picat") { t("p", null, pic); bt("Încearcă din nou", "refresh") { picate = null; cerute = false } } else if (p == null) t("p", "liniste", "Se încarcă plățile…") else if (p.isEmpty()) t("p", "liniste", if (st == StareAbonament.proba) "Încă nu ai plătit nimic." else "Nicio plată încă.")
            else for (x in p) { val h = x["chitanta"]?.jsonPrimitive?.contentOrNull; rt(x.text("data"), x.text("ce"), x.text("suma"), h, simbol = if (h != null) "picture_as_pdf" else "check", fel = if (h != null) "" else "n") } }
        if (st == StareAbonament.proba) { if (!s.seOpreste) bt("Oprește, nu vreau să plătesc", "pause_circle", "r") { opreste(s) } } else { bt(if (s.seOpreste) "Repornește reînnoirea" else "Oprește reînnoirea", if (s.seOpreste) "refresh" else "pause_circle", if (s.seOpreste) "p" else "r") { S.fa { mergi("/portal") } }; bt("Retrage-te din contract", "undo", "g") { retrage() } }
        nota(if (st == StareAbonament.proba) "Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont." else "În primele 14 zile te poți retrage și primești toți banii înapoi.")
    }
}

/** Pe calculator, toate pe un ecran. Pe telefon, câte o parte: activitate, situatie, dispozitive, copie. */
class SetariEcran(private val parte: String? = null) : Ecran() {
    override val titlu = when (parte) { "activitate" -> "Activitatea"; "situatie" -> "Situația ta"; "dispozitive" -> "Dispozitive"; "copie" -> "Copie de siguranță"; else -> "Setări" }
    override val inapoi = if (parte == null) "acasa" else "setari"
    private val an = S.an
    private val e = S.evidenta!!
    private var x = e
    private var norma = e.norme[an]?.text.orEmpty()
    private var salarii = e.salarii(an).takeIf { it > Bani.zero }?.text.orEmpty()
    private val lunare = e.angajari.associate { it.id to it.lunar.text }.toMutableMap()
    private var anPierdere = an - 1
    private var pierdere = ""
    private var cuiNou = x.firma?.cui.orEmpty()
    /** Anul din care ține impozitarea aleasă; 0: a fost mereu așa. */
    private var deCand = e.trecere?.first ?: 0
    private val altaTrecere get() = x.profil.regim != e.profil.regim || deCand != (e.trecere?.first ?: 0)
    private val salariiInitial = salarii
    private val normaInitial = norma
    override val cuRenunta get() = true
    override val schimbat get() = x != e || altaTrecere || salarii != salariiInitial || norma != normaInitial
    /** O impozitare nouă începe anul acesta, dacă nu alege omul altfel. Anii dinainte rămân cum au fost. */
    private fun regimul(r: Regim) { if (r == x.profil.regim) return; x = x.copy(profil = x.profil.copy(regim = r)); deCand = if (r == e.profil.regim) e.trecere?.first ?: 0 else S.azi.an }
    /** Doar ce a schimbat omul aici, pus peste evidența de acum: ce s-a schimbat între timp pe telefon rămâne. */
    private fun scrie(v: Evidenta): Evidenta { val p = x.persoana; val q = e.persoana
        fun <T> ales(nou: T, vechi: T, acum: T) = if (nou != vechi) nou else acum
        val scoase = e.pierderi - x.pierderi.toSet(); val puse = x.pierderi - e.pierderi.toSet()
        val locuri = v.angajari.filter { a -> e.angajari.none { it.id == a.id } || x.angajari.any { it.id == a.id } }.map { a -> val n = x.angajari.firstOrNull { it.id == a.id }; if (n != null && n != e.angajari.firstOrNull { it.id == a.id } && e.angajari.any { it.id == a.id }) n else a }
        var urmeaza = (v.angajari + e.angajari).maxOfOrNull { it.id } ?: 0
        return v.copy(nume = ales(x.nume.trim(), e.nume.trim(), v.nume), firma = ales(x.firma, e.firma, v.firma), profil = Profil(ales(x.profil.forma, e.profil.forma, v.profil.forma), v.profil.regim),
            persoana = v.persoana.copy(pensionar = ales(p.pensionar, q.pensionar, v.persoana.pensionar), elev = ales(p.elev, q.elev, v.persoana.elev), sistemPropriuDePensii = ales(p.sistemPropriuDePensii, q.sistemPropriuDePensii, v.persoana.sistemPropriuDePensii), cassPasivLaMinim = ales(p.cassPasivLaMinim, q.cassPasivLaMinim, v.persoana.cassPasivLaMinim)),
            pierderi = v.pierderi.filter { y -> y !in scoase && puse.none { it.an == y.an } } + puse)
            .cuAngajari(locuri + x.angajari.filter { a -> e.angajari.none { it.id == a.id } }.map { it.copy(id = ++urmeaza) })
            .let { if (!altaTrecere) it else (if (uitata && deCand > 0) it.cuRegimul(Regim.norma, null) else it).cuRegimul(x.profil.regim, deCand.takeIf { a -> a > 0 }) }.let { if (x.cota != e.cota && x.profil.forma.seImparte) it.cuCota(x.cota) else it }
    }
    /** Anul arătat e la normă, după ce e ales aici? */
    private val laNorma get() = scrie(e).regim(an) == Regim.norma
    /** A trecut la sistem real înainte să se țină minte anul: norma scrisă arată că a fost la normă, deci poate spune acum de când. */
    private val uitata get() = e.trecere == null && e.profil.regim == Regim.real && x.profil.regim == Regim.real && e.norme.isNotEmpty()
    private fun Fel.trecerea() { if (x.profil.regim == e.profil.regim && e.trecere == null && !uitata) return
        val nume = if (x.profil.regim == Regim.real) "sistem real" else "normă de venit"; val inainte = if (x.profil.regim == Regim.real) "normă de venit" else "sistem real"
        alegere("Impozitare din anul", deCand, (listOf(S.azi.an - 1, S.azi.an, S.azi.an + 1) + deCand).filter { it > 0 }.distinct().sorted().map { it to "$it" } + (0 to "De la început")) { deCand = it }
        t("p", "lat2c trecere5", if (deCand == 0) "Toți anii se socotesc la $nume." else "Până în ${deCand - 1} inclusiv rămâne $inainte, iar taxele acelor ani nu se schimbă.") }
    private fun salveaza() = S.fa {
        if (salarii.isNotEmpty() && Bani.citeste(salarii) == null) throw EroareCuMesaj("Suma salariilor nu este corectă.")
        DataRefuzata.verifica(); if (x.nume.isBlank()) throw EroareCuMesaj("Scrie numele activității.")
        val ang = x.angajari.map { it.copy(lunar = Bani.citeste(lunare[it.id].orEmpty()) ?: Bani.zero) }; if (ang != x.angajari) x = x.cuAngajari(ang)
        if (ang.any { it.lunar <= Bani.zero }) throw EroareCuMesaj("Scrie salariul pe lună sau șterge locul de muncă.")
        if (ang.any { (it.pana ?: it.de) < it.de }) throw EroareCuMesaj("Ultima zi lucrată este înainte de angajare.")
        val n = if (laNorma && parte != "situatie") Bani.citeste(norma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie norma de venit, în lei.") else null
        // Doar setările: registrul rămâne cel din cont, chiar dacă s-a schimbat pe telefon.
        S.schimba { v ->
            var r = scrie(v)
            if (n != null && norma != normaInitial) r = r.copy(norme = r.norme + (an to n))
            if (r.angajari.isEmpty() && (salarii != salariiInitial || e.angajari.isNotEmpty())) r = r.cuSalarii(Bani.citeste(salarii) ?: Bani.zero, an)
            r
        }
        S.spune("Setările sunt salvate"); gataEcran(if (pc) "acasa" else "setari")
    }

    // ---- pe calculator
    override val sub get() = S.cont?.email
    override val inapoiPc: String? get() = null
    private var dispozitive: List<JsonObject>? = null; private var cerute = false
    override fun Fel.actiuniPc() { bt("Salvează", "check", "p", activ = schimbat) { salveaza() } }
    private fun iesiDePeste() = confirma("Ieși de peste tot?", "Pe celelalte telefoane și browsere se cere din nou intrarea în cont. Aici rămâi conectat.", "Ieși", false) { S.fa { val n = Server.cere("POST", "/iesire-peste-tot").text("iesite").toInt(); cerute = false; S.spune(if (n == 0) "Nu era conectat niciun alt dispozitiv" else if (n == 1) "Un dispozitiv a fost deconectat" else "$n dispozitive au fost deconectate") } }
    private fun iaDeLaAnaf() = S.fa { val g = cautaFirma(cuiNou); if (!g.potrivit) throw EroareCuMesaj(g.mesaj!!); val r = x.profil.regim; val y = x.cuFirma(g); x = y.copy(profil = y.profil.copy(regim = r)); regimul(y.profil.regim); cuiNou = g.cui; S.spune("Datele sunt luate. Apasă Salvează.") }
    private fun restaureaza(f: File) = S.fa {
        val r = try { Evidenta.dinJson(f.asDynamic().text().unsafeCast<Promise<String>>().await()) } catch (_: Throwable) { throw EroareCuMesaj("Fișierul nu este o copie validă.") }
        confirma("Înlocuiești evidența?", "Copia are ${r.registru.operatiuni.size} operațiuni. Evidența actuală are ${S.evidenta!!.registru.operatiuni.size} și se pierde dacă nu ai descărcat-o. Documentele rămân în cont.", "Înlocuiește") { S.fa { inlocuieste(r); gataEcran("acasa") } }
    }
    /** Documentele nu sunt în copie și stau în cont după numărul operațiunii. Numerele noi merg mai departe de la cel mai mare folosit, iar un număr care e acum al altei operațiuni nu îi dă documentul celei vechi. */
    private suspend fun inlocuieste(r: Evidenta) { val inainte = S.evidenta!!.registru
        fun eAceeasi(a: Operatiune, b: Operatiune) = a.fel.esteIncasare == b.fel.esteIncasare && (a.document == b.document && (a.suma == b.suma || a.explicatie == b.explicatie) || a.suma == b.suma && a.data == b.data && a.explicatie == b.explicatie)
        val straine = S.documente.filter { id -> val a = inainte.cu(id); val b = r.registru.cu(id); a != null && b != null && !eAceeasi(a, b) }.sorted()
        var liber = (S.documente + inainte.operatiuni.map { it.id } + r.registru.operatiuni.map { it.id }).maxOrNull() ?: 0; val noi = straine.associateWith { ++liber }
        for ((vechi, nou) in noi) S.trimiteDocument(nou, S.document(vechi))
        S.modifica { v -> (v?.let(r::inLocul) ?: r).dupaDocumente(S.documente) }
        for (vechi in noi.keys) S.stergeDocument(vechi)
    }
    private fun angajareNoua() { val id = (x.angajari.maxOfOrNull { it.id } ?: 0) + 1; lunare[id] = ""; x = x.cuAngajari(x.angajari + Angajare(id, Bani.zero, Zi(an, 1, 1), minOf(S.azi, Zi(an, 12, 31)))) }
    override fun Fel.continutPc() {
        val s = S.cont!!
        cereDispozitivele()
        div("setari2") {
            cart(null, "cuprins") {
                fun Fel.sari(t: String, id: String) = e("button", null, "type" to "button") { +t; apasa { kotlinx.browser.document.getElementById("s-$id")?.asDynamic()?.scrollIntoView(js("({behavior:'smooth',block:'start'})")) } }
                sari("Activitatea", "activitate"); sari("Situația ta", "situatie"); sari("Salarii și pierderi", "salarii"); sari("Aspect", "aspect"); sari("Dispozitive", "dispozitive"); sari("Copie de siguranță", "copie")
                if (!s.admin) e("a", null, "href" to "#/abonament") { +"Abonament" }; e("a", null, "href" to "/descarca") { +"Aplicația de Android" }; e("a", "rosu", "href" to "#/sterge") { +"Șterge contul" }
            }
            div("doua3") {
                div("col") {
                    div(null, "id" to "s-activitate") { activitatea() }
                    div(null, "id" to "s-situatie") { situatia() }
                    div(null, "id" to "s-aspect") { cart("Aspect") { segmente(Tema.ACUM, listOf("" to "Automată", "luminoasa" to "Luminoasă", "intunecata" to "Întunecată"), "Tema") { Tema.alege(it) } } }
                }
                div("col") {
                    div(null, "id" to "s-salarii") { cart("Salarii și pierderi") { salariile(); pierderile() } }
                    div(null, "id" to "s-dispozitive") { cart("Dispozitive") {
                        dispozitive?.let { l -> tabel("Dispozitive conectate", listOf(Col("Dispozitiv", 56), Col("Ultima folosire", 44))) { for (d in l) rd { nume(d.text("nume") + if (d.text("acesta") == "true") ", acesta" else ""); c(if (d.text("acesta") == "true") "acum" else ziua(d.text("folosita").toLong())) } } }
                        div("butoane2") { bt("Ieși de pe celelalte", "computer") { iesiDePeste() }; bt("Ieși din cont", "logout") { cereIesirea(schimbat) } }
                    } }
                    div(null, "id" to "s-copie") { copia() }
                }
            }
        }
    }

    private fun cereDispozitivele() { if (!cerute) { cerute = true; if (!S.previzualizare) S.lucru.launch { try { dispozitive = Server.cere("GET", "/dispozitive")["dispozitive"]!!.jsonArray.map { it.jsonObject } } catch (e: Throwable) { if (parte != null) S.eroare = e.mesaj }; deseneaza() } } }
    private fun Fel.activitatea() { val real = !laNorma
                        cart("Activitatea") { div("campuri doi2") {
                        div("cu-buton") { campText("CUI", cuiNou, "text", "inputmode" to "numeric", "maxlength" to "14") { cuiNou = it }; ib("download", "Ia datele de la ANAF", activ = !S.lucreaza && cuiNou.count { it.isDigit() } >= 2) { iaDeLaAnaf() } }
                        campText("Nume", x.nume) { x = x.copy(nume = it) }
                        alegere("Formă", x.profil.forma, Forma.entries.map { it to it.nume }) { x = x.copy(profil = Profil(it, x.profil.regim)); if (!it.poateNorma) regimul(Regim.real) }
                        if (x.profil.forma.poateNorma) alegere("Impozitare", x.profil.regim, listOf(Regim.real to "Sistem real", Regim.norma to "Normă de venit")) { regimul(it) }
                        trecerea()
                        if (!real) campBani("Norma pe $an, lei", norma) { norma = it }
                    }
                        if (x.profil.forma.seImparte) pas("Partea ta din venit: ${x.cota}%", x.cota, 1..100) { x = x.cuCota(it) }
                        x.firma?.adresa?.takeIf { it.isNotEmpty() }?.let { nota(it) }; if (!real) nota("Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate.")
                    }
    }
    private fun Fel.situatia() = cart("Situația ta") { val p = x.persoana
                        comutator("Pensionar. Nu plătești CAS.", p.pensionar) { x = x.copy(persoana = p.copy(pensionar = it)) }; comutator("Elev sau student, sub 26 de ani", p.elevSauStudent) { x = x.copy(persoana = p.copy(elev = it)) }
                        comutator("Sistem propriu de pensii, de exemplu avocații", p.sistemPropriuDePensii) { x = x.copy(persoana = p.copy(sistemPropriuDePensii = it)) }; comutator("CASS plătit din chirii, dividende sau dobânzi de cel puțin 6 salarii minime pe an", p.cassPasivLaMinim) { x = x.copy(persoana = p.copy(cassPasivLaMinim = it)) } }
    private fun Fel.salariile() {
                        for (a in x.angajari) { fun pune(n: Angajare) { x = x.cuAngajari(x.angajari.map { if (it.id == a.id) n else it }) }
                            div("campuri doi2 bloc2") { campBani("Salariu pe lună, lei", lunare[a.id].orEmpty()) { lunare[a.id] = it; pune(a.copy(lunar = Bani.citeste(it) ?: Bani.zero)) }; campData("Angajat din", a.de) { pune(a.copy(de = it)) }; a.pana?.let { z -> campData("Ultima zi lucrată", z) { pune(a.copy(pana = it)) } }; bt("Șterge locul de muncă", "delete", "r") { x = x.cuAngajari(x.angajari.filter { it.id != a.id }) } }
                            comutator("Încă lucrez acolo", a.pana == null) { pune(a.copy(pana = if (it) null else S.azi)) } }
                        if (x.angajari.isEmpty()) div("campuri unu") { campBani("Salarii brute în $an, lei", salarii) { salarii = it } }
                        div("subtabel") { bt(if (x.angajari.isEmpty()) "Calculează din salariul pe lună" else "Adaugă alt loc de muncă", "add", "g") { angajareNoua() } }
                        val total = if (x.angajari.isEmpty()) Bani.citeste(salarii) ?: Bani.zero else x.salarii(an)
                        ReguliFiscale.pentru(an)?.salarii(6)?.let { prag -> nota(if (total == Bani.zero) "Aproximativ, brut. De la ${prag.lei} lei brut în $an nu plătești completarea până la CASS minimă." else "În $an: circa ${total.lei} lei. " + if (total >= prag) "Ești peste pragul de ${prag.lei} lei, deci nu plătești completarea până la CASS minimă." else "Ești sub pragul de ${prag.lei} lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul.") }
    }
    private fun Fel.pierderile() { val real = !laNorma
                        if (real) { if (x.pierderi.isNotEmpty()) tabel("Pierderi din anii trecuți", listOf(Col("Pierdere din", 50), Col("Lei", 35, true), Col("", 15))) { for (p in x.pierderi.sortedBy { it.an }) rd("${p.an}") { nume("${p.an}"); cd(p.suma.text, "g"); cel { ib("delete", "Șterge pierderea din ${p.an}") { x = x.copy(pierderi = x.pierderi - p) } } } }
                            div("campuri trei3") { alegere("Pierdere din anul", anPierdere, (1..5).map { an - it to "${an - it}" }) { anPierdere = it }; campBani("Pierdere, lei", pierdere) { pierdere = it }; val b = Bani.citeste(pierdere)?.takeIf { it > Bani.zero }; bt("Adaugă", "add", activ = b != null) { x = x.copy(pierderi = x.pierderi.filter { it.an != anPierdere } + Pierdere(anPierdere, b!!)); pierdere = "" } }
                            nota("Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.") }
    }
    private fun Fel.copia() = cart("Copie de siguranță") { t("p", null, "Copia are registrul și setările, fără documente. Nu e criptată, ține-o într-un loc sigur. Merge și în aplicațiile de telefon.")
                        div("butoane2") { bt("Descarcă o copie", "download") { Export.copie(S.evidenta!!) }; e("label", "bt s fisier2") { simbol("restore"); t("span", null, "Restaurează"); e("input", null, "type" to "file", "accept" to ".json,application/json") { la("change") { ev -> val i = ev.target as HTMLInputElement; i.files?.item(0)?.let(::restaureaza); i.value = "" } } } }
                        faraOperatiune() }
    /** Rămase după o copie restaurată: operațiunile lor nu mai sunt în registru, dar actele nu se pierd fără să știe omul. */
    private fun Fel.faraOperatiune() { val r = S.evidenta!!.registru; val l = S.documente.filter { r.cu(it) == null }.sorted(); if (l.isEmpty() || S.previzualizare) return
        div("ramase5") { t("b", null, if (l.size == 1) "Un document fără operațiune" else "${numarat(l.size, "", "documente")} fără operațiune"); t("p", null, "Operațiunile lor nu mai sunt în registru. Deschide-le și păstrează ce îți trebuie, apoi șterge-le.")
            l.forEachIndexed { i, id -> div { t("span", null, "Documentul ${i + 1}"); bt("Vezi", "attach_file", eticheta = "Vezi documentul ${i + 1}") { Export.document(id) }; bt("Șterge", "delete", "r", eticheta = "Șterge documentul ${i + 1}") { confirma("Ștergi documentul?", "Nu se poate recupera.", "Șterge") { S.fa { S.stergeDocument(id) } } } } } } }

    // ---- pe telefon
    override val areJos get() = parte == null || parte == "activitate" || parte == "situatie"
    override fun Fel.jos() { bt("Salvează", "check", "p lat", activ = schimbat) { salveaza() } }
    override fun Fel.continut() {
        when (parte) {
            "activitate" -> { activitatea(); if (!laNorma) cart("Pierderi din anii trecuți") { pierderile() }; nota("Pentru neplătitori de TVA, fără angajați.") }
            "situatie" -> { cart("Salariul tău") { salariile() }; situatia() }
            "copie" -> copia()
            // Fereastra îngustată cu setări nesalvate: rămân toate, cu butonul de salvare.
            null -> { activitatea(); cart("Salarii și pierderi") { salariile(); pierderile() }; situatia() }
            else -> { cereDispozitivele()
                cart { val l = dispozitive; if (l == null) t("p", "liniste", if (cerute && !S.previzualizare) "Se caută dispozitivele…" else "Aici apar telefoanele și browserele tale.") else for (d in l) { val eu = d.text("acesta") == "true"; val n = d.text("nume"); rt(n, if (eu) "acum" else ziua(d.text("folosita").toLong()), simbol = if (Regex("iPhone|Android|telefon", RegexOption.IGNORE_CASE).containsMatchIn(n)) "phone_android" else "computer", fel = if (eu) "" else "n", dreapta = if (eu) ({ et("aici", "v") }) else null) } }
                bt("Ieși de pe celelalte", "logout") { iesiDePeste() }; nota("Dacă ai pierdut un telefon, apasă mai sus. Aici rămâi conectat.") }
        }
    }
}

class StergeEcran : Ecran() {
    override val titlu = "Șterge contul"
    override val inapoi get() = if (S.acces) "setari" else "acasa"
    private var inteles = false; private var cerute = false
    override fun Fel.continutPc() {
        // Pe un cont închis nu știm încă dacă are facturi făcute aici. Fără răspuns, spunem oricum.
        if (!cerute) { cerute = true; if (S.facturare == null && !S.previzualizare) S.lucru.launch { try { S.iaFacturare(); deseneaza() } catch (e: Throwable) { } } }
        val e = S.evidenta!!; val s = S.cont!!; val n = e.registru.operatiuni.size
        e("section", "cart stergere") { t("p", "mare2", "Se șterg definitiv, de peste tot:")
            e("ul") { t("li", null, "registrul, cu ${if (n == 1) "o operațiune" else if (n % 100 in 1..19 || n == 0) "$n operațiuni" else "$n de operațiuni"}"); t("li", null, "documentele și pozele atașate" + S.documente.size.let { if (it > 0) ", $it la număr" else "" }); if (S.facturare?.gata == true) t("li", null, "facturile făcute aici, clienții și produsele") else if (S.facturare == null && !S.previzualizare) t("li", null, "facturile făcute aici, dacă ai"); t("li", null, "contul ${s.email}" + if (!s.apple) " și abonamentul, care se oprește pe loc" else if (S.acces) " și accesul rămas din abonament" else "") }
            if (s.apple && !s.seOpreste) div("atent") { simbol("warning"); div { t("b", null, AppStore.STERGERE_TITLU); t("p", null, AppStore.STERGERE) } }
            div("atent") { simbol("warning"); t("span", null, "Actele contabile trebuie păstrate mai mulți ani, chiar dacă nu mai folosești aplicația. Descarcă întâi o copie și PDF-urile facturilor.") }; div { bt("Descarcă o copie", "download") { Export.copie(e) } }
            e("label", "bifa") { e("input", null, "type" to "checkbox") { nod.bifat = inteles; la("change") { inteles = (it.target as HTMLInputElement).checked } }; t("span", null, "Am înțeles că nu se mai pot recupera") }
            if (pc) div("butoane2") { bt("Șterge tot", "delete_forever", "x", activ = inteles) { stergeTot() }; bt("Renunță", href = "setari") }; t("small", null, "Facturile din contul tău Oblio nu sunt atinse.")
        }
    }
    private fun stergeTot() = S.fa { Server.brut("DELETE", "/cont"); anuntaIesirea(); reincarca("Contul și datele au fost șterse"); awaitCancellation() }
    // ---- pe telefon
    override val areJos get() = true
    override fun Fel.jos() { bt("Renunță", null, "s", if (S.acces) "setari" else "acasa"); bt("Șterge tot", "delete_forever", "x", activ = inteles) { stergeTot() } }
    override fun Fel.continut() { continutPc() }
}

/** Un rând care se bifează; textul deschide detaliile sau schimbă și el bifa. */
private fun Fel.randAles(nume: String, detaliu: String, suma: String, ales: Boolean, sePoate: Boolean, cheie: String, plus: Boolean = false, bifa: () -> Unit, apasa: (() -> Unit)? = null, jos: (Fel.() -> Unit)? = null) = div("rt bifabil" + if (sePoate) "" else " oprit2", cheie = cheie) {
    e("input", null, "type" to "checkbox", "aria-label" to "Alege $nume, $suma", "disabled" to if (sePoate) null else "") { nod.bifat = ales; la("change") { bifa() } }
    e(if (sePoate) "button" else "div", "text", "type" to if (sePoate) "button" else null) { t("b", null, nume); t("small", null, detaliu); if (jos != null) div("sub3", f = jos); if (sePoate) apasa(apasa ?: bifa) }
    t("b", "nr2" + if (plus) " plus" else "", suma)
}

class OblioEcran : Ecran() {
    override val titlu = "Import din Oblio"
    override val inapoi = "registru"
    private var email = ""; private var cheie = ""
    private var firme = emptyList<FirmaOblio>()
    /** Anul ales; 0 înseamnă toți. */ private var an = 0
    private var gasite = if (S.noiOblio != null) S.facturi else null
    // Deschis din anunț: se văd toate, dar bifate sunt doar cele anunțate.
    private var rezultat = S.noiOblio?.let { n -> gasite?.let { citeste(it) } ?: n }
    private var alese = S.noiOblio?.noi?.map { it.id }?.toSet().orEmpty()
    private fun citeste(f: List<FacturaOblio>) = ImportOblio.din(f, S.evidenta!!.registru, if (an == 0) ImportOblio.ani(S.azi) else an..an, S.azi)
    private fun arata(f: List<FacturaOblio>) { val r = citeste(f); rezultat = r; alese = r.noi.map { it.id }.toSet() }
    private val cauta get() = if (an == 0) "Caută toate încasările" else "Caută încasările din $an"
    private fun Fel.aniiOblio() = segmente(an, ImportOblio.ani(S.azi).map { it to "$it" } + (0 to "Toate"), "Anul") { an = it; gasite?.let(::arata) }
    private var cautata = false
    private suspend fun tine(f: FirmaOblio) { Server.cere("POST", "/oblio/conecteaza", corp("email" to email.trim(), "cheie" to cheie.trim(), "cif" to f.cif, "company" to f.company)); S.firmaOblio = f; cheie = ""; firme = emptyList(); try { S.reiaFacturi() } catch (_: EroareCuMesaj) { }; aduOdataDinOblio() }
    override fun Fel.actiuni() { if (S.firmaOblio != null && rezultat != null) ib("refresh", "Caută din nou", activ = !S.lucreaza) { cautaIncasari() } }
    private fun importa(r: ImportOblio) = S.fa { val a = r.propuneri.filter { it.id in alese }; val adus = S.adu("o încasare", "încasări") { it.importa(a) }; S.noiOblio = null; S.spune(adus?.first ?: "Erau deja în registru")
        // Registrul se deschide pe luna celei mai noi, nu pe cea de acum, care poate fi goală.
        val noi = a.map { it.id }.toSet(); val o = S.evidenta!!.registru.operatiuni.filter { it.sursa in noi }.maxWithOrNull(compareBy({ it.data }, { it.id })); S.salvata = o?.id; gataEcran(o?.let { "registru/${it.data.an * 12 + it.data.luna - 1}" } ?: "registru") }
    private fun cautaIncasari() = S.fa { rezultat = null; gasite = null; alese = emptySet(); val f = S.facturiOblio(ImportOblio.ani(S.azi).first); gasite = f; arata(f) }
    private fun conecteaza() = S.fa {
        val t = Server.brut("POST", "/oblio/firme", corp("email" to email.trim(), "cheie" to cheie.trim()).toString()).text().await()
        val f = try { FacturaOblio.firme(t) } catch (_: Exception) { throw EroareCuMesaj("Oblio a trimis un răspuns pe care aplicația nu îl înțelege.") }
        if (f.isEmpty()) throw EroareCuMesaj("Contul Oblio nu are nicio firmă.")
        if (f.size == 1) tine(f[0]) else firme = f
    }
    private fun deconecteaza() = confirma("Deconectezi Oblio?", "Cheia se șterge din acest browser. Încasările importate rămân în registru.", "Deconectează") { S.fa { Server.brut("POST", "/oblio/deconecteaza"); S.uitaOblio(); rezultat = null; gasite = null; alese = emptySet() } }

    // ---- pe calculator
    override val sub get() = "Aduce doar ce ți s-a plătit deja."
    override fun Fel.actiuniPc() { if (S.firmaOblio != null) { bt(if (rezultat == null) cauta else "Caută din nou", "refresh", if (rezultat == null) "p" else "s") { cautaIncasari() }; rezultat?.let { r -> bt("Importă ${alese.size}", "check", "p", activ = alese.isNotEmpty()) { importa(r) } } } }
    override fun Fel.continutPc() {
        if (!cautata) { cautata = true; if (S.firmaOblio == null) S.fa { S.iaFirmaOblio() } }
        val x = S.firmaOblio; val r = rezultat
        if (x != null) div("ani-oblio") { aniiOblio() }
        doua2("", {
            if (x == null && firme.isNotEmpty()) cart("Alege firma") { tabel("Firmele din Oblio", listOf(Col("Firma", 60), Col("CIF", 40))) { for (f in firme) rd(f.cif, apasa = { S.fa { tine(f) } }) { nume(f.company) { S.fa { tine(f) } }; c(f.cif) } } }
            else if (x == null) paza()
            else if (r == null) cart { gol("download", cauta, "Ce e deja în registru nu se dublează. Fiecare încasare intră în anul în care ai primit banii, nu la data facturii.") }
            else if (r.propuneri.isEmpty()) cart { gol("inbox", "Nicio încasare găsită", if (r.faraDetalii) "Oblio nu a trimis nicio încasare. Verifică în Oblio dacă facturile sunt marcate ca încasate." else if (an == 0) "Nu ai încasări în ultimii trei ani." else "Nu există încasări pentru $an.") }
            else { cart(if (an == 0) "Încasări găsite" else "Încasări găsite în $an") {
                tabel("Încasări din Oblio", listOf(Col("", 6), Col("Încasată", 12), Col("Client", 28), Col("Factura", 13), Col("Mod", 11), Col("Stare", 18), Col("Lei", 12, true))) { for (p in r.propuneri) { val bif = { alese = if (p.id in alese) alese - p.id else alese + p.id }
                    rd(p.id, if (p.sePoateAlege) null else "oprit2", if (p.sePoateAlege) bif else null) { cel { e("input", null, "type" to "checkbox", "aria-label" to "Alege ${p.client}, ${p.suma.text}", "disabled" to if (p.sePoateAlege) null else "") { nod.bifat = p.id in alese; la("change") { bif() } } }; c(scurta(p.data), "nw"); c(p.client, "tare"); c(p.document); c(if (p.mod == Mod.numerar) "Numerar" else "Bancă"); cel { stareEt(p) }; cd(p.suma.text, "g") } } }
                div("total2") { t("span", null, if (alese.size == 1) "De importat, o încasare" else "De importat, ${alese.size} încasări"); t("b", "nr2", r.propuneri.filter { it.id in alese }.totalDe { it.suma }.text) } }
                noteImport(r) }
        }, {
            if (x == null) leaga()
            else cart(null, "fisa") { div("facut") { simbol("check_circle"); div { t("b", null, "Oblio e conectat") } }; perechi(listOf("Firma" to x.company, "CIF" to x.cif)); div("butoane2 plin2") { bt("Facturile tale", "description", "s", "facturi"); bt("Deconectează Oblio", "link_off", "r") { deconecteaza() } } }
            nota("Aici apar doar facturile emise de tine în Oblio. Autofacturile, alte încasări și cheltuielile le adaugi manual.")
        })
    }
    private fun Fel.stareEt(p: PropunereImport) = et(when (p.stare) { PropunereImport.Stare.noua -> if (p.id in alese) "Se importă" else "Nou"; PropunereImport.Stare.importata -> "Deja în registru"; PropunereImport.Stare.posibilDublu -> "Seamănă cu alta"; PropunereImport.Stare.stornata -> "Stornată"; PropunereImport.Stare.lunaInchisa -> "Lună închisă"; PropunereImport.Stare.valuta -> "În ${p.moneda}"; PropunereImport.Stare.negativa -> "Cu minus" }, if (p.stare == PropunereImport.Stare.noua) "b" else if (p.stare == PropunereImport.Stare.posibilDublu) "a" else "n")
    private fun Fel.leaga() = cart("Leagă contul Oblio") { t("p", null, "Cheia o găsești în Oblio, la Setări, Date cont. Nu este parola ta."); div("campuri unu") { campText("Emailul din Oblio", email, "email") { email = it }; campText("Cheia secretă API", cheie, "password", "autocomplete" to "new-password") { cheie = it }; bt("Conectează", "check", "p", activ = email.isNotBlank() && cheie.isNotBlank()) { conecteaza() } } }
    private fun Fel.paza() = cart("Cum e protejată cheia") { pasi2(listOf(Triple("Se păstrează doar în acest browser", "Pagina nu o poate citi.", true), Triple("Trece criptat prin serverul nostru", "Ajunge la oblio.eu și nu se salvează la noi.", true), Triple("Nimic fără să apeși tu", "Nimic nu se emite și nu se schimbă în Oblio singur.", true), Triple("Se șterge când ieși din cont", "Cheia Oblio dă acces la tot contul. Dacă o pierzi din mână, resetează parola Oblio și cheia se schimbă.", true))) }
    private fun Fel.noteImport(r: ImportOblio) {
                if (r.neincasate > 0) nota("Facturi neîncasate: ${r.neincasate}. Nu intră la venit până nu sunt plătite."); if (r.necitite > 0) nota("Încasări fără dată sau sumă corectă: ${r.necitite}. Adaugă-le manual.")
                nota("Cele în valută, cu minus sau care seamănă cu alta se verifică și se adaugă manual, în lei la cursul BNR.")
    }

    // ---- pe telefon
    override val areJos get() = S.firmaOblio != null && rezultat?.propuneri?.isEmpty() != true
    override fun Fel.jos() { val r = rezultat; if (r == null) bt(cauta, "search", "p lat") { cautaIncasari() } else bt("Importă ${numarat(alese.size, "o încasare", "încasări")}", "check", "p lat", activ = alese.isNotEmpty()) { importa(r) } }
    override fun Fel.continut() {
        if (!cautata) { cautata = true; if (S.firmaOblio == null) S.fa { S.iaFirmaOblio() } }
        val x = S.firmaOblio; val r = rezultat
        if (x == null) { if (firme.isNotEmpty()) cart("Alege firma") { for (f in firme) rt(f.company, "CIF ${f.cif}", simbol = "business", sageata = true) { S.fa { tine(f) } } } else { leaga(); paza() }; return }
        aniiOblio()
        if (r == null) cart { gol("download", cauta, "Ce e deja în registru nu se dublează. Fiecare încasare intră în anul în care ai primit banii, nu la data facturii.") }
        else if (r.propuneri.isEmpty()) cart { gol("inbox", "Nicio încasare găsită", if (r.faraDetalii) "Oblio nu a trimis nicio încasare. Verifică în Oblio dacă facturile sunt marcate ca încasate." else if (an == 0) "Nu ai încasări în ultimii trei ani." else "Nu există încasări pentru $an.") }
        else cart { for (p in r.propuneri) randAles(p.client, "${scurta(p.data)}, ${p.document}, ${if (p.mod == Mod.numerar) "numerar" else "prin bancă"}", p.suma.text, p.id in alese, p.sePoateAlege, p.id, bifa = { alese = if (p.id in alese) alese - p.id else alese + p.id }, jos = if (p.stare == PropunereImport.Stare.noua) null else ({ stareEt(p) }))
            div("total2") { t("span", null, "De importat"); t("b", "nr2", r.propuneri.filter { it.id in alese }.totalDe { it.suma }.text) } }
        cart { rt("Oblio e conectat", "${x.company}, CIF ${x.cif}", stanga = { e("span", "patrat mic3 verde") { simbol("verified_user") } }); div("butoane2 plin2") { bt("Deconectează", "link_off", "r", eticheta = "Deconectează Oblio") { deconecteaza() } } }
        if (r != null && r.propuneri.isNotEmpty()) noteImport(r); nota("Vine doar ce ți s-a plătit, la data încasării. Autofacturile, alte încasări și cheltuielile le adaugi manual.")
    }
}

class ExtrasEcran : Ecran() {
    override val titlu = "Extras bancar"
    override val inapoi = "registru"
    private var propuneri = emptyList<PropunereExtras>()
    private var alese = emptySet<String>()
    override val schimbat get() = propuneri.isNotEmpty() && alese.isNotEmpty()
    override fun Fel.actiuni() { if (propuneri.isNotEmpty()) bFisier("Alt extras", "upload_file", "g doar-text", "", f = ::citeste) }

    // ---- pe calculator
    override val sub get() = if (propuneri.isEmpty()) "CSV, CAMT.053 (XML) sau MT940, din internet banking." else "Bifează ce intră în registru. Rândurile portocalii au nevoie de tine."
    private var fisier = ""
    override fun Fel.actiuniPc() { if (propuneri.isNotEmpty()) bt("Importă ${alese.size}", "check", "p", activ = alese.isNotEmpty()) { importa() } }
    private fun importa() = S.fa { val a = propuneri.filter { it.id in alese }; val adus = S.adu("o mișcare", "mișcări") { it.importaExtras(a) }; S.marcheazaToate(IncasareOblio.din(a)); val z = a.maxOf { it.linie.data }; S.spune(adus?.first ?: "Erau deja în registru"); S.salvata = adus?.second?.id; gataEcran("registru/${z.an * 12 + z.luna - 1}") }
    override fun Fel.continutPc() {
        if (propuneri.isEmpty()) { doua2("", { zona("Trage aici extrasul bancar", "CSV, CAMT.053 (XML) sau MT940. Le descarci din internet banking, de la Extrase sau Export. Fișierul se citește în browser și nu pleacă nicăieri.", "Alege fișierul", "", "inalta", ::citeste) }, { cart("Cum funcționează") { pasi2(listOf(Triple("Categoria se pune singură", "La plățile pe care le recunoaște aplicația.", false), Triple("Nimic de două ori", "Ce ai deja din Oblio sau scris de mână nu se dublează.", false), Triple("Tu confirmi", "Nimic nu intră în registru fără bifa ta.", false))) } }); return }
        fun pune(n: PropunereExtras) { propuneri = propuneri.map { if (it.id == n.id) n else it } }
        val noi = propuneri.filter { it.stare == PropunereExtras.Stare.noua }; val restul = propuneri.filter { it.stare != PropunereExtras.Stare.noua }; 
        doua2("", {
            cart { tabel("Mișcările din extras", listOf(Col("", 6), Col("Data", 10), Col("Cine", 32), Col("Ce este", 36), Col("Suma, lei", 16, true))) { for (p in noi.sortedByDescending { neclara(it) } + restul) { val bif = { if (p.id in alese) alese = alese - p.id else if (p.estePlata && p.categorie == Categorie.altele) deschide(p.id) else alese = alese + p.id }
                rd(p.id, if (!p.sePoateAlege) "oprit2" else if (neclara(p)) "atent2" else null) {
                    cel { e("input", null, "type" to "checkbox", "aria-label" to "Alege ${p.nume}, ${if (p.estePlata) "−" else "+"}${p.linie.suma.abs.text}", "disabled" to if (p.sePoateAlege) null else "") { nod.bifat = p.id in alese; la("change") { bif() } } }
                    c("${p.linie.data.zi} ${p.linie.data.lunaScurta}", "nw"); if (p.sePoateAlege) nume(p.nume, p.linie.detalii.ifEmpty { null }) { deschide(p.id) } else nume(p.nume, p.linie.detalii.ifEmpty { null })
                    cel { when { p.stare == PropunereExtras.Stare.inRegistru -> et("Deja în registru"); p.stare == PropunereExtras.Stare.seamana -> et("Pare să fie deja în registru", "a"); p.stare == PropunereExtras.Stare.lunaInchisa -> et("Luna este închisă"); p.stare == PropunereExtras.Stare.valuta -> et("În ${p.linie.moneda}, adaug-o manual în lei"); p.seLeaga -> et("Plătește factura ${p.factura!!.document}", "b")
                        p.estePlata -> { val nec = neclara(p); val opt = (if (nec) listOf<Pair<Categorie?, String>>(null to "Alege categoria") else emptyList()) + Categorie.entries.map { it to it.nume }; alegere("Categoria pentru ${p.nume}", if (nec) null else p.categorie, opt) { k -> if (k != null) { pune(p.copy(categorie = k)); alese = alese + p.id } }.atribute["class"] = "camp ascunsa" }
                        else -> { val nec = neclara(p); alegere("Ce este ${p.nume}", if (nec) null else p.esteVenit, (if (nec) listOf<Pair<Boolean?, String>>(null to "Alege ce este") else emptyList()) + listOf(true to "Venit din activitate", false to "Bani puși de tine")) { v -> if (v != null) { pune(p.copy(esteVenit = v)); alese = alese + p.id } }.atribute["class"] = "camp ascunsa" } } }
                    cd((if (p.estePlata) "−" else "+") + p.linie.suma.abs.text, if (p.estePlata) "g" else "g plus")
                } } } }
            nota("Alege o dată categoria. Data viitoare, pentru același partener, o pune singură. Apasă pe nume pentru procent, furnizor străin sau factura plătită.")
        }, {
            cart(null, "fisa") { div("cap3") { e("span", "patrat") { simbol("account_balance") }; div { t("h2", "scurt3", fisier); val z = propuneri.map { it.linie.data }; t("p", null, "${z.min().text} – ${z.max().text}") } }
                perechi(listOf("Mișcări găsite" to "${propuneri.size}", "Intră în registru" to "${alese.size}", "De lămurit" to "${noi.count { neclara(it) }}", "Nu intră" to "${restul.size}"))
                div("butoane2 plin2") { e("label", "bt s fisier2") { simbol("upload_file"); t("span", null, "Alt extras"); e("input", null, "type" to "file") { la("change") { ev -> val i = ev.target as HTMLInputElement; i.files?.item(0)?.let(::citeste); i.value = "" } } } } }
            cart("Bifate acum") { val a = propuneri.filter { it.id in alese }; perechi(listOf("Încasări" to a.filter { !it.estePlata }.totalDe { it.linie.suma.abs }.text, "Plăți" to a.filter { it.estePlata }.totalDe { it.linie.suma.abs }.text)) }
        })
    }
    private fun citeste(f: File) = S.fa { fisier = f.name
        val t = window.asDynamic().tincontText(f).unsafeCast<Promise<String?>>().await() ?: throw EroareExtras(true)
        val l = ExtrasBancar.citeste(t)
        // Fără Oblio sau fără internet, extrasul merge ca înainte, doar că nu leagă facturile.
        if (S.proprii == null) try { S.iaFacturare(); S.reiaProprii() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { }
        if (S.firmaOblio != null && S.facturi == null) try { S.reiaFacturi() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { }
        propuneri = ReguliExtras.propuneri(l, S.evidenta!!, S.deIncasat)
        alese = propuneri.filter { it.stare == PropunereExtras.Stare.noua && it.sigura }.map { it.id }.toSet()
    }
    private fun neclara(p: PropunereExtras) = p.stare == PropunereExtras.Stare.noua && !p.sigura && !p.seLeaga && p.id !in alese && (!p.estePlata || p.categorie == Categorie.altele)
    private fun facturile(p: PropunereExtras) = S.deIncasat.filter { it.inLei && it.dinRegistru == null && it.rest >= p.linie.suma && propuneri.none { x -> x.id != p.id && x.factura?.id == it.id } }
    private val atinse = mutableSetOf<String>()
    /** La normă cheltuielile nu scad taxele, deci nu se spune cât se scade. */
    private fun laNorma(p: PropunereExtras) = S.evidenta!!.regim(p.linie.data.an) == Regim.norma
    private fun explicatia(p: PropunereExtras) = if (laNorma(p)) "La normă, cheltuielile nu scad taxele." else p.categorie.explicatie(p.linie.suma.abs)
    private fun deschide(id: String) {
        fun p() = propuneri.first { it.id == id }
        fun pune(n: PropunereExtras) { propuneri = propuneri.map { if (it.id == id) n else it } }
        if (!pc) { foaie(null) { val p = p(); val sus = SUS.firstOrNull { it.first == p.categorie } != null
            div("cap5 cu-suma") { div { t("h2", null, p.nume); t("p", null, listOf(p.linie.data.text, p.linie.detalii).filter { it.isNotEmpty() }.joinToString(", ")) }; div("suma3") { +(if (p.estePlata) "−" else "+"); sumaMare(p.linie.suma.abs, "m24") } }
            if (p.estePlata) { for ((c, i) in SUS) alegereMare(c.nume, if (laNorma(p)) null else when { c == Categorie.retragere -> "Nu se scade"; c == Categorie.auto -> "Se scade jumătate"; c.cereProcent -> "Alegi cât e pentru activitate"; else -> "Se scade tot" }, c == p.categorie && p.id in atinse, i) { atinse += id; pune(p().copy(categorie = c)) }
                div("campuri unu fara") { alegere("Altă categorie", if (sus) null else p.categorie, (if (sus) listOf<Pair<Categorie?, String>>(null to "Alege din toate") else emptyList()) + Categorie.entries.map { it to it.nume }) { k -> if (k != null) { atinse += id; pune(p().copy(categorie = k)) } }; if (p.origine != Origine.romania || p.categorie == Categorie.software || p.categorie == Categorie.publicitate) alegere("Furnizor din", p.origine, ORIGINI) { pune(p().copy(origine = it)) } }
                if (p.categorie.cereProcent && !laNorma(p)) pas("Pentru activitate: ${p.procent}%", p.procent, 0..100, 5) { pune(p().copy(procent = it)) }; nota(explicatia(p)) }
            else { alegereMare("Venit din activitate", "Se impozitează", p.esteVenit, "download") { pune(p().copy(esteVenit = true)) }; alegereMare("Bani puși de tine", "Sau un împrumut. Nu se impozitează", !p.esteVenit, "account_circle") { pune(p().copy(esteVenit = false)) }; val f = facturile(p)
                if (p.esteVenit && f.isNotEmpty()) div("campuri unu fara") { alegere("Factura plătită", p.factura?.id, listOf<Pair<String?, String>>(null to "Niciuna") + f.map { it.id to "${it.document}, ${it.client}, ${it.rest.text} lei" }) { v -> pune(p().copy(factura = f.firstOrNull { it.id == v })) } } }
            bt("Gata", null, "p lat") { alese = alese + id; inchideFoaia() } }; return }
        S.dialog = Dialog(null, buton = "Gata", da = { alese = alese + id }) {
            val p = p()
            grup { randSuma(p.nume, p.linie.suma.abs.text, p.linie.detalii.ifEmpty { null }, tare = true) }
            if (p.estePlata) grup(subsol = explicatia(p)) {
                alegere("Categorie", p.categorie, Categorie.entries.map { it to it.nume }) { pune(p().copy(categorie = it)) }
                if (p.categorie.cereProcent && !laNorma(p)) pas("Pentru activitate: ${p.procent}%", p.procent, 0..100, 5) { pune(p().copy(procent = it)) }
                alegere("Furnizor din", p.origine, ORIGINI) { pune(p().copy(origine = it)) }
            } else {
                grup(subsol = "Oprește pentru bani puși de tine sau împrumuturi.") { comutator("Este venit din activitate", p.esteVenit) { pune(p().copy(esteVenit = it)) } }
                val f = facturile(p)
                if (p.esteVenit && f.isNotEmpty()) grup(subsol = "Încasarea ia numărul facturii și se marchează în Oblio.") { alegere("Factura plătită", p.factura?.id, listOf<Pair<String?, String>>(null to "Niciuna") + f.map { it.id to "${it.document}, ${it.client}, ${it.rest.text} lei" }) { v -> pune(p().copy(factura = f.firstOrNull { it.id == v })) } }
            }
        }
    }
    // ---- pe telefon
    override val subTel get() = if (propuneri.isEmpty()) null else propuneri.map { it.linie.data }.let { "$fisier, ${scurta(it.min())} – ${scurta(it.max())}" }
    override val areJos get() = propuneri.isNotEmpty()
    override fun Fel.jos() { bt("Importă ${numarat(alese.size, "o mișcare", "mișcări")}", "check", "p lat", activ = alese.isNotEmpty()) { importa() } }
    override fun Fel.continut() {
        if (propuneri.isEmpty()) {
            cart { gol("account_balance", "Alege extrasul bancar", "CSV, CAMT.053 (XML) sau MT940. Le descarci din internet banking, de la Extrase sau Export."); div("mijloc") { bFisier("Alege fișierul", "upload_file", "o", "", f = ::citeste) } }
            cart("Cum funcționează") { pasi2(listOf(Triple("Categoria se pune singură", "La plățile pe care le recunoaște aplicația.", false), Triple("Nimic de două ori", "Ce ai deja din Oblio sau scris de mână nu se dublează.", false), Triple("Tu confirmi", "Nimic nu intră în registru fără bifa ta.", false))) }
            nota("Fișierul se citește pe telefonul tău și nu pleacă nicăieri."); return
        }
        fun Fel.rand(p: PropunereExtras) { val nec = neclara(p); randAles(p.nume, listOf(scurta(p.linie.data), p.linie.detalii).filter { it.isNotEmpty() }.joinToString(", "), (if (p.estePlata) "−" else "+") + p.linie.suma.abs.text, p.id in alese, p.sePoateAlege, p.id, !p.estePlata, { if (p.id in alese) alese = alese - p.id else if (nec && p.estePlata) deschide(p.id) else alese = alese + p.id }, { deschide(p.id) }) {
            when (p.stare) { PropunereExtras.Stare.noua -> if (nec) e("span", "cere4") { +(if (p.estePlata) "Alege categoria" else "Alege ce este"); simbol("chevron_right", "s mic") } else if (p.seLeaga) et("Plătește ${p.factura!!.document}", "b") else et(if (!p.estePlata) (if (p.esteVenit) "Venit" else "Bani puși de tine") else p.categorie.nume + if (laNorma(p)) "" else if (p.categorie.cereProcent && p.procent < 100) ", ${p.procent}%" else if (p.categorie == Categorie.auto) ", 50%" else "")
                PropunereExtras.Stare.inRegistru -> et("Deja în registru"); PropunereExtras.Stare.seamana -> et("Pare să fie deja în registru", "a"); PropunereExtras.Stare.lunaInchisa -> et("Luna este închisă"); PropunereExtras.Stare.valuta -> et("În ${p.linie.moneda}, adaug-o manual în lei") } } }
        val (noi, restul) = propuneri.partition { it.stare == PropunereExtras.Stare.noua }; val (neclare, stiute) = noi.partition { neclara(it) }
        fun Fel.n(v: Int, t: String, c: String) = div("cifra $c") { t("b", "sumamare m28", "$v"); t("span", null, t) }
        div("doua4") { n(stiute.size, if (stiute.size == 1) "recunoscută" else "recunoscute", "albastru"); if (neclare.isNotEmpty()) n(neclare.size, if (neclare.size == 1) "are nevoie de tine" else "au nevoie de tine", "oranj") }
        if (neclare.isNotEmpty()) cart("Spune ce sunt") { neclare.forEach { rand(it) } }; if (stiute.isNotEmpty()) cart("Recunoscute") { stiute.forEach { rand(it) } }; if (restul.isNotEmpty()) cart("Nu intră") { restul.forEach { rand(it) } }
        nota("Alegi o dată. Data viitoare, pentru același partener, o pune singură.")
    }
}
