// Logo di dialog masuk: huruf pertama nama aplikasi di kotak warna merek.
const ui = require("@opencode/ui");
const C = require("./const");

/** @param {number} size sisi logo dalam poin */
module.exports = function logo(size) {
    return ui.box({ w: size, h: size, radius: size * 0.27, fill: "accent", center: true, label: C.NAMA, role: "img" }, [
        ui.text(C.NAMA.slice(0, 1).toUpperCase(), { size: size * 0.5, weight: "bold", color: "text-on-accent" }),
    ]);
};
