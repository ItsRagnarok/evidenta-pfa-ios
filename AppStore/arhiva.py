"""Verifică aplicația înainte să plece la Apple, ca să nu fie refuzată la încărcare: python3 arhiva.py <EvidentaPFA.app> <versiunea> <numărul>."""
import os, plistlib, sys


def greseli(app, versiune, numar):
    def plist(n):
        try:
            with open(os.path.join(app, n), "rb") as f: return plistlib.load(f)
        except OSError: return {}
    i, p, g = plist("Info.plist"), plist("PrivacyInfo.xcprivacy"), []
    def cer(bun, mesaj):
        if not bun: g.append(mesaj)
    for cheie, bun in {"CFBundleIdentifier": "ro.evidentapfa.EvidentaPFA", "CFBundleShortVersionString": versiune, "CFBundleVersion": numar, "ITSAppUsesNonExemptEncryption": False, "UIDeviceFamily": [1]}.items():
        cer(i.get(cheie) == bun, f"Info.plist: {cheie} e {i.get(cheie)!r}, trebuia {bun!r}")
    cer(int(str(i.get("DTPlatformVersion", "0")).split(".")[0]) >= 26, "nu e construită cu iOS 26 SDK sau mai nou")
    for cheie in "NSCameraUsageDescription", "NSFaceIDUsageDescription", "CFBundleIcons", "UILaunchScreen": cer(cheie in i, f"Info.plist: lipsește {cheie}")
    motive = {(a.get("NSPrivacyAccessedAPIType", "").removeprefix("NSPrivacyAccessedAPICategory"), m) for a in p.get("NSPrivacyAccessedAPITypes", []) for m in a.get("NSPrivacyAccessedAPITypeReasons", [])}
    for m in ("UserDefaults", "CA92.1"), ("FileTimestamp", "C617.1"): cer(m in motive, f"PrivacyInfo: lipsește motivul {m[1]} pentru {m[0]}")
    date = p.get("NSPrivacyCollectedDataTypes", [])
    cer(date, "PrivacyInfo: nu spune ce date se strâng")
    for d in date: cer(d.get("NSPrivacyCollectedDataTypeLinked") is True and d.get("NSPrivacyCollectedDataTypeTracking") is False and d.get("NSPrivacyCollectedDataTypePurposes"), f"PrivacyInfo: {d.get('NSPrivacyCollectedDataType')} nu e completat")
    cer(p.get("NSPrivacyTracking") is False, "PrivacyInfo: NSPrivacyTracking trebuie să fie false")
    return g


if __name__ == "__main__":
    g = greseli(*sys.argv[1:])
    for x in g: print("error:", x)
    if g: sys.exit(1)
    print("Aplicația e gata de trimis.")
