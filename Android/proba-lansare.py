"""Folosește varianta de lansare ca un om: apasă pe ecran, scrie, atașează un PDF și verifică ce apare."""
import re, subprocess, sys, time

APP = "ro.tincont.app"
def adb(*a, binar=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=60)
    return r.stdout if binar else r.stdout.decode(errors="replace")
def poza(nume): open(f"telefon/{nume}.png", "wb").write(adb("exec-out", "screencap", "-p", binar=True))
def ecran():
    adb("shell", "uiautomator", "dump", "/sdcard/ecran.xml"); x = adb("shell", "cat", "/sdcard/ecran.xml")
    r = []
    for n in re.findall(r"<node [^>]*>", x):
        g = lambda k: (re.search(rf' {k}="([^"]*)"', n) or [0, ""])[1]
        b = list(map(int, re.findall(r"\d+", g("bounds")))) or [0] * 4
        r.append((g("text"), g("content-desc"), g("class"), (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
    return r
def gaseste(t, exact=False, clasa="", s=25):
    fin = time.time() + s
    while time.time() < fin:
        acum = ecran()
        # Pe emulator se poate bloca ecranul principal al sistemului; dacă se blochează aplicația noastră, proba pică.
        blocat = next((n[0] for n in acum if "isn't responding" in n[0] or "isn&apos;t responding" in n[0]), None)
        if blocat:
            if "inCont" in blocat: poza("esec"); sys.exit(f"Aplicația s-a blocat: {blocat}")
            n = next(n for n in acum if n[0] == "Wait"); adb("shell", "input", "tap", str(n[3]), str(n[4])); time.sleep(2); continue
        for n in acum:
            if (n[0] == t or n[1] == t if exact else t in n[0] or t in n[1]) and clasa in n[2]: return n
        time.sleep(1)
    poza("esec"); print("PE ECRAN:", [n[0] or n[1] for n in ecran() if n[0] or n[1]]); print(adb("logcat", "-d", "-s", "EvidentaPFA")); print(adb("logcat", "-d", "-t", "60", "*:E")); sys.exit(f"Nu apare: {t}")
def apasa(t, sub=0, **k): n = gaseste(t, **k); adb("shell", "input", "tap", str(n[3]), str(n[4] + sub)); time.sleep(1.2)
def jos(t):
    """Butonul poate fi mai jos de marginea ecranului: derulează până apare."""
    for _ in range(5):
        if any(n[0] == t or n[1] == t for n in ecran()): break
        adb("shell", "input", "swipe", "500", "1500", "500", "800", "300"); time.sleep(.8)
    apasa(t, exact=True)
def scrie(t): adb("shell", "input", "text", t.replace(" ", "%s")); time.sleep(.8)

# Un bon fictiv, ca PDF
linii = ["PETROL VEST SRL", "CIF: RO1590082", "MOTORINA 280,00", "TOTAL LEI 280,00", time.strftime("DATA: %d-%m-%Y", time.gmtime(time.time() - 86400 if time.gmtime().tm_mday > 1 else None))]
c = "BT /F1 26 Tf 60 700 Td 44 TL " + " ".join(f"({l}) Tj T*" for l in linii) + " ET"
o = ["<</Type/Catalog/Pages 2 0 R>>", "<</Type/Pages/Kids[3 0 R]/Count 1>>", "<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>", f"<</Length {len(c)}>>\nstream\n{c}\nendstream", "<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"]
p, poz = "%PDF-1.4\n", []
for i, x in enumerate(o, 1): poz.append(len(p)); p += f"{i} 0 obj\n{x}\nendobj\n"
xr = len(p); p += f"xref\n0 {len(o) + 1}\n0000000000 65535 f \n" + "".join(f"{x:010d} 00000 n \n" for x in poz) + f"trailer<</Size {len(o) + 1}/Root 1 0 R>>\nstartxref\n{xr}\n%%EOF"
open("bon-proba.pdf", "w").write(p); adb("push", "bon-proba.pdf", "/sdcard/Download/bon-proba.pdf"); adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Download/bon-proba.pdf")

adb("logcat", "-c"); adb("shell", "am", "start", "-W", "-n", f"{APP}/ro.evidentapfa.app.MainActivity")
apasa("Numele activității"); scrie("Ion Test"); adb("shell", "input", "keyevent", "111"); poza("l1-start")
jos("Continuă"); jos("Începe"); gaseste("Bine ai venit"); apasa("Adaugă", exact=True); gaseste("Ce adaugi?"); poza("l1b-plus"); apasa("Plată", exact=True)
apasa("Pune bonul sau factura"); apasa("Din fișiere"); poza("l2-alege"); apasa("bon-proba.pdf", exact=True); gaseste("Verifică datele de mai jos", s=60); gaseste("280,00"); gaseste("PETROL VEST"); poza("l3-citit")
apasa("Număr", exact=True, sub=26); scrie("BON-7"); adb("shell", "input", "keyevent", "111"); time.sleep(1); apasa("Salvează plata", exact=True); gaseste("lună deschisă")
# După salvare se deschide registrul, pe luna bonului, chiar dacă nu e luna de azi.
gaseste("PETROL VEST"); apasa("Acasă", exact=True)
# Oprită de tot și pornită din nou: datele sunt pe telefon. Registrul pornește de la luna de azi, iar bonul poate fi din cea dinainte.
adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-W", "-n", f"{APP}/ro.evidentapfa.app.MainActivity"); gaseste("încasați în"); time.sleep(2); apasa("Registru", exact=True); gaseste("lună deschisă")
if not any("PETROL VEST" in n[0] or "PETROL VEST" in n[1] for n in ecran()): apasa("Luna precedentă", exact=True)
gaseste("PETROL VEST"); poza("l4-registru")
apasa("PETROL VEST"); gaseste("Se scade"); poza("l5-fisa"); adb("shell", "input", "keyevent", "4"); time.sleep(1)
# Verificarea citește din nou bonul. În decembrie poate întreba de ziua plății, deci contează doar că ajunge la capăt.
apasa("Acțiuni", exact=True); apasa("Verifică registrul", exact=True); gaseste("Verificare", exact=True)
for _ in range(40):
    acum = [n[0] for n in ecran()]
    if any("Nimic de corectat" in t or "de văzut" in t for t in acum): break
    time.sleep(1)
else: poza("esec"); sys.exit(f"Verificarea nu se termină: {acum}")
if any("nu s-a putut citi" in t for t in acum): poza("esec"); sys.exit("Verificarea nu a putut citi bonul")
poza("l6-verificare"); apasa("Înapoi", exact=True)
apasa("Taxe", exact=True); gaseste("Taxe estimate"); jos("Termene"); gaseste("Inventar la final de an")
if "FATAL EXCEPTION" in adb("logcat", "-d", "*:E"): sys.exit("A căzut:\n" + adb("logcat", "-d", "*:E")[-4000:])
print("LANSARE OK")
