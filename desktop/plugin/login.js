// Dialog masuk: persetujuan di browser (akun toko) atau tempel kunci API.
// Hanya tampilan; langkah-langkahnya dijalankan babak aplikasi (app.js) .

const ui = require("@opencode/ui");
const C = require("./const");
const logo = require("./logo");
const cta = require("./tombol");

const T = Object.freeze;
const TITLE = T({ size: 22, weight: "bold", color: "text-strong", tracking: -0.3 });
const BODY = T({ w: "full", size: 13.5, color: "text-weak", lineHeight: 20, wrap: true });
const NOTE = T({ size: 12, color: "text-weaker" });

function header(title) {
    return ui.row({ gap: 12, align: "center" }, [logo(40), ui.text(title, TITLE)]);
}

function warn(text) {
    return ui.col({ w: "full", px: 12, py: 10, radius: 8, fill: "status-danger-bg", border: "status-danger" }, [
        ui.text(text, { w: "full", size: 13, color: "status-danger-strong", wrap: true }),
    ]);
}

/** Keterangan biasa (mis. alasan diminta masuk lagi): bukan galat, jadi tidak merah. */
function info(text) {
    return ui.col({ w: "full", px: 12, py: 10, radius: 8, fill: "accent-subtle", border: "border-weak" }, [
        ui.text(text, { w: "full", size: 13, color: "text-base", lineHeight: 19, wrap: true }),
    ]);
}

/**
 * @param {object} s  state login dari app.js: { step, code?, url?, message?, name?, reason? }
 * @param {object} a  aksi: { start(), useKey(text), open(url), close() }
 * @param {Editor} keyEditor
 */
function render(s, a, keyEditor) {
    const step = (s && s.step) || "intro";
    const rows = [];

    if (step === "starting" || step === "checking") {
        rows.push(header(step === "checking" ? "Memeriksa akun…" : "Menyiapkan…"));
        rows.push(ui.row({ w: "full", py: 24, center: true }, [ui.loader({})]));
    } else if (step === "waiting") {
        rows.push(header("Izinkan di browser"));
        rows.push(ui.text("Browser sudah dibuka. Pastikan kode di sana sama, lalu klik Izinkan.", BODY));
        rows.push(
            ui.box({ w: "full", py: 16, radius: 12, fill: "surface-2", border: "border-weak", center: true }, [
                ui.text(String(s.code || ""), { size: 34, weight: "bold", mono: true, tracking: 3, color: "text-strong", selectable: true }),
            ])
        );
        rows.push(ui.row({ w: "full", center: true, gap: 8 }, [ui.loader({}), ui.text("Menunggu persetujuan…", NOTE)]));
        rows.push(
            ui.row({ w: "full", gap: 8, justify: "end" }, [
                ui.button({ text: "Batal", variant: "ghost", onPress: () => a.close() }),
                ui.button({ text: "Buka browser lagi", variant: "outline", onPress: () => a.open(s.url) }),
            ])
        );
    } else if (step === "done") {
        rows.push(header(s.name ? `Tersambung, ${s.name}` : "Tersambung"));
        rows.push(ui.text(`AI siap dipakai. Pilih folder proyek lalu mulai mengobrol. Kalau nama model di bawah kotak tulis bukan dari ${C.NAMA}, klik namanya lalu pilih ${C.NAMA}.`, BODY));
        rows.push(ui.row({ w: "full", justify: "end" }, [cta("mulai", "Mulai", () => a.close())]));
    } else {
        rows.push(header(step === "error" ? "Belum berhasil" : `Masuk ke ${C.NAMA}`));
        if (step === "error") rows.push(warn(String(s.message || "Terjadi kesalahan. Coba lagi.")));
        else {
            rows.push(ui.text(`Pakai akun ${C.HOST}. Belum punya? Bisa daftar di halaman yang terbuka. Saldonya sama dengan di website.`, BODY));
            if (s.reason) rows.push(info(s.reason));
        }
        rows.push(cta("masuk", step === "error" ? "Coba lagi" : "Masuk lewat browser", () => a.start(), { full: true, size: "large" }));
        rows.push(ui.divider({}));
        rows.push(ui.text("Sudah punya kunci API?", { size: 12.5, weight: "semibold", color: "text-base" }));
        rows.push(
            ui.row({ w: "full", gap: 8 }, [
                ui.field({ editor: keyEditor, placeholder: "Tempel kunci API", mono: true, grow: 1, onSubmit: (e) => a.useKey(e.text || "") }),
                ui.button({ text: "Pakai", variant: "outline", onPress: () => a.useKey(keyEditor.Text()) }),
            ])
        );
        rows.push(ui.row({ w: "full", justify: "end" }, [ui.button({ text: "Nanti saja", variant: "ghost-muted", onPress: () => a.close() })]));
    }
    rows.push(ui.text("Kunci disimpan di komputer ini saja.", NOTE));
    return ui.col({ w: "full", pad: 24, gap: 14 }, rows);
}

module.exports = { render };
