#!/usr/bin/env node
/**
 * Site izleme (.github/workflows/site-izleme.yml). Uygulama canlı siteyi açtığı için site kapanırsa uygulama da açılmaz.
 *
 * Bu depo ve kayıtları HERKESE AÇIK: yalnızca "açık mı" bilgisi yazılır. Sitenin iç uyarıları (kota, şikâyet, anahtar)
 * burada ne okunur ne yazdırılır; onları site kendi saatlik kontrolüyle yöneticiye e-postalar.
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

/** Saf değerlendirme: ana sayfa + /api/health sonucu → sorun listesi (boşsa site açık). */
export function assess(page, health) {
  const bad = [];
  if (page.status !== 200) bad.push(`ana sayfa açılmıyor (${page.error ?? `HTTP ${page.status}`})`);
  else if (!page.text.includes("Styleland")) bad.push("ana sayfa beklenen içeriği göstermiyor");
  if (health.status !== 200) return [...bad, `sağlık ucu yanıt vermiyor (${health.error ?? `HTTP ${health.status}`})`];
  let body;
  try {
    body = JSON.parse(health.text);
  } catch {
    return [...bad, "sağlık ucu okunamadı"];
  }
  if (body?.db?.ok !== true) bad.push("veritabanı yanıt vermiyor");
  if (body?.maintenance?.expired) bad.push("bakım modu süresi geçtiği hâlde açık");
  return bad;
}

export async function run({ fetchImpl = fetch, tries = 3, waitMs = 30_000, path = "/", log = console.log } = {}) {
  let bad = [];
  for (let i = 1; i <= tries; i++) {
    const [page, health] = await Promise.all([get(BASE + path, fetchImpl), get(`${BASE}/api/health`, fetchImpl)]);
    bad = assess(page, health);
    log(`${i}. deneme: ${bad.length ? bad.join("; ") : `site açık (ana sayfa ${page.ms} ms, sağlık ${health.ms} ms)`}`);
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
