"""Încarcă fișierele site-ului în Cloudflare Pages și scrie manifestul: python3 incarca.py <folder> <fișier cu permisul temporar>."""
import base64, hashlib, json, os, sys, urllib.request
dosar, permis = sys.argv[1], open(sys.argv[2]).read().strip()
TIP = {".html": "text/html; charset=utf-8", ".svg": "image/svg+xml", ".txt": "text/plain", ".json": "application/json", ".apk": "application/vnd.android.package-archive"}
def cere(cale, corp):
    r = urllib.request.Request("https://api.cloudflare.com/client/v4/pages/assets/" + cale, json.dumps(corp).encode(), {"Authorization": "Bearer " + permis, "Content-Type": "application/json", "User-Agent": "tincont-site"})
    return json.load(urllib.request.urlopen(r, timeout=100))
manifest, fisiere = {}, {}
for n in sorted(os.listdir(dosar)):
    d = open(os.path.join(dosar, n), "rb").read()
    k = hashlib.sha256(d + os.path.splitext(n)[1].encode()).hexdigest()[:32]
    manifest["/" + n] = k; fisiere[k] = (n, d)
for k in cere("check-missing", {"hashes": list(fisiere)})["result"]:
    n, d = fisiere[k]
    print(n, len(d), cere("upload", [{"key": k, "value": base64.b64encode(d).decode(), "metadata": {"contentType": TIP[os.path.splitext(n)[1]]}, "base64": True}])["success"], flush=True)
print("înregistrate", cere("upsert-hashes", {"hashes": list(fisiere)})["success"])
print(json.dumps(manifest))
