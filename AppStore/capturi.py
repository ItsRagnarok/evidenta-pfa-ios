"""Alege din probele de iPhone capturile pentru App Store: python3 capturi.py <folder exportat de xcresulttool> <folder nou>.

Probele le numesc „magazin-1-acasa”, „magazin-2-registru”… Ies ca JPG, fiindcă Apple nu primește imagini cu transparență."""
import json, os, re, subprocess, sys

MARIMI = {(1206, 2622), (1320, 2868)}   # iPhone 17 Pro și iPhone 17 Pro Max


def alege(manifest):
    """Numele din probă și fișierul lui; la o probă repetată rămâne ultima captură."""
    bune = {}
    for proba in manifest:
        for a in proba.get("attachments", []):
            m = re.match(r"(magazin-(\d+)-[a-z-]+)", a.get("suggestedHumanReadableName", ""))
            if m: bune[int(m[2])] = (m[1].removeprefix("magazin-"), a["exportedFileName"])
    return [bune[n] for n in sorted(bune)]


def main(de, la):
    with open(os.path.join(de, "manifest.json")) as f: lista = alege(json.load(f))
    if not 6 <= len(lista) <= 10: sys.exit(f"Sunt {len(lista)} capturi magazin-…, dar trebuie între 6 și 10. Vin din proba testMagazin.")
    os.makedirs(la, exist_ok=True)
    for nume, fisier in lista:
        iese = os.path.join(la, nume + ".jpg")
        subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "100", os.path.join(de, fisier), "--out", iese], check=True, stdout=subprocess.DEVNULL)
        t = subprocess.run(["sips", "-g", "pixelWidth", "-g", "pixelHeight", iese], check=True, capture_output=True, text=True).stdout
        marime = tuple(int(x) for x in re.findall(r"pixel(?:Width|Height): (\d+)", t))
        if marime not in MARIMI: sys.exit(f"{nume}: {marime} nu e o mărime primită de App Store.")
        print(nume, "×".join(map(str, marime)))


if __name__ == "__main__": main(*sys.argv[1:])
