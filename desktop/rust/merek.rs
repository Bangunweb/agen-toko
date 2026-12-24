
/// Merek toko di layar sesi baru, menggantikan logo kata "opencode". Diisi desktop/pasang.py dari merek.json.
fn bw_brand(p: &Pal) -> El {
    let merek = rune::Color::srgb_u8(__RGB__);
    let putih = rune::Color::srgb_u8(0xff, 0xff, 0xff);
    let logo = col()
        .key("toko-logo")
        .size(60.0, 60.0)
        .radius(16.0)
        .fill(merek)
        .center()
        .justify_center()
        .a11y_hidden()
        .child(text("__HURUF__").font(TextStyle::new(32.0, 760.0).lh(38.0)).color(putih));
    col()
        .key("wordmark-row")
        .w_full()
        .center()
        .gap(10.0)
        .child(logo)
        .child(text("__NAMA__").font(TextStyle::new(32.0, 760.0).lh(38.0).tracking(-0.9)).color(p.text))
        .child(text("Tulis idemu, AI yang mengerjakannya.").font(TextStyle::new(15.0, 440.0).lh(20.0)).color(p.muted))
}
