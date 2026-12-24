// Tombol aksi utama: isian warna merek (token "accent" lewat patch tema).
// Tombol bawaan host varian "primary" tampil putih/kontras; aksi penting (Bayar, Masuk, Coba buat) harus jelas.

const ui = require("@opencode/ui");

/**
 * @param {string} key
 * @param {string} text
 * @param {() => void} onPress
 * @param {{ size?: "small" | "normal" | "large", full?: boolean, disabled?: boolean }} [o]
 */
module.exports = function cta(key, text, onPress, o) {
    const opt = o || {};
    const big = opt.size === "large";
    const small = opt.size === "small";
    return ui.row(
        {
            key,
            w: opt.full ? "full" : undefined,
            px: small ? 10 : 16,
            py: small ? 5 : big ? 11 : 8,
            radius: 8,
            center: true,
            fill: opt.disabled ? "surface-3" : "accent",
            hover: opt.disabled ? undefined : "accent-hover",
            cursor: opt.disabled ? "not-allowed" : "pointer",
            role: "button",
            label: text,
            focusable: !opt.disabled,
            disabled: !!opt.disabled,
            onPress: opt.disabled ? undefined : onPress,
        },
        [ui.text(text, { size: small ? 12.5 : big ? 15 : 13.5, weight: "semibold", color: opt.disabled ? "text-weaker" : "text-on-accent", noWrap: true })]
    );
};
