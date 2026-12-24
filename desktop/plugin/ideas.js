// Contoh proyek di layar sesi baru. Klik = isi kotak tulis, tidak langsung dikirim.
// Ubah daftarnya di ide.js.

const ui = require("@opencode/ui");

const GRUP = require("./ide");

/**
 * @param {object} s  { tab, onTab(i), onPick(text) }
 */
function render(s) {
    const list = GRUP;
    const tab = Math.min(s.tab, Math.max(0, list.length - 1));
    const current = list[tab];
    const kids = [];

    if (list.length) {
        kids.push(ui.text("Mau buat apa?", { size: 13, weight: "semibold", color: "text-base", mt: 4 }));
        kids.push(
            ui.row(
                { gap: 6, wrap: true },
                list.map((g, i) =>
                    ui.box(
                        {
                            key: `tab-${i}`,
                            px: 11,
                            py: 4,
                            radius: 99,
                            fill: i === tab ? "accent" : undefined,
                            border: i === tab ? undefined : "border-base",
                            hover: i === tab ? "accent-hover" : "surface-hover",
                            cursor: "pointer",
                            role: "tab",
                            label: g.nama,
                            onPress: () => s.onTab(i),
                        },
                        [ui.text(g.nama, { size: 12.5, color: i === tab ? "text-on-accent" : "text-base", noWrap: true })]
                    )
                )
            )
        );
    }

    if (current) {
        kids.push(
            ui.box(
                { w: "full", cols: 2, gap: 6 },
                current.ide.slice(0, 6).map((idea, i) =>
                    ui.col(
                        {
                            key: `ide-${tab}-${i}`,
                            px: 12,
                            py: 9,
                            gap: 2,
                            radius: 10,
                            border: "border-weak",
                            hover: "surface-hover",
                            cursor: "pointer",
                            role: "button",
                            label: idea.judul,
                            help: (idea.prompt).slice(0, 400),
                            onPress: () => s.onPick((idea.prompt)),
                        },
                        [
                            ui.text(idea.judul, { size: 13, weight: "semibold", color: "text-strong", truncate: true }),
                            ui.text((idea.ringkas || idea.prompt), { size: 12, color: "text-weak", maxLines: 2 }),
                        ]
                    )
                )
            )
        );
        if (current.catatan) kids.push(ui.text((current.catatan), { size: 12, color: "text-weaker" }));
    }

    return ui.col({ key: "ide-toko", w: "full", gap: 12, mt: 18 }, kids);
}

module.exports = { render };
