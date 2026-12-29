// Site-ul ȚinCont: paginile făcute cu pagini.js, APK-urile, și drumul aplicației spre server, la /api/,
// ca adresa din aplicație să rămână aceeași chiar dacă mutăm serverul.
export default {
  async fetch(cerere, env) {
    const u = new URL(cerere.url), p = u.pathname;
    if (p.startsWith("/api/") || p === "/gata") return env.API.fetch(new Request(u.origin + (p === "/gata" ? p : p.slice(4)) + u.search, cerere));
    if (p === "/descarca") return Response.redirect(u.origin + "/TinCont.apk", 302);
    if (p === "/descarca-pc") return Response.redirect(u.origin + "/TinCont-PC.apk", 302);
    const r = await env.ASSETS.fetch(cerere), h = new Headers(r.headers);
    h.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
    h.set("X-Content-Type-Options", "nosniff");
    h.set("Referrer-Policy", "strict-origin-when-cross-origin");
    if (p.endsWith(".apk") && r.ok) {
      h.set("Content-Type", "application/vnd.android.package-archive");
      h.set("Content-Disposition", `attachment; filename="${p.slice(1)}"`);
    }
    return new Response(r.body, { status: r.status, headers: h });
  },
};
