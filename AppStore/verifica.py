"""Verifică textele din text.md: lungimi, cuvinte interzise, prețuri și lista de date din PrivacyInfo."""
import os, plistlib, re, sys

AICI = os.path.dirname(os.path.abspath(__file__))
STRAINE = r"oblio|stripe|google|android|smartbill|fgo|revolut"   # în pagina din magazin nu intră numele altora
CHEI = "NSPrivacyCollectedDataType"


def campuri(t):
    """Câmpurile de completat: „### Nume, max 30 caractere”, apoi textul în bloc."""
    return [(n, int(m), u, x) for n, m, u, x in re.findall(r"^### ([^\n]+), max (\d+) (caractere|octeți)\n\n```text\n(.*?)\n```", t, re.S | re.M)]


def greseli(t, privacy=None):
    g, v = [], campuri(t)
    if len(v) != t.count("```text"): g.append("un text nu are lungimea lui în titlu")
    nume = {n: x for n, _, _, x in v}
    for n, maxim, unitate, x in v:
        lung = len(x.encode() if unitate == "octeți" else x)
        print(f"{lung:5} din {maxim:4} {unitate:9} {n}")
        if not x.strip() or lung > maxim: g.append(f"{n}: {lung} din {maxim}")
        if "Review Notes" in n: continue
        if s := re.search(STRAINE, x, re.I): g.append(f"{n}: nu scriem „{s[0]}”")
        if re.search(r"\d\s*(lei|ron|€|eur)\b", x, re.I): g.append(f"{n}: are preț")
        if re.search(r"TinCont", x) and not x.isascii(): g.append(f"{n}: ȚinCont fără diacritice")
        if "Display Name" in n and not x.isascii(): g.append(f"{n}: Apple nu primește diacritice")
    for l in "RO", "EN":
        k = nume[f"Keywords ({l})"].split(","); deja = re.findall(r"\w+", (nume[f"Name ({l})"] + " " + nume[f"Subtitle ({l})"]).lower())
        for c in k:
            if len(c) <= 2 or c != c.strip() or k.count(c) > 1 or c in deja: g.append(f"Keywords ({l}): „{c}” e prea scurt, repetat sau deja în nume")
    # Repo public: niciun email, telefon sau CNP adevărat.
    if s := re.search(r"[\w.+-]+@(?!exemplu\.ro)[\w-]+\.\w+|\+40\s?\d{3}|\b07\d{8}\b|\b[1-8]\d{12}\b", t): g.append(f"date personale: {s[0]}")
    if privacy is not None:
        aici = {a: {p.strip().replace(" ", "") for p in b.split(",")} for a, b in re.findall(r"^\| [^|]+ \| ([A-Za-z]+) \| (App Functionality[^|]*) \|", t, re.M)}
        acolo = {d[CHEI].removeprefix(CHEI): {p.removeprefix(CHEI + "Purpose") for p in d[CHEI + "Purposes"]} for d in privacy.get(CHEI + "s", [])}
        for n in sorted(aici.keys() | acolo.keys()):
            if aici.get(n) != acolo.get(n): g.append(f"App Privacy, {n}: aici {sorted(aici.get(n, []))}, în PrivacyInfo {sorted(acolo.get(n, []))}")
    return g


if __name__ == "__main__":
    with open(os.path.join(AICI, "text.md"), encoding="utf-8") as f: t = f.read()
    with open(os.path.join(AICI, "../App/PrivacyInfo.xcprivacy"), "rb") as f: p = plistlib.load(f)
    g = greseli(t, p)
    for x in g: print("greșit:", x)
    sys.exit(1 if g else 0)
