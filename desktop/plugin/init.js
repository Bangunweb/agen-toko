// Akun toko di aplikasi: masuk (persetujuan di browser), saldo, contoh proyek, dan pemberitahuan versi baru.
const plugin = require("@opencode/plugin");
const ui = require("@opencode/ui");
const C = require("./const");
const api = require("./api");
const config = require("./config");
const ideas = require("./ideas");
const account = require("./account");
const login = require("./login");
const versi = require("./versi");

const pesanGalat = (e) => (e && e.message ? e.message : String(e));

module.exports = plugin.defineWindow((ctx) => {
    const { Models, Http, Store, Composer, Server, Process, App, System, Dialog, Toast, Notifications } = ctx.services;
    const changed = ctx.CreateSignal();
    const akun = Store.Value("akun", /** @type {any} */ ({ status: "memeriksa" }));
    const lowNotified = Store.Value("saldo-diberitahu", "");
    const versiSeen = Store.Value("versi-diberitahu", "");
    const lastCheck = Store.Memory("cek-terakhir", 0);
    const askedLogin = Store.Memory("login-ditawarkan", false);
    const keyEditor = ctx.CreateEditor("");
    let tab = 0;
    let flow = { step: "intro" };
    let flowGen = 0;

    function setFlow(next) {
        flow = next;
        changed.Fire();
    }

    // ---------- akun ----------

    async function refreshAccount() {
        let key = null;
        try {
            key = config.currentKey((await config.load(Server, Process, App)).root);
        } catch (_) {
            return; // server lokal belum siap: coba lagi di putaran berikutnya
        }
        if (!key) {
            akun.Set({ status: "keluar" });
            return changed.Fire();
        }
        const r = await api.account(Http, App, key);
        if (r.status === 401 || r.status === 403) akun.Set({ status: "ditolak" });
        else if (r.status === 200) akun.Set({ status: "masuk", email: r.body.email || "", saldo: Number(r.body.tokens_remaining || 0) });
        else return; // offline: biarkan data lama
        changed.Fire();
        const a = akun.Get();
        const today = new Date(System.Now()).toISOString().slice(0, 10);
        if (a.status === "masuk" && a.saldo < C.LOW_BALANCE && lowNotified.Get() !== today) {
            lowNotified.Set(today);
            const title = a.saldo <= 0 ? "Saldo token habis" : "Saldo token hampir habis";
            const body = `Sisa ${account.ribuan(a.saldo)} token. Isi saldo agar AI tetap bekerja.`;
            Notifications.Notify({ id: `toko-saldo-${today}`, title, body, onClick: () => System.OpenExternal(C.TOPUP) });
            Toast.Show({ title, description: body, variant: "default", duration: 12, actions: [{ label: "Isi saldo", openUrl: C.TOPUP }] });
        }
    }

    /** Segarkan daftar model diam-diam (tulis hanya bila berubah). */
    async function refreshModels() {
        try {
            const { path, root } = await config.load(Server, Process, App);
            const key = config.currentKey(root);
            if (!root || !key) return;
            const models = await api.models(Http, App);
            const old = root.provider[C.PROVIDER].models;
            if (models && JSON.stringify(old) !== JSON.stringify(models)) await config.save(Process, App, path, config.apply(root, key, models));
        } catch (_) {}
    }

    /** Pindahkan kotak tulis ke model toko bila masih memakai model bawaan OpenCode (butuh akun lain). */
    async function pakaiModelToko() {
        for (let i = 0; i < 20; i++) {
            const punya = Models.List().filter((m) => m.providerId === C.PROVIDER);
            if (punya.length && Composer.Active()) {
                const kini = Composer.Model();
                if (kini && String(kini.providerId).indexOf("opencode") !== 0) return;
                const m = punya.find((x) => x.modelId === C.DEFAULT_MODEL) || punya[0];
                Composer.SetModel(C.PROVIDER, m.modelId);
                return;
            }
            await task.wait(1.5); // server memuat ulang config beberapa detik sesudah ditulis
        }
    }

    async function connect(key) {
        const chk = await api.account(Http, App, key);
        if (chk.status === 401 || chk.status === 403) throw new Error("Kunci ditolak. Buat kunci baru di menu Kunci API akun Anda.");
        if (chk.status !== 200) throw new Error(`Kunci belum bisa diperiksa (HTTP ${chk.status || "tanpa jawaban"}). Periksa internet lalu coba lagi.`);
        const { path, root } = await config.load(Server, Process, App);
        if (root === null) throw new Error(`Config OpenCode bukan JSON murni (ada komentar?), tidak ditimpa: ${path}`);
        const models = await api.models(Http, App).catch(() => null);
        await config.save(Process, App, path, config.apply(root, key, models));
        if (!(await config.saved(Process, App, path, key))) throw new Error("Login belum tersimpan di komputer ini. Tutup antivirus sebentar atau coba lagi.");
        akun.Set({ status: "masuk", email: chk.body.email || "", saldo: Number(chk.body.tokens_remaining || 0) });
        task.spawn(pakaiModelToko);
    }

    async function startDeviceFlow() {
        const gen = ++flowGen;
        const alive = () => gen === flowGen && Dialog.IsOpen("masuk");
        try {
            setFlow({ step: "starting" });
            const start = await api.deviceStart(Http, App);
            if (start.status !== 200) throw new Error((start.body.error && start.body.error.message) || `Server sedang sibuk (HTTP ${start.status || "tanpa jawaban"}). Coba lagi.`);
            const url = String(start.body.verification_url || "");
            if (url.indexOf("https://") !== 0) throw new Error("Alamat login tidak dikenal.");
            setFlow({ step: "waiting", code: start.body.user_code, url });
            System.OpenExternal(url);
            const interval = Math.min(Math.max(Number(start.body.interval) || 3, 2), 15);
            const deadline = System.Now() + (Number(start.body.expires_in) || 600) * 1000;
            while (System.Now() < deadline) {
                await task.wait(interval);
                if (!alive()) return;
                const poll = await api.devicePoll(Http, App, String(start.body.device_code));
                if (!alive()) return;
                if (poll.status === 0) continue; // koneksi putus sesaat saat browser di depan itu wajar
                if (poll.body.status === "ok") {
                    setFlow({ step: "checking" });
                    await connect(String(poll.body.api_key));
                    setFlow({ step: "done", name: (poll.body.account && poll.body.account.name) || "" });
                    return;
                }
                if (poll.status === 403) throw new Error("Sambungan ditolak di browser.");
                if (poll.status === 410) throw new Error("Kode kedaluwarsa. Coba lagi.");
            }
            throw new Error("Kode kedaluwarsa. Coba lagi.");
        } catch (e) {
            if (gen === flowGen) setFlow({ step: "error", message: pesanGalat(e) });
        }
    }

    async function useKey(raw) {
        const key = String(raw || "").replace(/\s+/g, "");
        if (key.length < 20) return setFlow({ step: "error", message: "Kunci API tidak lengkap. Salin lagi dari menu Kunci API." });
        const gen = ++flowGen;
        try {
            setFlow({ step: "checking" });
            await connect(key);
            keyEditor.SetText("");
            if (gen === flowGen) setFlow({ step: "done", name: "" });
        } catch (e) {
            if (gen === flowGen) setFlow({ step: "error", message: pesanGalat(e) });
        }
    }

    function openLogin(reason) {
        flowGen++;
        setFlow({ step: "intro", reason: reason || "" });
        Dialog.Open("masuk");
    }

    async function logout() {
        const ok = await Dialog.ConfirmAsync({
            title: `Keluar dari akun ${C.NAMA}?`,
            body: "AI tidak bisa dipakai di komputer ini sampai Anda masuk lagi.",
            confirmLabel: "Keluar",
            destructive: true,
        });
        if (!ok) return;
        try {
            const { path, root } = await config.load(Server, Process, App);
            if (root && config.remove(root)) await config.save(Process, App, path, root);
            akun.Set({ status: "keluar" });
            changed.Fire();
            openLogin();
        } catch (e) {
            Toast.Error("Gagal keluar", pesanGalat(e));
        }
    }

    ctx.AddDialog({
        id: "masuk",
        title: `Masuk ke ${C.NAMA}`,
        size: "normal",
        render: (view) =>
            view.Memo("masuk", `${changed.Version()}:${keyEditor.Version()}`, () =>
                login.render(flow, { start: startDeviceFlow, useKey, open: (u) => System.OpenExternal(u), close: () => Dialog.Close() }, keyEditor)
            ),
        onDismiss: () => {
            flowGen++;
            void refreshAccount();
        },
    });

    // ---------- tampilan sesi baru ----------

    ctx.AddSlot({
        id: "beranda",
        at: "new-session.composer.after",
        render: (view) =>
            view.Memo("beranda", `${changed.Version()}:${tab}:${akun.Version()}`, () =>
                ui.col({ w: "full", gap: 4 }, [
                    account.render(akun.Get(), { login: () => openLogin(), topup: () => System.OpenExternal(C.TOPUP), logout }),
                    ideas.render({
                        tab,
                        onTab: (i) => {
                            tab = i;
                            changed.Fire();
                        },
                        onPick: (text) => {
                            Composer.SetText(text);
                            Composer.Focus();
                        },
                    }),
                ])
            ),
    });

    // ---------- perintah ----------

    ctx.AddCommand({ id: "masuk", title: "Akun: Masuk / ganti akun", keywords: "login akun kunci", run: () => openLogin() });
    ctx.AddCommand({ id: "isi-saldo", title: "Akun: Isi saldo", keywords: "topup saldo token bayar", run: () => System.OpenExternal(C.TOPUP) });
    ctx.AddCommand({ id: "keluar", title: "Akun: Keluar", keywords: "logout", run: () => void logout() });
    if (C.REPO) ctx.AddCommand({ id: "versi", title: `${C.NAMA}: Periksa versi baru`, keywords: "update pembaruan", run: () => void versi.check({ Http, App, Toast, Notifications, System, seen: versiSeen }, true) });

    // ---------- berkala ----------

    const uji = App.Arg("toko-uji"); // uji tampilan: --toko-uji masuk|kode|akun
    if (uji) {
        task.delay(0.5, () => {
            if (uji === "akun") {
                akun.Set({ status: "masuk", email: "budi@contoh.com", saldo: 42380165 });
                return changed.Fire();
            }
            Dialog.Open("masuk");
            if (uji === "kode") setFlow({ step: "waiting", code: "ABCD-2345", url: C.SITE });
        });
    }
    task.spawn(async () => {
        // Server lokal butuh beberapa detik saat aplikasi baru dibuka.
        for (let i = 0; i < 20 && akun.Get().status === "memeriksa"; i++) {
            await refreshAccount();
            if (akun.Get().status !== "memeriksa") break;
            await task.wait(3);
        }
        const st = akun.Get().status;
        if (!uji && (st === "keluar" || st === "ditolak") && !askedLogin.Get()) {
            askedLogin.Set(true);
            openLogin(st === "ditolak" ? "Kunci di komputer ini sudah tidak berlaku. Masuk lagi untuk melanjutkan." : "");
        }
        if (System.Now() - lastCheck.Get() < 5 * 60 * 1000) return; // jendela lain baru saja memeriksa
        lastCheck.Set(System.Now());
        void refreshModels();
        await task.wait(20);
        await versi.check({ Http, App, Toast, Notifications, System, seen: versiSeen }, false);
    });
    task.spawn(async () => {
        for (let n = 1; ; n++) {
            await task.wait(10 * 60);
            await refreshAccount();
            if (n % 18 === 0) await versi.check({ Http, App, Toast, Notifications, System, seen: versiSeen }, false);
        }
    });
});
