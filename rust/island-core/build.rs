fn main() {
    uniffi::generate_scaffolding("src/island_core.udl").expect("gagal membuat scaffolding UniFFI");
}
