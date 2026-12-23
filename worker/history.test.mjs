import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.mjs";

const env = { BETA_PASSWORD: "local-password", PGYER_API_KEY: "dummy-api-key", PGYER_APP_KEY: "dummy-app" };
const buildKey = "1".repeat(32);
const originalFetch = globalThis.fetch;
async function check(currentVersionName, currentVersionCode, buildVersion, buildVersionNo, failed = false) {
  const body = JSON.stringify({ password: env.BETA_PASSWORD, currentVersionName, currentVersionCode });
  const request = new Request("https://example.invalid/check", { method: "POST", body, headers: { "content-length": String(body.length) } });
  globalThis.fetch = async (url, init) => {
    const respond = data => Response.json({code: 0, data});
    if (url.endsWith("/check")) return respond({
      appKey: env.PGYER_APP_KEY, buildHaveNewVersion: true, buildVersion, buildVersionNo,
      buildUpdateDescription: "新增项目报销", downloadURL: "https://www.pgyer.com/app/installUpdate/" + buildKey + "?sig=local"
    });
    if (failed) throw Error("history offline");
    assert.ok(url.endsWith("/app/view"));
    return respond({buildIdentifier: "com.foldledger.app", ...(init.body.has("buildKey")
      ? {buildKey, buildVersion: "0.1.99", buildVersionNo: 105, buildUpdateDescription: "新增清单\n优化搜索\n第三条"}
      : {otherApps: [{buildVersion: "0.1.99", buildKey}, {buildVersion, buildKey}]})});
  };
  try {
    const response = await worker.fetch(request, env);
    assert.equal(response.status, 200);
    return (await response.json()).updateLog;
  } finally { globalThis.fetch = originalFetch; }
}

test("descending notes exclude installed and latest releases", async () => {
  const log = await check("0.1.95", 97, "0.1.98", 104, true);
  assert.deepEqual(log.split("\n").map(line => line.split(" · ")[0]), ["新增项目报销","v0.1.97","v0.1.96"]);
  assert.equal(await check("0.1.97", 99, "0.1.98", 104), "新增项目报销");
  assert.equal(await check("0.1.98", 102, "0.1.98", 104), "新增项目报销");
});
test("new historical builds supply only their first two highlights", async () => {
  assert.equal(await check("0.1.98", 104, "0.1.100", 106), "新增项目报销\nv0.1.99 · 新增清单，优化搜索");
});
