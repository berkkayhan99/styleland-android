#!/usr/bin/env node
/**
 * Site izleme (.github/workflows/site-izleme.yml). Uygulama canlı siteyi açtığı için site kapanırsa uygulama da açılmaz.
 *
 * Bu depo ve kayıtları HERKESE AÇIK: yalnızca "açık mı" bilgisi yazılır. Sitenin iç uyarıları (kota, şikâyet, anahtar)
 * burada ne okunur ne yazdırılır; onları site kendi saatlik kontrolüyle yöneticiye e-postalar.
 *
 * Yoklanan iki adres (ana sayfa, /api/version) veritabanı istemez: uyuyan veritabanı her yoklamada uyanmasın. Veritabanını
 * sitenin kendi saatlik kontrolü izler.
 *
 * Sorun üç denemede de sürerse iş kırmızı biter ve GitHub depo sahibine e-posta atar (sitenin ayakta olmasına bağlı değil).
 */
import { appendFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const BASE = "https://styleland.com.tr";

async function get(url, fetchImpl) {
  const t = Date.now();
  try {
    const r = await fetchImpl(url, { headers: { "user-agent": "styleland-site-izleme" }, redirect: "follow", signal: AbortSignal.timeout(20_000) });
    return { status: r.status, text: await r.text(), ms: Date.now() - t };
  } catch (e) {
    return { status: 0, text: "", ms: Date.now() - t, error: e?.cause?.code ?? e?.name ?? "hata" };
  }
}

/** Saf değerlendirme: ana sayfa + /api/version sonucu → sorun listesi (boşsa site açık). */
export function assess(page, version) {
  const bad = [];
  if (page.status !== 200) bad.push(`ana sayfa açılmıyor (${page.error ?? `HTTP ${page.status}`})`);
  else if (!page.text.includes("Styleland")) bad.push("ana sayfa beklenen içeriği göstermiyor");
  if (version.status !== 200) return [...bad, `sunucu yanıt vermiyor (${version.error ?? `HTTP ${version.status}`})`];
  try {
    if (JSON.parse(version.text)?.v) return bad;
  } catch {
    // aşağıda bildirilir
  }
  return [...bad, "sunucunun yanıtı okunamadı"];
}

export async function run({ fetchImpl = fetch, tries = 3, waitMs = 30_000, path = "/", log = console.log } = {}) {
  let bad = [];
  for (let i = 1; i <= tries; i++) {
    const [page, version] = await Promise.all([get(BASE + path, fetchImpl), get(`${BASE}/api/version`, fetchImpl)]);
    bad = assess(page, version);
    log(`${i}. deneme: ${bad.length ? bad.join("; ") : `site açık (ana sayfa ${page.ms} ms, sunucu ${version.ms} ms)`}`);
    if (!bad.length) return [];
    if (i < tries) await new Promise((r) => setTimeout(r, waitMs));
  }
  return bad;
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  // DENEME=true: uyarının gerçekten geldiğini sınamak için bilerek olmayan bir sayfaya bakar
  const test = process.env.DENEME === "true";
  const bad = await run(test ? { path: "/izleme-denemesi-olmayan-sayfa", tries: 1 } : {});
  const line = bad.length ? `🔴 ${test ? "DENEME: " : ""}${bad.join("; ")}` : "🟢 Site açık";
  if (bad.length) console.log(`::error::${line}`);
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, `${line}\n`);
  process.exitCode = bad.length ? 1 : 0;
}
