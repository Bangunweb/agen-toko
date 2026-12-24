// Baris akun di bawah kotak tulis sesi baru: email, saldo token, Isi saldo, Ganti akun, Keluar.

const ui = require("@opencode/ui");
const C = require("./const");

const DOT = Object.freeze({ size: 13, color: "text-weaker" });

function link(text, onPress, strong) {
    return ui.box({ key: `akun-${text}`, px: 4, py: 2, radius: 4, hover: "surface-hover", cursor: "pointer", role: "button", label: text, onPress }, [
        ui.text(text, { size: 13, weight: strong ? "semibold" : "regular", color: strong ? "text-interactive" : "text-weak", noWrap: true }),
    ]);
}

/** 1234567 -> "1.234.567" (mesin JS plugin tidak punya Intl/toLocaleString berlocale). */
function ribuan(n) {
    return String(Math.max(0, Math.round(Number(n) || 0))).replace(/\B(?=(\d{3})+(?!\d))/g, ".");
}

/**
 * @param {object} a  { status: "masuk"|"keluar"|"ditolak"|"memeriksa", email?, saldo? }
 * @param {object} act { login(), topup(), logout() }
 */
function render(a, act) {
    const st = (a && a.status) || "memeriksa";
    if (st === "memeriksa") return null;
    const kids = [];
    if (st !== "masuk") {
        kids.push(ui.text(st === "ditolak" ? "Kunci di komputer ini tidak berlaku lagi." : `Belum masuk ke akun ${C.NAMA}.`, { size: 13, color: "text-weak" }));
        kids.push(link("Masuk", act.login, true));
    } else {
        const low = (Number(a.saldo) || 0) < C.LOW_BALANCE;
        if (a.email) kids.push(ui.text(a.email, { size: 13, color: "text-weaker", truncate: true, shrink: true }));
        if (a.email) kids.push(ui.text("·", DOT));
        kids.push(ui.text(`Saldo ${ribuan(a.saldo)} token`, { size: 13, weight: "semibold", color: low ? "status-danger" : "text-base", noWrap: true }));
        kids.push(link("Isi saldo", act.topup, true));
        kids.push(ui.text("·", DOT));
        kids.push(link("Ganti akun", act.login, false));
        kids.push(link("Keluar", act.logout, false));
    }
    return ui.row({ key: "bw-akun", w: "full", gap: 6, align: "center", justify: "center", wrap: true, mt: 6 }, kids);
}

module.exports = { render, ribuan };
