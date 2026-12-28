(() => {
  const I18N = {
    en: {
      navFeatures: "Features",
      navDownload: "Download",
      navSecurity: "Security",
      heroTitle: "Music without the bloat.",
      heroSubtitle: "Lightweight native Android music player by MuaraAI. Stream YouTube, save offline audio without FFmpeg, and play local MP3 folders in one calm interface.",
      ctaDownload: "Download APK",
      starGithub: "Star on GitHub",
      metaNoBloat: "No Python · No WebView · No FFmpeg",
      featuresTitle: "Built for everyday listening",
      featuresSub: "Fast on low-end phones, respectful of your storage and data plan.",
      f1Title: "Unified Library",
      f1Body: "Combine YouTube streams, offline downloads, MediaStore, and custom SAF local folders with smart duration and file-size filters.",
      f2Title: "Native Offline Downloads",
      f2Body: "Save native .m4a or .opus streams directly to app storage with live progress, atomic swap, and resume support. Zero FFmpeg bundled.",
      f3Title: "256 MB Stream Cache",
      f3Body: "LRU caching with a buffered seek bar, next-track prefetch at 70% progress, and audio quality selection (64 / 128 / Best).",
      f4Title: "Lyrics & Quote Cards",
      f4Body: "Fetch synced or plain lyrics from LRCLIB, tap any line to seek, and export shareable 4:5 Lyric Quote Cards offline.",
      f5Title: "Wrapped Stats & Timezones",
      f5Body: "Track listening time, streaks, and play counts in your exact timezone (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) with 9:16, 4:5, and 1:1 PNG cards.",
      f6Title: "Playlists & Customization",
      f6Body: "Auto-mosaic 2x2 playlist covers, long-press multi-select, custom 1:1 track covers, Light/Dark themes, and EN/ID language switching.",
      shotsTitle: "Inside Sonora",
      shotsSub: "Captured on a real Android device running v0.0.10 (3.58 MB APK, ~79 MB RAM).",
      benchTitle: "Measured footprint",
      benchSub: "Tested directly on a budget Realme RMX2195 running Sonora v0.0.15.",
      benchApk: "arm64-v8a APK size",
      benchRam: "RAM usage (TOTAL PSS)",
      benchStartup: "Cold startup (steady-state)",
      downloadTitle: "Download Sonora for Android",
      downloadSub: "Requires Android 8.0+ (API 26). Choose the APK matching your device architecture.",
      dlArm64: "Download arm64-v8a",
      releaseNotes: "View release notes & SHA256SUMS.txt on GitHub",
      totalDownloads: "total APK downloads",
      verifyTitle: "Security & Verification",
      sec1: "Encrypted .sonora backups (PBKDF2 210k + AES-256-GCM AAD).",
      sec2: "In-app updates verify HTTPS host, versionCode, and SHA-256 signing certificate pin.",
      sec3: "No trackers, no ads, and zero cloud accounts required.",
      copy: "Copy",
      copied: "Copied"
    },
    id: {
      navFeatures: "Fitur",
      navDownload: "Unduh",
      navSecurity: "Keamanan",
      heroTitle: "Musik tanpa aplikasi berat.",
      heroSubtitle: "Pemutar musik Android native yang ringan dari MuaraAI. Streaming YouTube, simpan audio offline tanpa FFmpeg, dan putar folder MP3 lokal di satu tampilan rapi.",
      ctaDownload: "Unduh APK",
      starGithub: "Star di GitHub",
      metaNoBloat: "Tanpa Python · Tanpa WebView · Tanpa FFmpeg",
      featuresTitle: "Dirancang buat dengar setiap hari",
      featuresSub: "Ringan di HP spek rendah, hemat penyimpanan dan kuota data.",
      f1Title: "Library Terpadu",
      f1Body: "Gabungkan stream YouTube, unduhan offline, MediaStore, dan folder lokal SAF dengan filter durasi dan ukuran file.",
      f2Title: "Download Offline Asli",
      f2Body: "Simpan stream asli .m4a atau .opus langsung ke penyimpanan aplikasi lengkap dengan progress bar, swap atomik, dan resume. Tanpa FFmpeg.",
      f3Title: "Cache Streaming 256 MB",
      f3Body: "Cache LRU dengan garis buffer di seek bar, prefetch lagu berikutnya di 70%, dan pilihan kualitas audio (64 / 128 / Best).",
      f4Title: "Lirik & Quote Card",
      f4Body: "Ambil lirik sinkron atau biasa dari LRCLIB, ketuk baris untuk lompat waktu, dan ekspor Lyric Quote Card 4:5 offline.",
      f5Title: "Statistik & Zona Waktu",
      f5Body: "Catat durasi dengar, streak, dan jumlah putar sesuai zona waktu pilihan (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) dengan kartu PNG 9:16, 4:5, dan 1:1.",
      f6Title: "Playlist & Kustomisasi",
      f6Body: "Cover playlist auto-mosaic 2x2, multi-select tahan lama, custom cover lagu 1:1, tema Terang/Gelap, dan bahasa EN/ID.",
      shotsTitle: "Tampilan Sonora",
      shotsSub: "Diambil langsung dari HP Android menjalankan v0.0.10 (APK 3.58 MB, RAM ~79 MB).",
      benchTitle: "Performa & ukuran asli",
      benchSub: "Diukur langsung di HP entry-level Realme RMX2195 menjalankan Sonora v0.0.15.",
      benchApk: "Ukuran APK arm64-v8a",
      benchRam: "Penggunaan RAM (TOTAL PSS)",
      benchStartup: "Cold startup (steady-state)",
      downloadTitle: "Unduh Sonora untuk Android",
      downloadSub: "Minimal Android 8.0+ (API 26). Pilih APK sesuai arsitektur perangkatmu.",
      dlArm64: "Unduh arm64-v8a",
      releaseNotes: "Lihat catatan rilis & SHA256SUMS.txt di GitHub",
      totalDownloads: "total unduhan APK",
      verifyTitle: "Keamanan & Verifikasi",
      sec1: "Backup .sonora terenkripsi (PBKDF2 210k + AES-256-GCM AAD).",
      sec2: "Update in-app memverifikasi host HTTPS, versionCode, dan sertifikat signing SHA-256.",
      sec3: "Tanpa tracker, tanpa iklan, dan tanpa wajib bikin akun.",
      copy: "Salin",
      copied: "Disalin"
    }
  };

  let lang = localStorage.getItem("sonora_lang") === "id" ? "id" : "en";
  let totalApkDownloads = null;
  const toggleBtn = document.getElementById("langToggle");

  function renderDownloadCount() {
    const el = document.getElementById("releaseDownloads");
    if (!el || typeof totalApkDownloads !== "number") return;
    const formatted = totalApkDownloads.toLocaleString(lang === "id" ? "id-ID" : "en-US");
    el.textContent = ` · ${formatted} ${I18N[lang].totalDownloads}`;
    el.hidden = false;
  }

  function applyLang(next) {
    lang = next;
    localStorage.setItem("sonora_lang", lang);
    document.documentElement.lang = lang;
    const dict = I18N[lang];
    document.querySelectorAll("[data-i18n]").forEach((el) => {
      const key = el.getAttribute("data-i18n");
      if (dict[key]) el.textContent = dict[key];
    });
    renderDownloadCount();
    if (toggleBtn) toggleBtn.textContent = lang === "en" ? "ID" : "EN";
  }

  if (toggleBtn) {
    toggleBtn.addEventListener("click", () => {
      applyLang(lang === "en" ? "id" : "en");
    });
  }

  const copyBtn = document.getElementById("copyCmd");
  const verifyCmd = document.getElementById("verifyCmd");
  if (copyBtn && verifyCmd) {
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(verifyCmd.textContent || "");
        copyBtn.textContent = I18N[lang].copied;
        setTimeout(() => {
          copyBtn.textContent = I18N[lang].copy;
        }, 1600);
      } catch (_) {
        copyBtn.textContent = I18N[lang].copy;
      }
    });
  }

  function isTrustedReleaseUrl(url) {
    try {
      const parsed = new URL(url);
      return parsed.protocol === "https:" && parsed.hostname === "github.com" && parsed.pathname.startsWith("/MuaraAI/Sonora/releases/");
    } catch (_) {
      return false;
    }
  }

  async function hydrateLatestRelease() {
    try {
      const res = await fetch("https://api.github.com/repos/MuaraAI/Sonora/releases/latest", {
        headers: { Accept: "application/vnd.github+json" }
      });
      if (!res.ok) return;
      const data = await res.json();
      const tag = typeof data.tag_name === "string" ? data.tag_name : "";
      if (tag) {
        const badge = document.getElementById("versionBadge");
        if (badge) badge.textContent = `Android · ${tag} · Apache-2.0`;
      }
      if (typeof data.html_url === "string" && isTrustedReleaseUrl(data.html_url)) {
        const notes = document.getElementById("releaseNotesLink");
        if (notes) notes.href = data.html_url;
      }
      const assets = Array.isArray(data.assets) ? data.assets : [];
      const arm = assets.find((a) => a.name === "app-arm64-v8a-release.apk");
      const x86 = assets.find((a) => a.name === "app-x86_64-release.apk");
      if (arm && isTrustedReleaseUrl(arm.browser_download_url)) {
        const armBtn = document.getElementById("apkArm64");
        const heroBtn = document.getElementById("heroDownloadBtn");
        const armLabel = document.getElementById("arm64Label");
        if (armBtn) armBtn.href = arm.browser_download_url;
        if (heroBtn) heroBtn.href = arm.browser_download_url;
        if (armLabel && typeof arm.size === "number" && arm.size > 0) {
          const mb = (arm.size / (1024 * 1024)).toFixed(1);
          armLabel.textContent = `${I18N[lang].dlArm64} (${mb} MB)`;
        }
      }
      if (x86 && isTrustedReleaseUrl(x86.browser_download_url)) {
        const x86Btn = document.getElementById("apkX86");
        const x86Label = document.getElementById("x86Label");
        if (x86Btn) x86Btn.href = x86.browser_download_url;
        if (x86Label && typeof x86.size === "number" && x86.size > 0) {
          const mb = (x86.size / (1024 * 1024)).toFixed(1);
          x86Label.textContent = `x86_64 (${mb} MB)`;
        }
      }
    } catch (_) {
      // Keep static fallback links pointing to GitHub Releases.
    }
  }

  async function hydrateRepoStars() {
    try {
      const res = await fetch("https://api.github.com/repos/MuaraAI/Sonora", {
        headers: { Accept: "application/vnd.github+json" }
      });
      if (!res.ok) return;
      const data = await res.json();
      if (typeof data.stargazers_count === "number") {
        const el = document.getElementById("starCount");
        if (el) {
          el.textContent = String(data.stargazers_count);
          el.hidden = false;
        }
      }
    } catch (_) {
      // Hide star count gracefully when offline or rate-limited.
    }
  }

  async function hydrateTotalDownloads() {
    try {
      const res = await fetch("https://api.github.com/repos/MuaraAI/Sonora/releases?per_page=100", {
        headers: { Accept: "application/vnd.github+json" }
      });
      if (!res.ok) return;
      const releases = await res.json();
      if (!Array.isArray(releases)) return;
      let total = 0;
      for (const rel of releases) {
        const assets = Array.isArray(rel && rel.assets) ? rel.assets : [];
        for (const asset of assets) {
          if (
            asset &&
            typeof asset.name === "string" &&
            asset.name.endsWith(".apk") &&
            typeof asset.download_count === "number" &&
            asset.download_count > 0
          ) {
            total += asset.download_count;
          }
        }
      }
      totalApkDownloads = total;
      renderDownloadCount();
    } catch (_) {
      // Hide total download count gracefully when offline or rate-limited.
    }
  }

  applyLang(lang);
  hydrateLatestRelease();
  hydrateRepoStars();
  hydrateTotalDownloads();
})();
