// Tema aleasă se pune înainte de primul desen, ca pagina să nu clipească.
try { const t = localStorage.getItem("tema"); if (t) document.documentElement.dataset.tema = t; } catch {}
