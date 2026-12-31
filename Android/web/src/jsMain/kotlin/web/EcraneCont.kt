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
    Server.cere("POST", "/intra", corp("email" to e.trim(), "cod" to c, "dispozitiv" to "Browser"))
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

fun Fel.intrare() = div("alb") {
    dinLink?.let { (e, c) -> div("foaie") {
        logo(); t("h1", null, "Intri în contul acesta?"); t("p", "mare2", e.trim()); t("p", null, "Mesajul nu a fost cerut din acest browser. Continuă doar dacă adresa e a ta: ce adaugi aici se salvează în contul ei.")
        butonMare("Da, e contul meu") { S.fa { try { intraCuCod(e, c) } catch (x: Refuz) { dinLink = null; throw x } } }
        e("button", "text2", "type" to "button") { +"Nu, intru cu altă adresă"; apasa { dinLink = null; deseneaza() } }
    }; return@div }
    if (trimis) { div("foaie") {
        logo(); t("h1", null, "Verifică emailul"); t("p", "mare2", "Ți-am trimis un mesaj la ${email.trim()}. Apasă butonul din el sau scrie aici codul.")
        campText("Codul din email", cod, "text", "inputmode" to "numeric", "autocomplete" to "one-time-code", "maxlength" to "7") { v -> cod = v.filter { it.isDigit() }.take(6); if (cod.length == 6) S.fa { try { intraCuCod(email, cod) } catch (e: Refuz) { cod = ""; throw e } } }
        butonMare("Intră", cod.length == 6) { S.fa { intraCuCod(email, cod) } }
        t("p", null, "Nu îl vezi? Caută și în Spam.")
        e("button", "text2", "type" to "button") { +"Schimbă adresa sau cere alt mesaj"; apasa { trimis = false; cod = "" } }
    }; return@div }
    div("foaie") {
        t("h1", null, "").apply { copii.clear(); Fel(this).e("a", "casa", "href" to "/", "title" to "Pagina principală") { logo(); +"ȚinCont" } }; t("p", "mare2", "Îți ții singur evidența, iar aplicația îți spune ce ai de făcut.")
        div("google") { nod.strain = true; nod.aparut = { el -> window.asDynamic().tincontGoogle(el, { bilet: String -> S.fa {
            Server.cere("POST", "/google", corp("bilet" to bilet, "dispozitiv" to "Browser"))
            uitaEcranul(); S.improspateaza()
            if (S.evidenta != null) S.spune("Bine ai revenit"); S.pornesteOblio()
        } }, { S.eroare = "Intrarea cu Google nu s-a încărcat. Oprește blocarea de reclame pentru acest site sau verifică internetul, apoi reîncarcă pagina."; deseneaza() }) } }
        if (cuEmail == null) { cuEmail = false; S.lucru.launch { cuEmail = try { Json.parseToJsonElement(window.fetch("/api/").await().text().await()).jsonObject["email"]?.jsonPrimitive?.booleanOrNull == true } catch (_: Throwable) { null }; if (cuEmail == true) deseneaza() } }
        if (cuEmail == true) {
        div("sau") { t("span", null, "sau") }
        campText("Emailul tău", email, "email", "autocomplete" to "email", "placeholder" to "nume@exemplu.ro") { email = it }
        butonMare("Continuă cu emailul", '@' in email && '.' in email.substringAfter('@')) { S.fa { Server.cere("POST", "/cod", corp("email" to email.trim(), "buton" to "da")); tineCodul(email); cod = ""; trimis = true } }
        }
        t("p", null, "Fără parolă. Contul se face singur la prima intrare.")
        t("p", null, "Primele 24 de ore sunt gratuite: pui cardul, dar plătești 0 lei și poți opri oricând. Folosești același cont și aceleași date ca în aplicația de pe telefon.")
        t("p", null, "Pe un calculator care nu este al tău, ieși din cont la final.")
        e("p") { e("a", null, "href" to "/confidentialitate") { +"Confidențialitate" }; +"   "; e("a", null, "href" to "/termeni") { +"Termeni" } }
    }
}

private var pas = 0
private var cui = ""
private var gasita: FirmaGasita? = null
private var deMana = false
private suspend fun cautaFirma(cui: String) = FirmaGasita.dinJson(Server.brut("POST", "/firma", corp("cui" to cui).toString()).text().await())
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
        div("trepte", "role" to "img", "aria-label" to "Pasul ${pas + 1} din 3") { repeat(3) { div(if (it <= pas) "da" else null) } }
        when (pas) {
            0 -> if (!deMana && gasita == null) {
                t("h1", null, "Care e CUI-ul tău?"); t("p", null, "Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.")
                campText("CUI", cui, "text", "inputmode" to "numeric", "maxlength" to "14") { cui = it }
                e("button", "text2", "type" to "button") { +"Completez singur"; apasa { deMana = true } }
            } else if (!deMana) gasita!!.let { g ->
                t("h1", null, if (g.potrivit) "Asta e activitatea ta?" else "Nu e pentru acest CUI")
                div("firma") { t("b", null, g.nume); for ((k, v) in g.randuri) div { t("span", null, k); t("span", null, v) } }
                g.mesaj?.let { t("p", "atentie", it) }
                if (g.potrivit && g.forma == null) { t("p", null, "ANAF nu spune ce formă ai. Alege tu:"); for (f in Forma.entries) optiune(f.nume, f.explicatie, forma == f) { forma = f; if (!f.poateNorma) regim = Regim.real } }
                // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
                if (!g.potrivit && S.abonare == StareAbonament.proba) {
                    if (S.cont!!.seOpreste) t("p", null, "Abonamentul este oprit. Nu se ia niciun ban.")
                    else { t("p", null, "Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic."); e("button", "text2", "type" to "button") { +"Oprește abonamentul"; apasa { S.fa { S.pune(Server.cere("POST", "/opreste")) } } } }
                }
                div("doua") {
                    e("button", "text2", "type" to "button") { +"Alt CUI"; apasa { gasita = null; cui = "" } }
                    if (g.potrivit) e("button", "text2", "type" to "button") { +"Completez singur"; apasa { deMana = true; nume = g.nume } }
                }
            } else {
                t("h1", null, "Ce formă ai?"); t("p", null, "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                campText("Numele activității", nume) { nume = it }
                for (f in Forma.entries) optiune(f.nume, f.explicatie, forma == f) { forma = f; if (!f.poateNorma) regim = Regim.real }
                e("button", "text2", "type" to "button") { +"Caut după CUI"; apasa { deMana = false; gasita = null } }
            }
            1 -> {
                t("h1", null, "Cum ești impozitat?"); t("p", null, "Scrie în Declarația unică depusă anul acesta.")
                optiune("Sistem real", "Plătești în funcție de ce încasezi și ce cheltuiești. Ții registrele complete.", regim == Regim.real) { regim = Regim.real }
                if (!forma.poateNorma) t("p", null, "Profesiile liberale sunt impozitate doar în sistem real.") else optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate.", regim == Regim.norma) { regim = Regim.norma }
                if (regim == Regim.norma) campBani("Norma ta pe ${S.an}, în lei", norma) { norma = it }
            }
            else -> {
                t("h1", null, "Mai ești și altceva?"); t("p", null, "Schimbă contribuțiile minime. Poți sări peste.")
                for ((k, t, s) in listOf(Triple("salariu", "Angajat", "Ai salarii de cel puțin ${prag.lei} lei brut în ${S.an}"), Triple("pensionar", "Pensionar", "Nu datorezi CAS"), Triple("elev", "Elev sau student", "Sub 26 de ani"), Triple("propriu", "Sistem propriu de pensii", "De exemplu avocat sau notar")))
                    optiune(t, s, k in altele) { if (!altele.remove(k)) altele += k }
            }
        }
        div("jos2") {
            if (pas > 0) e("button", "text2", "type" to "button") { +"Înapoi"; apasa { pas-- } }
            val gata = when (pas) { 0 -> if (deMana) nume.isNotBlank() else gasita?.potrivit ?: (cui.count { it.isDigit() } >= 2); 1 -> regim == Regim.real || (Bani.citeste(norma) ?: Bani.zero) > Bani.zero; else -> true }
            butonMare(if (pas == 0 && !deMana) (if (gasita == null) "Caută" else "Da, continuă") else if (pas < 2) "Continuă" else "Începe", gata) {
                if (pas == 0 && !deMana && gasita == null) S.fa { gasita = cautaFirma(cui).also { g -> g.forma?.let { forma = it; if (!it.poateNorma) regim = Regim.real } } }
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
        e("button", "text2", "type" to "button") { +"Ieși din cont (${S.cont!!.email})"; apasa { S.fa { iesi() } } }
    }
}
suspend fun iesi() { try { Server.brut("POST", "/iesire") } catch (e: Refuz) { if (e.cod != 401) throw e }; js("globalThis.google && google.accounts && google.accounts.id && google.accounts.id.disableAutoSelect()"); anuntaIesirea(); reincarca(null); awaitCancellation() }

private suspend fun mergi(cale: String, vararg c: Pair<String, String>) { window.location.href = Server.cere("POST", cale, corp(*c)).text("adresa") }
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
        t("h1", null, "Încearcă gratuit"); t("p", "mare2", "Ai 24 de ore gratuite, cu tot inclus. Alege ce urmează după ele.")
        planuri()
        div("cronologie") {
            div { t("b", null, "Azi"); t("span", null, "Folosești tot"); t("b", "suma", "0 lei") }
            div { t("b", null, candva(acum() + 86_400).replaceFirstChar { it.uppercase() }); t("span", null, "Începe abonamentul, dacă nu îl oprești până atunci"); t("b", "suma", Abonare.pret(anual)) }
        }
        butonMare("Începe cele 24 de ore gratuite") { S.fa { mergi("/plata", "plan" to if (anual) "anual" else "lunar") } }
        nota(Abonare.EXPLICATIE)
        buton("Am pus cardul, verifică din nou", "refresh") { S.fa { verificaPlata() } }
        e("p") { e("a", null, "href" to "/termeni") { +"Termeni" } }
        iesire()
    }
}

/** Contul închis: datele rămân, se pot descărca, iar plata îl redeschide. */
fun Fel.contInchis() = div("alb deschis") {
    val s = S.cont!!; val st = S.abonare
    div("foaie inchis") {
        div("lacat") { simbol("lock") }
        t("h1", null, "Contul este închis"); t("p", "mare2", Abonare.motiv(st, s.anual))
        if (st == StareAbonament.deVerificat) butonMare("Verifică din nou") { S.fa { verificaPlata() } }
        else {
            for (a in listOf(s.anual, !s.anual)) e("button", if (a == s.anual) "mare" else "mare contur", "type" to "button", "disabled" to if (S.lucreaza) "" else null) { +"Plătește ${Abonare.pret(a)} ${if (a) "pe an" else "pe lună"}"; apasa { S.fa { mergi("/plata", "plan" to if (a) "anual" else "lunar") } } }
            buton("Am plătit, verifică din nou", "refresh") { S.fa { verificaPlata() } }
        }
        t("p", null, "Datele tale sunt păstrate în siguranță.")
        S.evidenta?.let { e -> buton("Descarcă o copie a datelor", "download") { Export.copie(e) }; e("a", "text2", "href" to "#/sterge") { +"Șterge contul" } }
        iesire()
    }
}

class AbonamentEcran : Ecran() {
    override val titlu = "Abonament"
    override val inapoi = "acasa"
    override fun Fel.continut() {
        val s = S.cont ?: return
        when (S.abonare) {
            StareAbonament.proba -> {
                div("card oferta") { t("h2", null, "Gratuit până ${candva(s.seTaxeaza)}"); e("p") { t("span", null, if (s.seOpreste) "Ai oprit abonamentul. Nu se ia niciun ban, iar contul se închide atunci." else "După aceea se plătesc ${Abonare.pret(s.anual)} pentru ${if (s.anual) "un an" else "o lună"}.") } }
                if (s.seOpreste) butonMare("Continuă cu abonamentul") { S.fa { S.pune(Server.cere("POST", "/reia", corp())); S.spune("Abonamentul continuă") } }
                grup { randText("Cardul și facturile", "credit_card", "Pe pagina Stripe", activ = !S.lucreaza) { S.fa { mergi("/portal") } } }
                if (!s.seOpreste) {
                    e("button", "mare contur rosu", "type" to "button", "disabled" to if (S.lucreaza) "" else null) { +"Oprește, nu vreau să plătesc"; apasa { confirma("Oprești abonamentul?", "Nu se ia niciun ban. Folosești aplicația până ${candva(s.seTaxeaza)}, iar datele rămân în cont.", "Oprește") { S.fa { S.pune(Server.cere("POST", "/opreste", corp())); S.spune("Abonamentul e oprit") } } } }
                    nota("Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont.")
                }
            }
            StareAbonament.activ -> {
                grup(subsol = if (s.seOpreste) "Abonamentul nu se mai reînnoiește. Până atunci ai acces la tot." else "Se reînnoiește singur. Îl oprești oricând.") { randSuma("ȚinCont", Abonare.pret(s.anual), "Activ până pe ${ziua(s.accesPana)}", tare = true) }
                grup {
                    randText("Gestionează abonamentul", "credit_card", "Cardul, facturile și oprirea, pe pagina Stripe", activ = !S.lucreaza) { S.fa { mergi("/portal") } }
                    randText("Retrage-te din contract", "undo", "În primele 14 zile, cu banii înapoi", activ = !S.lucreaza) { confirma("Te retragi din contract?", "Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.", "Retrage-mă") { S.fa { Server.cere("POST", "/retragere", corp()); S.improspateaza() } } }
                }
            }
            else -> {
                div("card oferta") {
                    t("h2", null, "Perioada gratuită: ${ramas(s.accesPana)}")
                    for (t in listOf("Registrul, taxele și termenele, explicate pas cu pas", "Facturi cu seriile și sigla ta, plus cele din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont în browser și pe telefon")) e("p") { simbol("check"); t("span", null, t) }
                }
                planuri()
                butonMare("Continuă la plată") { S.fa { mergi("/plata", "plan" to if (anual) "anual" else "lunar") } }
                nota("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.")
                buton("Am plătit, verifică din nou", "refresh") { S.fa { S.improspateaza(); if (S.cont?.abonament != true) S.spune("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } }
            }
        }
    }
}

class SetariEcran : Ecran() {
    override val titlu = "Setări"
    override val inapoi = "acasa"
    private val an = S.an
    private val e = S.evidenta!!
    private var x = e
    private var norma = e.norme[an]?.text.orEmpty()
    private var salarii = e.salarii(an).takeIf { it > Bani.zero }?.text.orEmpty()
    private val lunare = e.angajari.associate { it.id to it.lunar.text }.toMutableMap()
    private var anPierdere = an - 1
    private var pierdere = ""
    private var cuiNou = x.firma?.cui.orEmpty()
    private val salariiInitial = salarii
    private val normaInitial = norma
    override val cuRenunta get() = true
    override val schimbat get() = x != e || salarii != salariiInitial || norma != normaInitial
    override fun Fel.actiuni() { buton("Salvează", activ = schimbat, plin = true) { salveaza() } }
    private fun salveaza() = S.fa {
        if (salarii.isNotEmpty() && Bani.citeste(salarii) == null) throw EroareCuMesaj("Suma salariilor nu este corectă.")
        val nume = x.nume.trim().ifEmpty { throw EroareCuMesaj("Scrie numele activității.") }
        val ang = x.angajari.map { it.copy(lunar = Bani.citeste(lunare[it.id].orEmpty()) ?: Bani.zero) }
        if (ang.any { it.lunar <= Bani.zero }) throw EroareCuMesaj("Scrie salariul pe lună sau șterge locul de muncă.")
        if (ang.any { (it.pana ?: it.de) < it.de }) throw EroareCuMesaj("Ultima zi lucrată este înainte de angajare.")
        val n = if (x.profil.regim == Regim.norma) Bani.citeste(norma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie norma de venit, în lei.") else null
        // Doar setările: registrul rămâne cel din cont, chiar dacă s-a schimbat pe telefon.
        S.schimba { v ->
            var r = v.copy(nume = nume, firma = x.firma, profil = x.profil, persoana = x.persoana, pierderi = x.pierderi, norme = if (n != null) v.norme + (an to n) else v.norme).cuAngajari(ang)
            if (ang.isEmpty()) r = r.cuSalarii(Bani.citeste(salarii) ?: Bani.zero, an)
            if (x.cota != v.cota && x.profil.forma.seImparte) r = r.cuCota(x.cota)
            r
        }
        S.spune("Setările sunt salvate"); gataEcran("acasa")
    }
    override fun Fel.continut() {
        val s = S.cont!!
        div("coloane") {
            div {
                grup("Contul tău") {
                    randText(s.email, "account_circle", "Tot ce salvezi ajunge în cont")
                    if (s.admin) randText("Administrare", "shield", "Conturile, abonamentele și plățile clienților", sageata = true) { du("admin") }
                    else randText("Abonament", "credit_card", if (S.abonare == StareAbonament.activ) "Activ până pe ${ziua(s.accesPana)}" else if (S.abonare == StareAbonament.proba) "Gratuit până ${candva(s.seTaxeaza)}" else "Perioada gratuită, ${ramas(s.accesPana)}", sageata = true) { du("abonament") }
                    e("a", "rand", "href" to "/descarca") { simbol("phone_android"); t("span", "text", "Descarcă pentru Android") }
                    randText("Ieși de pe celelalte dispozitive", "computer", "Dacă ai pierdut un telefon sau ai uitat contul deschis undeva", activ = !S.lucreaza) { confirma("Ieși de peste tot?", "Pe celelalte telefoane și browsere se cere din nou intrarea în cont. Aici rămâi conectat.", "Ieși", false) { S.fa { val n = Server.cere("POST", "/iesire-peste-tot").text("iesite").toInt(); S.spune(if (n == 0) "Nu era conectat niciun alt dispozitiv" else if (n == 1) "Un dispozitiv a fost deconectat" else "$n dispozitive au fost deconectate") } } }
                    randText("Ieși din cont", "logout", activ = !S.lucreaza) { confirma("Ieși din cont?", "Datele rămân în contul tău și le găsești când intri din nou." + if (schimbat) " Setările nesalvate se pierd." else "", "Ieși", false) { S.fa { iesi() } } }
                }
                grup("Activitate", if (x.profil.regim == Regim.norma) "Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate." else null) {
                    campText("Nume", x.nume) { x = x.copy(nume = it) }
                    campText("CUI", cuiNou, "text", "inputmode" to "numeric", "maxlength" to "14") { cuiNou = it }
                    randText("Ia datele de la ANAF", "download", x.firma?.takeIf { it.cui == cuiNou }?.adresa ?: "Completează numele, forma și adresa", activ = !S.lucreaza && cuiNou.count { it.isDigit() } >= 2) { S.fa { val g = cautaFirma(cuiNou); if (!g.potrivit) throw EroareCuMesaj(g.mesaj!!); x = x.cuFirma(g); cuiNou = g.cui; S.spune("Datele sunt luate. Apasă Salvează.") } }
                    alegere("Formă", x.profil.forma, Forma.entries.map { it to it.nume }) { x = x.copy(profil = Profil(it, if (it.poateNorma) x.profil.regim else Regim.real)) }
                    if (x.profil.forma.seImparte) pas("Partea ta din venit: ${x.cota}%", x.cota, 1..100) { x = x.cuCota(it) }
                    if (x.profil.forma.poateNorma) alegere("Impozitare", x.profil.regim, listOf(Regim.real to "Sistem real", Regim.norma to "Normă de venit")) { x = x.copy(profil = x.profil.copy(regim = it)) }
                    if (x.profil.regim == Regim.norma) campBani("Norma pe $an, lei", norma) { norma = it }
                }
                grup("Situația ta", "Ultima opțiune: pornește-o dacă plătești CASS și pentru venituri din chirii, dividende sau dobânzi de cel puțin 6 salarii minime pe an.") {
                    val p = x.persoana
                    comutator("Pensionar", p.pensionar) { x = x.copy(persoana = p.copy(pensionar = it)) }; comutator("Elev sau student, sub 26 de ani", p.elevSauStudent) { x = x.copy(persoana = p.copy(elev = it)) }
                    comutator("Sistem propriu de pensii", p.sistemPropriuDePensii) { x = x.copy(persoana = p.copy(sistemPropriuDePensii = it)) }; comutator("CASS plătit din chirii, dividende sau dobânzi", p.cassPasivLaMinim) { x = x.copy(persoana = p.copy(cassPasivLaMinim = it)) }
                }
                for (a in x.angajari) {
                    fun pune(n: Angajare) { x = x.cuAngajari(x.angajari.map { if (it.id == a.id) n else it }) }
                    grup("Salariu", "Aproximativ, brut. Dacă știi doar cât primeai în mână, scrie suma aceea: brutul a fost și mai mare.") {
                        campBani("Salariu pe lună, lei", lunare[a.id].orEmpty()) { lunare[a.id] = it; pune(a.copy(lunar = Bani.citeste(it) ?: Bani.zero)) }
                        campData("Angajat din", a.de) { pune(a.copy(de = it)) }
                        comutator("Încă lucrez acolo", a.pana == null) { pune(a.copy(pana = if (it) null else S.azi)) }
                        a.pana?.let { z -> campData("Ultima zi lucrată", z) { pune(a.copy(pana = it)) } }
                        randText("Șterge locul de muncă", "delete", rosu = true) { x = x.cuAngajari(x.angajari.filter { it.id != a.id }) }
                    }
                }
                val total = if (x.angajari.isEmpty()) Bani.citeste(salarii) ?: Bani.zero else x.salarii(an)
                grup(if (x.angajari.isEmpty()) "Salariu" else null, ReguliFiscale.pentru(an)?.salarii(6)?.let { prag ->
                    if (total == Bani.zero) "Dacă în $an ai avut salarii brute de cel puțin ${prag.lei} lei, nu plătești completarea până la CASS minimă pentru activitate."
                    else "În $an: circa ${total.lei} lei. " + if (total >= prag) "Ești peste pragul de ${prag.lei} lei, deci nu plătești completarea până la CASS minimă." else "Ești sub pragul de ${prag.lei} lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul."
                }) {
                    if (x.angajari.isEmpty()) campBani("Salarii brute în $an, lei", salarii) { salarii = it }
                    randText(if (x.angajari.isEmpty()) "Calculează din salariul pe lună" else "Adaugă alt loc de muncă", "add") { val id = (x.angajari.maxOfOrNull { it.id } ?: 0) + 1; lunare[id] = ""; x = x.cuAngajari(x.angajari + Angajare(id, Bani.zero, Zi(an, 1, 1), minOf(S.azi, Zi(an, 12, 31)))) }
                }
            }
            div {
                if (x.profil.regim == Regim.real) grup("Pierderi din anii trecuți", "Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.") {
                    for (p in x.pierderi.sortedBy { it.an }) randSuma("Pierdere din ${p.an}", p.suma.text, "Apasă ca să o ștergi", simbol = "delete") { x = x.copy(pierderi = x.pierderi - p) }
                    alegere("Anul", anPierdere, (1..5).map { an - it to "${an - it}" }) { anPierdere = it }
                    campBani("Pierdere, lei", pierdere) { pierdere = it }
                    val b = Bani.citeste(pierdere)?.takeIf { it > Bani.zero }
                    randText("Adaugă pierderea", "add", activ = b != null) { x = x.copy(pierderi = x.pierderi.filter { it.an != anPierdere } + Pierdere(anPierdere, b!!)); pierdere = "" }
                }
                grup("Cum arată", "Automată înseamnă ca restul calculatorului sau al telefonului.") { div("camp") { segmente(Tema.ACUM, listOf("" to "Automată", "luminoasa" to "Luminoasă", "intunecata" to "Întunecată"), "Tema") { Tema.alege(it) } } }
                grup("Copie de siguranță", "Copia conține registrul și setările, fără documentele atașate. Păstreaz-o într-un loc sigur, pentru că nu este criptată. Merge și în aplicațiile de telefon.") {
                    randText("Descarcă o copie", "download") { Export.copie(S.evidenta!!) }
                    alegeFisier("Restaurează dintr-o copie", "restore", ".json,application/json") { f -> S.fa {
                        val r = try { Evidenta.dinJson(f.asDynamic().text().unsafeCast<Promise<String>>().await()) } catch (_: Throwable) { throw EroareCuMesaj("Fișierul nu este o copie validă.") }
                        confirma("Înlocuiești evidența?", "Copia are ${r.registru.operatiuni.size} operațiuni. Evidența actuală are ${S.evidenta!!.registru.operatiuni.size} și se pierde dacă nu ai descărcat-o.", "Înlocuiește") { S.fa { S.modifica { r }; gataEcran("acasa") } }
                    } }
                }
                grup { randText("Șterge contul și toate datele", "delete_forever", rosu = true) { du("sterge") } }
            }
        }
    }
}

class StergeEcran : Ecran() {
    override val titlu = "Șterge contul"
    override val inapoi = "setari"
    private var inteles = false
    override fun Fel.continut() {
        val e = S.evidenta!!
        grup("Se șterg definitiv") { randText("Registrul, cu ${e.registru.operatiuni.size} operațiuni", "list"); randText("Documentele și pozele atașate", "attach_file"); if (S.facturare?.gata == true) randText("Facturile făcute aici, clienții și produsele", "description", "Salvează întâi PDF-urile."); randText("Profilul și setările", "settings"); randText("Contul ${S.cont!!.email}, iar abonamentul se oprește", "account_circle") }
        grup(subsol = "Copia are registrul și setările, fără documentele atașate. Actele contabile trebuie păstrate mai mulți ani, chiar dacă nu mai folosești aplicația.") { randText("Descarcă întâi o copie", "download") { Export.copie(e) } }
        grup(subsol = "Facturile din contul tău Oblio nu sunt atinse.") {
            comutator("Am înțeles că nu se mai pot recupera", inteles) { inteles = it }
            randText("Șterge tot", "delete_forever", rosu = true, activ = inteles && !S.lucreaza) { S.fa { Server.brut("DELETE", "/cont"); anuntaIesirea(); reincarca("Contul și datele au fost șterse"); awaitCancellation() } }
        }
    }
}

private fun Fel.randAles(nume: String, detaliu: String, nota: String?, suma: String, ales: Boolean, sePoate: Boolean, cheie: String, bifa: () -> Unit, apasa: (() -> Unit)?) = div("ales" + if (sePoate) "" else " oprit", cheie = cheie) {
    e("input", null, "type" to "checkbox", "aria-label" to "Alege $nume, $suma", "disabled" to if (sePoate) null else "") { nod.bifat = ales; la("change") { bifa() } }
    e(if (sePoate) "button" else "div", "text", *(if (sePoate) arrayOf("type" to "button") else emptyArray())) { t("span", null, nume); t("small", null, detaliu); if (nota != null) t("small", null, nota); if (sePoate) apasa(apasa ?: bifa) }
    t("span", "suma", suma)
}

class OblioEcran : Ecran() {
    override val titlu = "Import din Oblio"
    override val inapoi = "registru"
    private var email = ""; private var cheie = ""
    private var firme = emptyList<FirmaOblio>()
    private var rezultat = S.noiOblio
    private var alese = S.noiOblio?.noi?.map { it.id }?.toSet().orEmpty()
    private var cautata = false
    private suspend fun tine(f: FirmaOblio) { Server.cere("POST", "/oblio/conecteaza", corp("email" to email.trim(), "cheie" to cheie.trim(), "cif" to f.cif, "company" to f.company)); S.firmaOblio = f; cheie = ""; firme = emptyList(); try { S.reiaFacturi() } catch (_: EroareCuMesaj) { } }
    override fun Fel.actiuni() { rezultat?.takeIf { S.firmaOblio != null }?.let { r -> buton("Importă ${alese.size}", activ = alese.isNotEmpty(), plin = true) { S.fa { val a = r.propuneri.filter { it.id in alese }; S.schimba { it.importa(a) }; S.noiOblio = null; S.spune("Încasările sunt în registru"); gataEcran("registru") } } } }
    override fun Fel.continut() {
        if (!cautata) { cautata = true; if (S.firmaOblio == null) S.fa { S.iaFirmaOblio() } }
        val x = S.firmaOblio
        if (x == null && firme.isEmpty()) {
            grup(subsol = "Cheia este în Oblio, la Setări, Date Cont. Nu este parola ta.") {
                campText("Emailul din Oblio", email, "email") { email = it }; campText("Cheia secretă API", cheie, "password", "autocomplete" to "new-password") { cheie = it }
                div("camp") { butonMare("Conectează", email.isNotBlank() && cheie.isNotBlank()) { S.fa {
                    val t = Server.brut("POST", "/oblio/firme", corp("email" to email.trim(), "cheie" to cheie.trim()).toString()).text().await()
                    val f = try { FacturaOblio.firme(t) } catch (_: Exception) { throw EroareCuMesaj("Oblio a trimis un răspuns pe care aplicația nu îl înțelege.") }
                    if (f.isEmpty()) throw EroareCuMesaj("Contul Oblio nu are nicio firmă.")
                    if (f.size == 1) tine(f[0]) else firme = f
                } } }
            }
            grup("Cum e protejată cheia") {
                randText("Se păstrează doar în acest browser, unde pagina nu o poate citi", "lock"); randText("Trece criptat prin serverul nostru către oblio.eu și nu se salvează la noi", "shield"); randText("Nimic nu se emite și nu se schimbă în Oblio fără să apeși tu", "touch_app"); randText("Se șterge când ieși din cont", "logout")
            }
            nota("Cheia Oblio dă acces la tot contul, Oblio nu oferă una doar pentru citire. Dacă o pierzi din mână, resetează parola Oblio și cheia se schimbă.")
            return
        }
        if (x == null) { grup("Alege firma") { for (f in firme) randText(f.company, "business", f.cif) { S.fa { tine(f) } } }; return }
        grup(subsol = "Caută în facturile emise din ${S.an - 2} încoace. Venitul se trece la data încasării, nu la data facturii.") {
            randText(x.company, "business", "CIF ${x.cif}")
            randText("Facturile tale", "description", "Cine nu a plătit și factură nouă", sageata = true) { du("facturi") }
            div("camp") { butonMare("Caută încasările din ${S.an}") { S.fa { rezultat = null; alese = emptySet(); S.facturi = S.facturiOblio(minOf(S.an, S.azi.an)); val r = ImportOblio.din(S.facturi!!, S.evidenta!!.registru, S.an, S.azi); rezultat = r; alese = r.noi.map { it.id }.toSet() } } }
            randText("Deconectează", "link_off", rosu = true, activ = !S.lucreaza) { confirma("Deconectezi Oblio?", "Cheia se șterge din acest browser. Încasările importate rămân în registru.", "Deconectează") { S.fa { Server.brut("POST", "/oblio/deconecteaza"); S.uitaOblio(); rezultat = null; alese = emptySet() } } }
        }
        rezultat?.let { r ->
            if (r.faraDetalii) nota("Oblio nu a trimis nicio încasare pentru aceste facturi. Verifică în Oblio dacă sunt marcate ca încasate.")
            if (r.propuneri.isEmpty()) gol("inbox", "Nicio încasare găsită", "Nu există încasări pentru ${S.an}.")
            else grup("Încasări găsite", listOfNotNull(if (r.neincasate > 0) "Facturi neîncasate: ${r.neincasate}. Nu intră la venit până nu sunt plătite." else null, if (r.necitite > 0) "Încasări fără dată sau sumă corectă: ${r.necitite}. Adaugă-le manual." else null).joinToString("\n")) {
                for (p in r.propuneri) randAles(p.client, "${p.data.zi} ${p.data.lunaScurta}, ${p.document}, ${if (p.mod == Mod.numerar) "numerar" else "bancă"}", when (p.stare) {
                    PropunereImport.Stare.noua -> null; PropunereImport.Stare.importata -> "Deja în registru"; PropunereImport.Stare.posibilDublu -> "Seamănă cu una din registru. Verifică înainte."; PropunereImport.Stare.stornata -> "Ai stornat-o în registru"
                    PropunereImport.Stare.lunaInchisa -> "Luna este închisă"; PropunereImport.Stare.valuta -> "În ${p.moneda}. Adaug-o manual, în lei la cursul BNR."; PropunereImport.Stare.negativa -> "Sumă cu minus. Verific-o și adaug-o manual."
                }, p.suma.text, p.id in alese, p.sePoateAlege, p.id, { alese = if (p.id in alese) alese - p.id else alese + p.id }, null)
            }
        }
        nota("Aici apar doar facturile emise de tine în Oblio. Facturile emise de clienți în numele tău (autofacturi), alte încasări și cheltuielile le adaugi manual.")
    }
}

class ExtrasEcran : Ecran() {
    override val titlu = "Extras bancar"
    override val inapoi = "registru"
    private var propuneri = emptyList<PropunereExtras>()
    private var alese = emptySet<String>()
    override val schimbat get() = propuneri.isNotEmpty() && alese.isNotEmpty()
    override fun Fel.actiuni() { if (propuneri.isNotEmpty()) buton("Importă ${alese.size}", activ = alese.isNotEmpty(), plin = true) { S.fa { val a = propuneri.filter { it.id in alese }; S.schimba { it.importaExtras(a) }; S.marcheazaToate(IncasareOblio.din(a)); val z = a.maxOf { it.linie.data }; if (S.eroare == null) S.spune("Mișcările sunt în registru"); gataEcran("registru/${z.an * 12 + z.luna - 1}") } } }
    private fun citeste(f: File) = S.fa {
        val t = window.asDynamic().tincontText(f).unsafeCast<Promise<String?>>().await() ?: throw EroareExtras(true)
        val l = ExtrasBancar.citeste(t)
        // Fără Oblio sau fără internet, extrasul merge ca înainte, doar că nu leagă facturile.
        if (S.proprii == null) try { S.iaFacturare(); S.reiaProprii() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { }
        if (S.firmaOblio != null && S.facturi == null) try { S.reiaFacturi() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { }
        propuneri = ReguliExtras.propuneri(l, S.evidenta!!, S.deIncasat)
        alese = propuneri.filter { it.stare == PropunereExtras.Stare.noua && it.sigura }.map { it.id }.toSet()
    }
    private fun deschide(id: String) {
        fun p() = propuneri.first { it.id == id }
        fun pune(n: PropunereExtras) { propuneri = propuneri.map { if (it.id == id) n else it } }
        S.dialog = Dialog(null, buton = "Gata", da = { alese = alese + id }) {
            val p = p()
            grup { randSuma(p.nume, p.linie.suma.abs.text, p.linie.detalii.ifEmpty { null }, tare = true) }
            if (p.estePlata) grup(subsol = p.categorie.explicatie(p.linie.suma.abs)) {
                alegere("Categorie", p.categorie, Categorie.entries.map { it to it.nume }) { pune(p().copy(categorie = it)) }
                if (p.categorie.cereProcent) pas("Pentru activitate: ${p.procent}%", p.procent, 0..100, 5) { pune(p().copy(procent = it)) }
                alegere("Furnizor din", p.origine, ORIGINI) { pune(p().copy(origine = it)) }
            } else {
                grup(subsol = "Oprește pentru bani puși de tine sau împrumuturi.") { comutator("Este venit din activitate", p.esteVenit) { pune(p().copy(esteVenit = it)) } }
                val f = S.deIncasat.filter { it.inLei && it.dinRegistru == null && it.rest >= p.linie.suma && propuneri.none { x -> x.id != id && x.factura?.id == it.id } }
                if (p.esteVenit && f.isNotEmpty()) grup(subsol = "Încasarea ia numărul facturii și se marchează în Oblio.") { alegere("Factura plătită", p.factura?.id, listOf<Pair<String?, String>>(null to "Niciuna") + f.map { it.id to "${it.document}, ${it.client}, ${it.rest.text} lei" }) { v -> pune(p().copy(factura = f.firstOrNull { it.id == v })) } }
            }
        }
    }
    override fun Fel.continut() {
        if (propuneri.isEmpty()) {
            grup(subsol = "Merge cu extrase CSV, CAMT.053 (XML) și MT940. Le descarci din internet banking, de la Extrase sau Export. Fișierul se citește în browser și nu pleacă nicăieri.") { alegeFisier("Alege fișierul", "upload_file", "", f = ::citeste) }
            grup("Cum funcționează") { randText("Aplicația pune singură categoria la plățile pe care le recunoaște", "auto_awesome"); randText("Ce ai deja din Oblio sau scris de mână nu se dublează", "verified_user"); randText("Nimic nu intră în registru fără confirmarea ta", "touch_app") }
            return
        }
        fun Fel.rand(p: PropunereExtras) = randAles(p.nume, "${p.linie.data.zi} ${p.linie.data.lunaScurta}, " + when (p.stare) {
            PropunereExtras.Stare.noua -> if (!p.estePlata) (if (p.seLeaga) "plătește factura ${p.factura!!.document}" else if (p.esteVenit) "venit" else "bani puși de tine") else if (p.categorie == Categorie.altele && p.id !in alese) "alege categoria" else p.categorie.nume
            PropunereExtras.Stare.inRegistru -> "deja importată"; PropunereExtras.Stare.seamana -> "pare să fie deja în registru"; PropunereExtras.Stare.lunaInchisa -> "luna este închisă"; PropunereExtras.Stare.valuta -> "în ${p.linie.moneda}, adaug-o manual în lei"
        }, null, (if (p.estePlata) "−" else "+") + p.linie.suma.abs.text, p.id in alese, p.sePoateAlege, p.id, { if (p.id in alese) alese = alese - p.id else if (p.estePlata && p.categorie == Categorie.altele) deschide(p.id) else alese = alese + p.id }) { deschide(p.id) }
        val (noi, restul) = propuneri.partition { it.stare == PropunereExtras.Stare.noua }
        val (cuFactura, fara) = noi.partition { it.seLeaga }
        val (sigure, neclare) = fara.partition { it.sigura }
        if (cuFactura.isNotEmpty()) grup("Facturi plătite", "Intră în registru cu numărul facturii și se marchează încasate în Oblio.") { cuFactura.forEach { rand(it) } }
        if (sigure.isNotEmpty()) grup("Recunoscute", "Apasă pe o linie ca să schimbi categoria. Bifa alege ce intră în registru.") { sigure.forEach { rand(it) } }
        if (neclare.isNotEmpty()) grup("Spune ce sunt", "Alege o dată categoria. Data viitoare, pentru același partener, o pun singură.") { neclare.forEach { rand(it) } }
        if (restul.isNotEmpty()) grup("Deja în registru sau de verificat") { restul.forEach { rand(it) } }
    }
}
