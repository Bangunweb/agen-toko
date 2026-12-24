// Menulis provider toko ke config global OpenCode (~/.config/opencode/opencode.json). Server OpenCode memuat ulang file ini otomatis.
//
// Server v2 tidak punya API untuk menulis provider/model, dan Workspace hanya boleh menulis di folder
// proyek; jadi file dibaca/ditulis lewat proses kecil (sh di macOS/Linux, PowerShell di Windows).

const C = require("./const");

/**
 * JSON -> JSON ASCII murni (huruf non-ASCII jadi \\uXXXX), aman lewat stdin PowerShell apa pun code page-nya.
 *
 * JANGAN ganti dengan perulangan per huruf (dulu base64 manual): mesin JS plugin menghentikan SELURUH plugin
 * bila satu potong kerja memakai CPU > 250 ms ("Stopped drawing: The program ran longer than 250ms without
 * awaiting"). Config berisi 200+ model = 35 KB; base64 manual butuh +-1.270 ms, cara ini < 1 ms.
 */
function asciiJson(text) {
    return text.replace(/[^\x00-\x7e]/g, (c) => "\\u" + ("000" + c.charCodeAt(0).toString(16)).slice(-4));
}

function isWindows(App) {
    return String(App.Platform || "").toLowerCase().startsWith("win");
}

const PS = ["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command"];

async function readText(Process, App, path) {
    const r = isWindows(App)
        ? await Process.RunAsync({
              program: "powershell.exe",
              args: PS.concat([
                  "[Console]::OutputEncoding=[Text.Encoding]::UTF8; if (Test-Path -LiteralPath $env:TOKO_FILE) { [IO.File]::ReadAllText($env:TOKO_FILE) }",
              ]),
              env: { TOKO_FILE: path },
              timeout: 30,
          })
        : await Process.RunAsync({ program: "/bin/sh", args: ["-c", '[ ! -f "$TOKO_FILE" ] || cat "$TOKO_FILE"'], env: { TOKO_FILE: path }, timeout: 15 });
    if (!r.ok) throw new Error(`Config OpenCode tidak bisa dibaca: ${r.error || r.stderr || r.code}`);
    return r.stdout || "";
}

/** Tulis atomik (berkas sementara lalu ganti nama); folder dibuat bila belum ada; izin 600 di Unix. */
async function writeText(Process, App, path, text) {
    const r = isWindows(App)
        ? await Process.RunAsync({
              program: "powershell.exe",
              args: PS.concat([
                  "$ErrorActionPreference='Stop'; $d=[IO.Path]::GetDirectoryName($env:TOKO_FILE); [IO.Directory]::CreateDirectory($d) | Out-Null; " +
                      "$s=[Console]::In.ReadToEnd().Trim([char]0xFEFF); if ($s.Trim().Length -lt 2) { throw 'isi config kosong' }; $t=$env:TOKO_FILE+'.tmp-toko'; " +
                      "[IO.File]::WriteAllText($t,$s,(New-Object Text.UTF8Encoding $false)); Move-Item -LiteralPath $t -Destination $env:TOKO_FILE -Force",
              ]),
              env: { TOKO_FILE: path },
              stdin: asciiJson(text),
              timeout: 30,
          })
        : await Process.RunAsync({
              program: "/bin/sh",
              args: ["-c", 'set -e; mkdir -p "$(dirname "$TOKO_FILE")"; umask 077; cat > "$TOKO_FILE.tmp-toko"; mv -f "$TOKO_FILE.tmp-toko" "$TOKO_FILE"'],
              env: { TOKO_FILE: path },
              stdin: text,
              timeout: 15,
          });
    if (!r.ok) throw new Error(`Config OpenCode tidak bisa ditulis: ${r.error || r.stderr || r.code}`);
}

function join(dir, name, App) {
    const sep = isWindows(App) ? "\\" : "/";
    return dir.endsWith("/") || dir.endsWith("\\") ? dir + name : dir + sep + name;
}

/**
 * Lokasi config global yang dipakai server: dokumen global yang sudah ada, atau opencode.json di folder global.
 * GET /api/config mengembalikan entri dari prioritas terendah (global) ke tertinggi (proyek).
 */
async function locate(Server, App) {
    const res = await Server.RequestAsync("GET", "/api/config");
    const list = res && res.ok && Array.isArray(res.json) ? res.json : null;
    if (!list || !list.length) throw new Error("Server OpenCode belum siap. Coba lagi sebentar.");
    const first = list[0];
    if (first.type === "document" && first.path) return first.path;
    if (first.type === "directory" && first.path) return join(first.path, "opencode.json", App);
    throw new Error("Lokasi config OpenCode tidak ditemukan.");
}

/** @returns {Promise<{path:string, root:object|null}>} root null = bukan JSON murni (JSONC berkomentar): jangan ditimpa. */
async function load(Server, Process, App) {
    const path = await locate(Server, App);
    const text = (await readText(Process, App, path)).trim();
    if (!text) return { path, root: {} };
    try {
        const parsed = JSON.parse(text);
        return { path, root: parsed && typeof parsed === "object" && !Array.isArray(parsed) ? parsed : null };
    } catch (_) {
        return { path, root: null };
    }
}

function currentKey(root) {
    const p = root && root.provider && root.provider[C.PROVIDER];
    const key = p && p.options && p.options.apiKey;
    return typeof key === "string" && key.length >= 20 ? key : null;
}

/** Gabungkan ke config yang ada: setelan lain milik pengguna tetap utuh. */
function apply(root, key, models) {
    const providers = root.provider || (root.provider = {});
    const old = providers[C.PROVIDER] || {};
    const list = models || old.models || { [C.DEFAULT_MODEL]: { name: "Swift" } };
    providers[C.PROVIDER] = Object.assign({}, old, {
        npm: "@ai-sdk/openai-compatible",
        name: C.NAMA,
        options: Object.assign({}, old.options || {}, { baseURL: C.ROUTER, apiKey: key }),
        models: list,
    });
    const known = {};
    for (const id of Object.keys(list)) known[`${C.PROVIDER}/${id}`] = true;
    const fallback = known[`${C.PROVIDER}/${C.DEFAULT_MODEL}`] ? `${C.PROVIDER}/${C.DEFAULT_MODEL}` : Object.keys(known)[0];
    for (const field of ["model", "small_model"]) {
        const v = root[field];
        if (!v || (typeof v === "string" && v.indexOf(`${C.PROVIDER}/`) === 0 && !known[v])) root[field] = fallback;
    }
    // Katalog OpenCode Zen ditagih di luar toko: sembunyikan supaya pengguna awam tidak salah pilih.
    const disabled = (Array.isArray(root.disabled_providers) ? root.disabled_providers : []).filter((p) => p !== C.PROVIDER);
    if (disabled.indexOf("opencode") < 0) disabled.push("opencode");
    root.disabled_providers = disabled;
    if (Array.isArray(root.enabled_providers) && root.enabled_providers.indexOf(C.PROVIDER) < 0) root.enabled_providers.push(C.PROVIDER);
    if (root.share === undefined) root.share = "disabled";
    if (root.$schema === undefined) root.$schema = "https://opencode.ai/config.json";
    return root;
}

function remove(root) {
    if (!root.provider || !root.provider[C.PROVIDER]) return false;
    delete root.provider[C.PROVIDER];
    for (const field of ["model", "small_model"]) {
        if (typeof root[field] === "string" && root[field].indexOf(`${C.PROVIDER}/`) === 0) delete root[field];
    }
    return true;
}

async function save(Process, App, path, root) {
    const text = JSON.stringify(root, null, 2) + "\n";
    // Antivirus/OneDrive kadang mengunci berkas sesaat: coba sekali lagi sebelum menyerah.
    try {
        await writeText(Process, App, path, text);
    } catch (_) {
        await task.wait(1.5);
        await writeText(Process, App, path, text);
    }
}

/** Baca ulang sesudah menulis: benar-benar tersimpan? */
async function saved(Process, App, path, key) {
    try {
        return currentKey(JSON.parse((await readText(Process, App, path)).trim())) === key;
    } catch (_) {
        return false;
    }
}

module.exports = { load, save, saved, apply, remove, currentKey, asciiJson };
