"""Încarcă fișierele site-ului în Cloudflare Pages și scrie manifestul: python3 incarca.py <folder> <fișier cu permisul temporar>."""
import base64, hashlib, json, os, sys, time, urllib.request
dosar, permis = sys.argv[1], open(sys.argv[2]).read().strip()
TIP = {".html": "text/html; charset=utf-8", ".svg": "image/svg+xml", ".png": "image/png", ".txt": "text/plain", ".json": "application/json", ".apk": "application/vnd.android.package-archive",
       ".js": "text/javascript; charset=utf-8", ".mjs": "text/javascript; charset=utf-8", ".css": "text/css; charset=utf-8", ".gz": "application/octet-stream", ".pfb": "application/octet-stream", ".ttf": "font/ttf", ".woff2": "font/woff2"}
def cere(cale, corp):
    r = urllib.request.Request("https://api.cloudflare.com/client/v4/pages/assets/" + cale, json.dumps(corp).encode(), {"Authorization": "Bearer " + permis, "Content-Type": "application/json", "User-Agent": "tincont-site"})
    for i in range(5):   # fișierele mari pică uneori la jumătate
        try: return json.load(urllib.request.urlopen(r, timeout=100))
        except OSError:
            if i == 4: raise
            time.sleep(3 * (i + 1))
manifest, fisiere = {}, {}
for n in sorted(os.path.relpath(os.path.join(r, f), dosar) for r, _, l in os.walk(dosar) for f in l):
    d = open(os.path.join(dosar, n), "rb").read()
    k = hashlib.sha256(d + os.path.splitext(n)[1].encode()).hexdigest()[:32]
    manifest["/" + n] = k; fisiere[k] = (n, d)
for k in cere("check-missing", {"hashes": list(fisiere)})["result"]:
    n, d = fisiere[k]
    print(n, len(d), cere("upload", [{"key": k, "value": base64.b64encode(d).decode(), "metadata": {"contentType": TIP[os.path.splitext(n)[1]]}, "base64": True}])["success"], flush=True)
print("înregistrate", cere("upsert-hashes", {"hashes": list(fisiere)})["success"])
print(json.dumps(manifest))
