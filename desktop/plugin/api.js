// Panggilan HTTP ke alamat toko (lewat layanan Http host, di luar thread UI).

const C = require("./const");

function form(obj) {
    return Object.keys(obj)
        .map((k) => `${encodeURIComponent(k)}=${encodeURIComponent(String(obj[k]))}`)
        .join("&");
}

/** @returns {Promise<{status:number, body:any}>} status 0 = tidak ada jawaban (offline). */
async function call(Http, App, url, opts) {
    const o = opts || {};
    const headers = { Accept: "application/json", "User-Agent": `aplikasi-toko/${App.Version}` };
    if (o.key) headers.Authorization = `Bearer ${o.key}`;
    if (o.headers) Object.assign(headers, o.headers);
    let body;
    if (o.form) {
        headers["Content-Type"] = "application/x-www-form-urlencoded";
        body = form(o.form);
    }
    const res = await Http.FetchAsync({ url, method: o.method || (body ? "POST" : "GET"), headers, body, timeout: o.timeout || 30 });
    let json = res.json;
    if (json === undefined && res.text) {
        try {
            json = JSON.parse(res.text);
        } catch (_) {
            json = undefined;
        }
    }
    return { status: res.status || 0, body: json || {} };
}

function clientName(App) {
    const p = String(App.Platform || "").toLowerCase();
    return p.startsWith("win") ? "Windows" : p.startsWith("mac") || p === "darwin" ? "Mac" : "Linux";
}

module.exports = {
    call,
    clientName,
    account: (Http, App, key) => call(Http, App, `${C.ROUTER}/account`, { key, timeout: 20 }),
    /** Daftar model + harga IDR dari router (format provider OpenCode). */
    models: async (Http, App) => {
        const r = await call(Http, App, `${C.ROUTER}/setup/opencode`, { timeout: 20 });
        const all = (r.body && r.body.config && r.body.config.provider) || {};
        const first = all[Object.keys(all)[0]];
        const m = first && first.models;
        return r.status === 200 && m && typeof m === "object" && Object.keys(m).length ? m : null;
    },
    deviceStart: (Http, App) => call(Http, App, `${C.SITE}/toko/v1/device/start`, { form: { client: clientName(App) } }),
    devicePoll: (Http, App, code) => call(Http, App, `${C.SITE}/toko/v1/device/poll`, { form: { device_code: code } }),
};
