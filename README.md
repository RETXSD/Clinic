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

Model role, permission, dan aturan kepemilikan resource dijelaskan di [docs/RBAC.md](docs/RBAC.md).

## Skrip database

- `database/schema.sql` membuat skema final untuk instalasi baru, termasuk jadwal dokter mingguan dengan kuota pasien.
- `database/seed.sql` disiapkan untuk data awal.
- Untuk database lama, jalankan migrasi manual satu kali dan berurutan: `002_commerce.sql`, `003_appointment_slots.sql`, `004_specialist_services.sql`, `005_doctor_schedule_slots.sql`, `006_drop_appointment_slots.sql`, `007_queue_number_guard.sql`, lalu `008_booking_guards.sql`. Lihat prasyarat dan peringatan di [docs/SETUP.md](docs/SETUP.md).

Instalasi baru menggunakan `schema.sql` dan tidak menjalankan migrasi `003` sampai `008`. Jangan menjalankan ulang migrasi yang sudah diterapkan. Migration `006` menghapus tabel clinic-wide slots secara permanen; backup database dan jalankan pemeriksaan yang tercantum di header file sebelum menerapkannya. Sebelum migration `008`, jalankan pemeriksaan duplikasi di header dan lanjutkan hanya jika tidak ada baris.

Admin mengatur jadwal mingguan dokter dan kuota pasien per rentang waktu. Pasien memilih layanan, lalu memilih tanggal dan rentang waktu yang tersedia dari dokter aktif dengan spesialisasi layanan tersebut. Ketersediaan ditampilkan untuk setiap jadwal dokter pada tanggal konkret dan memperhitungkan appointment yang belum dibatalkan.

## Menjaga konfigurasi lokal

Jangan unggah API key, password database, atau kredensial Midtrans ke repository publik. Untuk proyek berikutnya, simpan nilai rahasia di environment variable atau file konfigurasi lokal yang dikecualikan dari Git.
