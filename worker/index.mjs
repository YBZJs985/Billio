const reply = (status, data = { ok: false }) =>
  Response.json(data, { status, headers: { "Cache-Control": "no-store" } });

export default {
  async fetch(request, env) {
    if (new URL(request.url).pathname !== "/check") return reply(404);
    if (request.method !== "POST") return reply(405);
    if (!env.BETA_PASSWORD || !env.PGYER_API_KEY || !env.PGYER_APP_KEY) return reply(503);
    if (Number(request.headers.get("content-length") ?? Infinity) > 2048) return reply(413);
    const body = await request.json().catch(() => null);
    if (typeof body?.password !== "string" || body.password !== env.BETA_PASSWORD) return reply(401);
    const code = body.currentVersionCode;
    if (!Number.isSafeInteger(code) || code < 1) return reply(400);
    try {
      // The check endpoint uses Android versionCode, not the distribution build counter.
      const response = await fetch("https://www.pgyer.com/apiv2/app/check", {
        method: "POST", redirect: "manual", headers: { "Content-Type": "application/x-www-form-urlencoded", "User-Agent": "Billio-Updates/1" },
        body: new URLSearchParams({
          _api_key: env.PGYER_API_KEY, appKey: env.PGYER_APP_KEY, buildVersion: String(code)
        }).toString()
      });
      if (!response.ok) return reply(502);
      const { code: status, data: d } = await response.json();
      const versionCode = Number(d?.buildVersionNo);
      if (status !== 0 || d?.appKey !== env.PGYER_APP_KEY ||
          !Number.isSafeInteger(versionCode) || versionCode < 1) return reply(502);
      const yes = v => [true, 1, "1", "true"].includes(v);
      const forceUpdate = yes(d.needForceUpdate);
      const hasUpdate = versionCode > code && (yes(d.buildHaveNewVersion) || forceUpdate);
      const downloadUrl = hasUpdate ? new URL(d.downloadURL) : null;
      if (downloadUrl && (downloadUrl.origin !== "https://www.pgyer.com" ||
          !/^\/app\/installUpdate\/[a-f0-9]{32}$/i.test(downloadUrl.pathname) || downloadUrl.username || downloadUrl.password || !downloadUrl.searchParams.has("sig") ||
          [...downloadUrl.searchParams.keys()].some(k => k !== "sig" && k !== "forceHttps"))) return reply(502);
      const notes = [String(d.buildUpdateDescription || "").trim()];
      if (hasUpdate && versionCode > code + 1) {
        const history = await intermediateNotes(env, body.currentVersionName, d.buildVersion, code, versionCode);
        notes.push(...history);
      }
      const result = {
        ok: true, hasUpdate, versionCode, versionName: String(d.buildVersion || ""),
        updateLog: notes.join("\n").slice(0,6000),
        downloadUrl: downloadUrl?.href || "", fileSizeBytes: Number(d.buildFileSize) || 0, forceUpdate
      };
      const value = JSON.stringify(result) + (downloadUrl?.searchParams.get("sig") || "");
      if ([env.PGYER_API_KEY, env.BETA_PASSWORD].some(secret => value.includes(secret))) return reply(502);
      return reply(200, result);
    } catch {
      return reply(502);
    }
  }
};

// /app/view returns summaries without the notes. Resolve at most one build per
// intermediate version and keep the original update usable on history errors.
async function intermediateNotes(env, current, latest, code, next) {
  const parts = value => /^\d{1,6}\.\d{1,6}\.\d{1,6}$/.test(value) ? value.split(".").map(Number) : null;
  const compare = (x, y) => x[0] - y[0] || x[1] - y[1] || x[2] - y[2];
  const from = parts(current), to = parts(latest);
  if (!from || !to || compare(to, from) <= 0 ||
      (from[0] === to[0] && from[1] === to[1] && to[2] - from[2] <= 1)) return [];
  const between = name => typeof name === "string" && parts(name) &&
    compare(parts(name), from) > 0 && compare(parts(name), to) < 0;
  const history = new Map([
    [98, "0.1.96", "新增专款荷包与到期核销，优化权限指引"],
    [99, "0.1.97", "优化应用更新与内测切换"],
    [104, "0.1.98", "新增桌面小组件、转账与项目报销，优化自动记账"]
  ].filter(([build, name]) => build > code && build < next && between(name)).map(([, name, text]) => [name, text]));
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 2500);
  async function view(buildKey) {
    const response = await fetch("https://www.pgyer.com/apiv2/app/view", {
      method: "POST", redirect: "manual", signal: controller.signal,
      body: new URLSearchParams({ _api_key: env.PGYER_API_KEY, appKey: env.PGYER_APP_KEY, ...(buildKey ? {buildKey} : {}) })
    });
    if (!response.ok) return null;
    const {code: status, data} = await response.json();
    return status === 0 && data?.buildIdentifier === "com.foldledger.app" ? data : null;
  }
  try {
    const info = await view();
    const selected = new Map();
    for (const row of (info?.otherApps || []).sort((a,b) => b.buildBuildVersion - a.buildBuildVersion)) {
      const name = row.buildVersion;
      if (between(name) && !history.has(name) && !selected.has(name) && /^[a-f0-9]{32}$/i.test(row.buildKey))
        selected.set(name, row.buildKey);
    }
    await Promise.allSettled([...selected].slice(0, 8).map(async ([name, key]) => {
      const item = await view(key);
      if (item?.buildKey !== key || item.buildVersion !== name || !(item.buildVersionNo > code && item.buildVersionNo < next)) return;
      const summary = String(item.buildUpdateDescription || "").split(/\r?\n/).map(s => s.replace(/^[*•·\s-]+/, ""))
        .filter(s => s && !s.includes("://") && !/^v\d+\./.test(s)).slice(0, 2).join("，").slice(0, 45);
      if (summary) history.set(name, summary);
    }));
  } catch { /* Missing history must not block the APK or its release notes. */ }
  finally { clearTimeout(timer); }
  return [...history].sort(([a], [b]) => compare(parts(b), parts(a))).map(([name, text]) => "v" + name + " · " + text);
}
