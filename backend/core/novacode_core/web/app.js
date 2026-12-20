"use strict";
const $ = id => document.getElementById(id);
let token = location.hash.slice(1);
history.replaceState(null, "", location.pathname);
if (token) sessionStorage.setItem("novacode-token", token);
else token = sessionStorage.getItem("novacode-token") || "";
let state, cliState, accountState, selectedJob = null, tab = "providers", editing = null, busy = false, editorGeneration = 0;
const text = (tag, value, cls) => {
  const element = document.createElement(tag);
  element.textContent = value;
  if (cls) element.className = cls;
  return element;
};
function setBusy(value) {
  busy = value;
  document.querySelectorAll("button").forEach(button => { button.disabled = value || button.dataset.locked === "true"; });
}
async function api(path, body) {
  const response = await fetch("/switch/" + path, {
    method: body === undefined ? "GET" : "POST",
    headers: {Authorization: "Bearer " + token, "Content-Type": "application/json"},
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "error",
  });
  const result = await response.json();
  if (!response.ok) throw new Error(result.message || "请求失败");
  return result;
}
async function run(work) {
  if (busy) return;
  setBusy(true); $("status").textContent = "正在处理…";
  try { await work(); $("status").textContent = tab === "clis" && cliState?.busy ? "后台操作进行中；离开页面后任务继续" : "已完成"; }
  catch (error) { $("status").textContent = error.message; }
  finally { setBusy(false); }
}
function action(container, title, handler) {
  const button = text("button", title);
  button.addEventListener("click", handler); container.append(button);
  return button;
}
function openEditor(row) {
  editorGeneration++;
  editing = row;
  const form = $("entry-form");
  form.reset(); $("editor-error").textContent = "";
  const resource = tab === "resources";
  $("editor-title").textContent = resource ? "编辑扩展" : "编辑供应商";
  $("kind-row").hidden = !resource; $("content-row").hidden = !resource;
  $("provider-fields").hidden = resource;
  for (const name of ["name", "baseUrl", "model", "kind", "content", "authMode", "protocol"]) {
    if (row[name]) form.elements[name].value = row[name];
  }
  form.elements.kind.querySelector('[value="prompt"]').disabled = $("cli").value === "opencode";
  if (!row.protocol) form.elements.protocol.value = {claude: "anthropic", gemini: "gemini"}[$("cli").value] || "openai";
  $("model-options").replaceChildren(); $("model-status").textContent = "";
  updateAuthFields();
  form.elements.content.required = resource;
  $("editor").showModal();
}
function render() {
  if (!state) return;
  $("cli").parentElement.hidden = ["clis", "accounts"].includes(tab);
  if (tab === "clis") { renderClis(); return; }
  if (tab === "accounts") { renderAccounts(); return; }
  const cli = $("cli").value, resource = tab === "resources", backup = tab === "backups";
  $("title").textContent = backup ? "备份与恢复" : resource ? "MCP · 提示词 · Skills" : "供应商";
  $("subtitle").textContent = backup ? "恢复修改前的配置；先恢复较新的备份" : resource ? "添加配置后点击启用；MCP 与 Skills 请先审阅内容" : "统一管理地址、模型和 API Key";
  $("add").hidden = backup; $("add").textContent = resource ? "添加扩展" : "添加供应商";
  $("current").hidden = backup; $("current").textContent = resource ? "从仓库导入 Skill" : "读取现有配置";
  document.querySelectorAll("[data-tab]").forEach(button => button.classList.toggle("selected", button.dataset.tab === tab));
  const entries = $("entries"); entries.replaceChildren();
  const rows = backup ? state.backups : state[tab].filter(row => row.cli === cli);
  if (!rows.length) entries.append(text("p", "暂无条目。添加配置后即可使用。", "empty"));
  for (const row of rows) {
    const card = text("article", "", "card"), actions = text("div", "", "actions");
    if (backup) {
      card.append(text("h3", row.label), text("p", new Date(row.created * 1000).toLocaleString()));
      action(actions, "恢复", () => mutate("backups/restore", row.id));
    } else {
      const active = resource ? row.enabled : state.active[cli] === row.id;
      card.append(text("h3", row.name + (active ? " · 已启用" : "")));
      if (resource) card.append(text("p", row.kind), text("pre", row.content.length > 400 ? row.content.slice(0, 400) + "…" : row.content));
      else card.append(text("p", row.authMode === "official" ? "官方账号" : row.model), text("p", row.baseUrl, "endpoint"));
      action(actions, active && resource ? "停用" : "启用", () => mutate(resource ? "resources/toggle" : "providers/activate", row.id));
      action(actions, "编辑", () => openEditor(row));
      if (resource && row.kind === "mcp") action(actions, "测试连接", () => run(async () => {
        const result = await api("mcp/test", {id: row.id});
        card.append(text("p", result.connected ? "连接成功 · " + (result.server || "MCP") : "连接失败"));
      }));
      if (resource && row.kind === "skill" && row.source) action(actions, "更新仓库 Skill", () => {
        if (confirm("从来源仓库更新 Skill 内容和附属文件？")) run(async () => { state = await api("skills/update", {id: row.id}); render(); });
      });
      if (!active) action(actions, "删除", () => mutate(tab + "/delete", row.id));
    }
    card.append(actions); entries.append(card);
  }
}
function mutate(path, id) {
  if (!confirm("将修改本机 CLI 配置并自动备份。请先结束当前任务。继续？")) return;
  run(async () => { state = await api(path, {id}); render(); });
}
$("refresh").addEventListener("click", () => run(async () => {
  if (tab === "clis") cliState = await api("clis"); else if (tab === "accounts") accountState = await api("accounts"); else state = await api("state");
  render();
}));
$("cli").addEventListener("change", render);
document.querySelectorAll("[data-tab]").forEach(button => button.addEventListener("click", () => {
  tab = button.dataset.tab; render();
  if (tab === "clis") run(async () => { cliState = await api("clis"); render(); });
  if (tab === "accounts") run(async () => { accountState = await api("accounts"); render(); });
}));
$("add").addEventListener("click", () => openEditor(tab === "providers" ? {...state.presets.find(row => row.cli === $("cli").value)} : {}));
$("cancel").addEventListener("click", () => $("editor").close());
$("entry-form").addEventListener("submit", async event => {
  event.preventDefault(); if (busy) return;
  setBusy(true);
  const data = {...editing, ...Object.fromEntries(new FormData(event.target)), cli: $("cli").value};
  try { state = await api(tab + "/save", data); $("editor").close(); render(); $("status").textContent = "已保存"; }
  catch (error) { $("editor-error").textContent = error.message; }
  finally { setBusy(false); }
});
$("current").addEventListener("click", () => {
  if (tab === "resources") { $("skill-error").textContent = ""; $("skill-import").showModal(); }
  else run(async () => { state = await api("providers/import-current", {cli: $("cli").value}); render(); });
});
$("export").addEventListener("click", () => {
  if (!confirm("导出文件含 API Key，请将其保存在私密位置。继续？")) return;
  run(async () => {
    const result = await api("export", {}), blob = new Blob([JSON.stringify(result.data, null, 2)], {type: "application/json"});
    const url = URL.createObjectURL(blob), link = document.createElement("a");
    link.href = url; link.download = "novacode-config.json"; link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  });
});
$("import").addEventListener("click", () => $("import-file").click());
$("import-file").addEventListener("change", event => {
  const file = event.target.files[0]; event.target.value = "";
  if (!file) return;
  run(async () => {
    if (file.size > 8 * 1024 * 1024) throw new Error("文件超过 8 MiB");
    state = await api("import", {data: JSON.parse(await file.text())}); render();
  });
});
const cliActions = {install: "安装", upgrade: "升级 / 修复", uninstall: "卸载", check: "检查更新"};
const jobStates = {queued: "等待执行", running: "正在执行", succeeded: "已完成", failed: "失败", interrupted: "已中断"};
function requestCli(row, command) {
  const explanation = command === "uninstall" ? "删除 NovaCode 托管的程序文件，保留账号、配置、工作区和外部安装。" : "从官方来源安装当前版本到独立托管目录；升级失败保留原版本。";
  if (command !== "check" && !confirm(`${cliActions[command]} ${row.name}？\n${explanation}\n来源：${row.source}\n请先结束该 CLI 的当前任务。`)) return;
  const operation = {cli: row.id, action: command, requestId: crypto.randomUUID().replaceAll("-", "")};
  run(async () => { cliState = await api("clis/action", operation); render(); });
}
function renderClis() {
  $("title").textContent = "CLI 安装、升级与卸载";
  $("subtitle").textContent = "后台执行 · 版本检测 · 官方来源 · 操作日志";
  $("add").hidden = true; $("current").hidden = true;
  document.querySelectorAll("[data-tab]").forEach(button => button.classList.toggle("selected", button.dataset.tab === tab));
  const entries = $("entries"); entries.replaceChildren();
  if (!cliState) { entries.append(text("p", "正在读取 CLI 状态…")); return; }
  entries.append(text("p", "托管启动器目录：" + cliState.managedBin + "。请将此目录加入终端 PATH。", "note"));
  if (cliState.nodeVersion) entries.append(text("p", "Node.js " + cliState.nodeVersion));
  if (cliState.jobs.length) {
    const history = text("article", "", "card cli-history"); history.append(text("h3", "最近操作"));
    for (const job of cliState.jobs.slice(0, 5)) {
      const name = cliState.clis.find(row => row.id === job.cli)?.name || job.cli;
      action(history, `${name} · ${cliActions[job.action]} · ${jobStates[job.status]} · 日志`, () => {
        selectedJob = job.id; renderCliLog(); $("cli-log").showModal();
      });
    }
    entries.append(history);
  }
  for (const row of cliState.clis) {
    const card = text("article", "", "card"), actions = text("div", "", "actions");
    card.append(text("h3", row.name), text("p", row.managed ? row.healthy ? "NovaCode 托管" : "托管程序需要修复" : row.installed ? "外部安装" : "尚未安装"));
    card.append(text("p", "当前版本：" + (row.version || "未检测")), text("p", "来源：" + row.source, "endpoint"));
    if (row.latestVersion) card.append(text("p", "最新版本：" + row.latestVersion));
    if (row.nodeRequired) card.append(text("p", "Node.js " + row.nodeRequired));
    if (row.externalPath) card.append(text("p", "外部路径：" + row.externalPath, "endpoint"));
    if (row.installed && !row.managed) card.append(text("p", "可安装独立托管副本。外部安装请使用原安装方式升级或卸载。"));
    if (row.note) card.append(text("p", row.note));
    if (row.checkError) card.append(text("p", row.checkError));
    const install = action(actions, row.managed ? "升级 / 修复" : row.installed ? "安装托管副本" : "安装", () => requestCli(row, row.managed ? "upgrade" : "install"));
    const buttons = [install, action(actions, "检查更新", () => requestCli(row, "check"))];
    if (row.managed) buttons.push(action(actions, "卸载", () => requestCli(row, "uninstall")));
    for (const button of buttons) { button.dataset.locked = String(cliState.busy); button.disabled = busy || cliState.busy; }
    card.append(actions); entries.append(card);
  }
  renderCliLog();
}
function renderCliLog() {
  const job = cliState?.jobs.find(row => row.id === selectedJob);
  if (!job) return;
  $("cli-log-status").textContent = jobStates[job.status] + (job.error ? " · " + job.error : "");
  const output = job.log || "等待日志…";
  if ($("cli-log-output").textContent !== output) $("cli-log-output").textContent = output;
  $("cli-retry").hidden = !["failed", "interrupted"].includes(job.status);
  $("cli-retry").dataset.locked = String(cliState.busy);
  $("cli-retry").disabled = busy || cliState.busy;
}
$("cli-log-close").addEventListener("click", () => $("cli-log").close());
$("cli-retry").addEventListener("click", () => {
  const job = cliState.jobs.find(row => row.id === selectedJob), row = cliState.clis.find(row => row.id === job?.cli);
  if (row) { $("cli-log").close(); requestCli(row, job.action); }
});
function updateAuthFields() {
  const form = $("entry-form"), official = form.elements.authMode.value === "official", apiMode = tab === "providers" && !official;
  $("api-fields").hidden = official; $("official-hint").hidden = !official;
  form.elements.baseUrl.required = apiMode; form.elements.model.required = apiMode;
  form.elements.apiKey.required = apiMode && !editing?.hasApiKey;
  for (const name of ["baseUrl", "model", "apiKey", "protocol"]) form.elements[name].disabled = !apiMode;
}
$("entry-form").elements.authMode.addEventListener("change", updateAuthFields);
$("fetch-models").addEventListener("click", async () => {
  if (busy) return;
  const generation = editorGeneration, form = $("entry-form");
  setBusy(true); $("model-status").textContent = "正在获取…";
  try {
    const result = await api("models", {...editing, cli: $("cli").value, baseUrl: form.elements.baseUrl.value, apiKey: form.elements.apiKey.value, protocol: form.elements.protocol.value});
    if (generation !== editorGeneration || !$("editor").open) return;
    $("model-options").replaceChildren(...result.models.map(row => { const option = document.createElement("option"); option.value = row.id; option.label = row.name || row.id; return option; }));
    $("model-status").textContent = result.models.length ? `已获取 ${result.models.length} 个模型，在模型 ID 中搜索选择。` : "未返回模型，可手动输入。";
  } catch (error) { if (generation === editorGeneration) $("model-status").textContent = error.message; }
  finally { setBusy(false); }
});
$("skill-cancel").addEventListener("click", () => $("skill-import").close());
$("skill-form").addEventListener("submit", async event => {
  event.preventDefault(); if (busy) return;
  const values = Object.fromEntries(new FormData(event.target));
  setBusy(true);
  try { state = await api("skills/import", {cli: $("cli").value, name: values.name, source: {repository: values.repository, path: values.path, ref: values.ref}}); $("skill-import").close(); render(); }
  catch (error) { $("skill-error").textContent = error.message; }
  finally { setBusy(false); }
});
function accountAction(cli, command, input) {
  if (["login", "logout"].includes(command) && !confirm(command === "login" ? "切换到官方账号配置并启动 CLI 登录？" : "退出该 CLI 的官方账号？")) return;
  run(async () => { accountState = await api("accounts/" + command, {cli, ...(input !== undefined ? {input} : {})}); render(); });
}
function renderAccounts() {
  $("title").textContent = "官方账号"; $("subtitle").textContent = "使用官方 CLI 登录 · 浏览器授权 · 交互输入 · 取消与退出";
  $("add").hidden = true; $("current").hidden = true;
  document.querySelectorAll("[data-tab]").forEach(button => button.classList.toggle("selected", button.dataset.tab === tab));
  const entries = $("entries"); if (entries.contains(document.activeElement) && document.activeElement.tagName === "INPUT") return;
  entries.replaceChildren();
  if (!accountState) { entries.append(text("p", "正在读取账号状态…")); return; }
  for (const row of accountState.accounts) {
    const card = text("article", "", "card"), actions = text("div", "", "actions"), job = row.job || {};
    card.append(text("h3", {claude: "Claude Code", codex: "Codex", gemini: "Gemini CLI", opencode: "OpenCode"}[row.cli]), text("p", row.credentialsPresent ? "存在官方凭据（未验证远程有效性）" : "尚未登录"));
    if (job.status) card.append(text("p", {running: "登录进行中", completed: "授权进程结束", failed: "登录失败", cancelled: "已取消", timed_out: "登录超时"}[job.status] || job.status));
    if (job.log) {
      card.append(text("pre", job.log));
      for (const value of new Set(job.log.match(/https?:\/\/[^\s<>"']+/g) || [])) {
        try { const url = new URL(value); if (url.protocol !== "https:" || url.username || url.password) continue; const link = text("a", "打开授权页面"); link.href = url.href; link.target = "_blank"; link.rel = "noopener noreferrer"; card.append(link); } catch {}
      }
    }
    if (job.status === "running") {
      const input = document.createElement("input"); input.placeholder = "输入授权流程所需内容"; input.autocomplete = "off";
      card.append(input); action(actions, "发送", () => accountAction(row.cli, "input", input.value)); action(actions, "取消登录", () => accountAction(row.cli, "cancel"));
    } else action(actions, "登录 / 重试", () => accountAction(row.cli, "login"));
    if (row.credentialsPresent) action(actions, "退出登录", () => accountAction(row.cli, "logout"));
    card.append(actions); entries.append(card);
  }
}
setInterval(async () => {
  if (tab === "accounts" && !busy) {
    try { accountState = await api("accounts"); if (tab === "accounts") render(); } catch (error) { $("status").textContent = error.message; }
    return;
  }
  if (tab !== "clis" || !cliState?.busy || busy) return;
  try { cliState = await api("clis"); render(); $("status").textContent = cliState.busy ? "后台操作进行中…" : "操作已结束，点击日志查看结果"; }
  catch (error) { $("status").textContent = error.message; }
}, 1500);
run(async () => { state = await api("state"); render(); });
