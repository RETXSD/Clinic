# Clinic

Aplikasi klinik berbasis Spring Boot, Thymeleaf, dan MySQL.

## Peta folder

```text
Clinic/
|-- database/                 # Skema, data awal, dan migrasi SQL
|   `-- migrations/
|-- docs/                     # Dokumen desain, tugas kuliah, dan contoh
|-- scripts/                  # Script bantu untuk pekerjaan proyek
|-- src/
|   |-- main/
|   |   |-- java/org/example/clinic/
|   |   |   |-- config/       # Konfigurasi Spring dan keamanan
|   |   |   |-- controller/   # Menerima request dan menyiapkan response
|   |   |   |-- dao/          # Akses dan query ke database
|   |   |   |-- entity/       # Representasi data/domain aplikasi
|   |   |   |-- factory/      # Pembuatan objek melalui pola Factory
|   |   |   |-- observer/     # Pemberitahuan perubahan melalui pola Observer
|   |   |   |-- service/      # Aturan dan alur bisnis
|   |   |   `-- util/         # Utilitas teknis umum
|   |   `-- resources/
|   |       |-- static/       # CSS, JavaScript, dan aset statis
|   |       |-- templates/    # Halaman Thymeleaf
|   |       |-- application.yaml
|   |       `-- application-dev.yaml
|   `-- test/                 # Source untuk pengujian
|-- pom.xml                   # Dependensi dan konfigurasi Maven
|-- mvnw, mvnw.cmd            # Maven Wrapper untuk Linux/macOS dan Windows
`-- .env.example              # Contoh konfigurasi integrasi tanpa kredensial
```

Folder `target/`, `.idea/`, dan `.venv/` adalah hasil build atau konfigurasi lokal. Folder-folder itu bukan source utama dan tidak perlu dimasukkan ke Git.

## Cara memahami alur aplikasi

Untuk halaman web, alurnya biasanya seperti ini:

```text
Browser -> Controller -> Service -> DAO -> Database
                   <- data/response <-
```

- `controller` menangani URL, form, dan memilih halaman atau response.
- `service` menjalankan aturan bisnis. Contohnya memeriksa status appointment sebelum membuat tagihan.
- `dao` menjalankan operasi database, seperti mencari atau menyimpan data.
- `entity` memodelkan data yang dipakai aplikasi.
- `resources/templates` berisi tampilan yang dirender untuk pengguna.

> Kalau bingung harus mencari fitur di mana, mulai dari controller yang menangani URL-nya, lalu ikuti pemanggilan ke service dan DAO.

## Menjalankan aplikasi

Pastikan Java 21 dan MySQL tersedia, lalu siapkan database sesuai [panduan setup](docs/SETUP.md). Profil `dev` menyediakan default koneksi lokal ke `localhost:3307/clinic`, pengguna `root`, dan password kosong. Jika MySQL lokal Anda berbeda, atur variabel koneksi sebelum menjalankan aplikasi.

Di Windows PowerShell:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3307/clinic"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = ""
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

Di macOS atau Linux:

```bash
export DB_URL="jdbc:mysql://localhost:3307/clinic"
export DB_USERNAME="root"
export DB_PASSWORD=""
export SPRING_PROFILES_ACTIVE="dev"
./mvnw spring-boot:run
```

Untuk integrasi DeepSeek dan Midtrans, salin `.env.example` menjadi `.env`, lalu isi nilai yang sesuai. File `.env` lokal tidak masuk Git. Restart aplikasi setelah mengubah nilainya.

Secara default aplikasi berjalan di `http://localhost:8081`. Petunjuk AI Assistant, Midtrans Sandbox, dan migrasi database ada di [docs/SETUP.md](docs/SETUP.md).

## Skrip database

- `database/schema.sql` membuat struktur database untuk instalasi baru, termasuk tabel slot appointment.
- `database/seed.sql` disiapkan untuk data awal.
- `database/migrations/002_commerce.sql` menambahkan perubahan fitur commerce ke database yang sudah ada. Jalankan migrasi sesuai petunjuk di [docs/SETUP.md](docs/SETUP.md).
- `database/migrations/003_appointment_slots.sql` menambahkan slot waktu dan kuota ke database yang sudah ada; jalankan setelah migrasi `002_commerce.sql`.
- `database/migrations/004_specialist_services.sql` menambahkan layanan konsultasi untuk spesialisasi dokter; jalankan setelah migrasi `003_appointment_slots.sql`.

Jangan menjalankan ulang migrasi yang sama ke database tanpa memeriksa isi skrip dan kondisi database terlebih dahulu. Lihat urutan dan peringatan di [docs/SETUP.md](docs/SETUP.md).

Setelah slot tersedia, admin dapat membuat jadwal per tanggal dari **Admin > Appointment Slots**. Pasien hanya bisa memilih slot aktif yang masih memiliki kuota.

## Menjaga konfigurasi lokal

Jangan unggah API key, password database, atau kredensial Midtrans ke repository publik. Untuk proyek berikutnya, simpan nilai rahasia di environment variable atau file konfigurasi lokal yang dikecualikan dari Git.
