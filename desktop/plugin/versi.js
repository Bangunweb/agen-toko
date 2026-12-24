// Pemberitahuan versi baru. Updater bawaan OpenCode dimatikan (feed-nya memasang OpenCode resmi dan
// menolak build tanpa tanda tangan), jadi aplikasi cukup memberi tahu lalu membuka halaman unduhan.
// Sumber: rilis terbaru GitHub repo ini (bukan draft/prerelease).

const C = require("./const");

function parts(v) {
    return String(v || "")
        .replace(/^v/, "")
        .split(/[.-]/)
        .slice(0, 3)
        .map((x) => parseInt(x, 10) || 0);
}

function newer(a, b) {
    const pa = parts(a);
    const pb = parts(b);
    for (let i = 0; i < 3; i++) if (pa[i] !== pb[i]) return pa[i] > pb[i];
    return false;
}

/**
 * @param {object} s { Http, App, Toast, Notifications, System, seen: StoreValue<string> }
 * @param {boolean} manual dipanggil dari perintah: selalu beri jawaban
 */
async function check(s, manual) {
    if (!C.REPO) return;
    const res = await s.Http.FetchAsync({
        url: `https://api.github.com/repos/${C.REPO}/releases/latest`,
        headers: { Accept: "application/vnd.github+json", "User-Agent": `aplikasi-toko/${s.App.Version}` },
        timeout: 20,
    });
    const tag = res.ok && res.json && typeof res.json.tag_name === "string" ? res.json.tag_name : null;
    if (!tag) {
        if (manual) s.Toast.Error("Versi baru belum bisa diperiksa", "Periksa sambungan internet lalu coba lagi.");
        return;
    }
    const latest = tag.replace(/^v/, "");
    if (!newer(latest, s.App.Version)) {
        if (manual) s.Toast.Success(`${C.NAMA} sudah versi terbaru`, `Versi ${s.App.Version}`);
        return;
    }
    if (!manual && s.seen.Get() === latest) return; // sudah diberi tahu untuk versi ini
    s.seen.Set(latest);
    const title = `${C.NAMA} ${latest} sudah tersedia`;
    const description = `Versi Anda ${s.App.Version}. Unduh lalu pasang di atas versi lama; data & akun tetap.`;
    s.Toast.Show({ title, description, persistent: true, actions: [{ label: "Unduh", openUrl: `https://github.com/${C.REPO}/releases/latest` }, { label: "Nanti", variant: "secondary" }] });
    s.Notifications.Notify({ id: `toko-versi-${latest}`, title, body: description, onClick: () => s.System.OpenExternal(`https://github.com/${C.REPO}/releases/latest`) });
}

module.exports = { check, newer };
