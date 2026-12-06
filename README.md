# Android NDK Game Runner (Full App + CI/CD)

Repositori proyek Android lengkap (**Kotlin + Android NDK C++17 + GitHub Actions**) untuk membangun aplikasi *runner* game PC berbasis ARM64 (`arm64-v8a`).

## Isi Proyek

- `app/` — Aplikasi Android lengkap (`MainActivity.kt`, `NativeBridge.kt`, `ContainerManager.kt`, `VirtualGamepadView.kt`, layout XML, dan `AndroidManifest.xml`).
- `native/` — Kode C++17 JNI (`runner_jni.cpp`) untuk menjembatani Kotlin dengan proses `proot` + `box64` + `wine64`.
- `scripts/build_native.sh` — Skrip kompilasi CMake + Android NDK menjadi `libgame_runner.so`.
- `.github/workflows/build-android-ndk.yml` — Workflow GitHub Actions yang otomatis menginstal NDK, Gradle, mengompilasi `.so`, dan menghasilkan file `.apk` di tab **Artifacts**.

## Cara Build di GitHub

1. Ekstrak seluruh isi arsip ini ke repositori GitHub kamu.
2. Push ke branch `main` (atau jalankan manual lewat tab **Actions -> Run workflow**).
3. Unduh hasil `.apk` dari bagian **Artifacts** setelah workflow selesai.

> **Catatan Runtime:** Untuk menjalankan file `.exe` Windows secara nyata di dalam aplikasi, salin biner eksternal `proot`, `box64`, dan `wine64` ke direktori data aplikasi (`files/runtime/`) sesuai jalur yang ditampilkan di layar utama aplikasi.
