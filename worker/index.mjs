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
      const result = {
        ok: true, hasUpdate, versionCode, versionName: String(d.buildVersion || ""),
        updateLog: String(d.buildUpdateDescription || "").slice(0,6000),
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
