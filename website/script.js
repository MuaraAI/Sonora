(() => {
  const I18N = {
    en: {
      navFeatures: "Features",
      navDownload: "Download",
      navSecurity: "Security",
      heroTitle: "Music without the bloat.",
      heroSubtitle: "Lightweight native music player for Android and Desktop (Windows, Linux, macOS) by MuaraAI. Stream YouTube, save offline audio without FFmpeg, and play local folders in one calm interface.",
      ctaDownload: "Download Sonora",
      ctaApk: "Download APK",
      ctaDesktop: "Download Desktop",
      ctaWindows: "Download for Windows (.exe)",
      ctaLinux: "Download for Linux (.deb)",
      ctaMac: "Download for macOS",
      yourDevice: "Your device",
      iosNote: "iOS isn't supported yet — available on Android, Windows, Linux & macOS.",
      starGithub: "Star on GitHub",
      metaDesktop: "~31 MB Rust + iced Desktop",
      metaNoBloat: "No Electron · No Python · No FFmpeg",
      featuresTitle: "Built for everyday listening",
      featuresSub: "Fast on low-end phones and everyday laptops, respectful of your storage and RAM.",
      f1Title: "Unified Library",
      f1Body: "Combine YouTube streams, offline downloads, MediaStore / SAF on Android, and local folders on Desktop with smart duration and file-size filters.",
      f2Title: "Native Offline Downloads",
      f2Body: "Save native .m4a or .opus streams directly to app storage with live progress, atomic swap, and resume support. Zero FFmpeg bundled.",
      f3Title: "256 MB Stream Cache",
      f3Body: "LRU caching with a buffered seek bar, next-track prefetch at 70% progress, and audio quality selection (64 / 128 / Best).",
      f4Title: "Lyrics & Quote Cards",
      f4Body: "Fetch synced or plain lyrics from LRCLIB, tap any line to seek, and export shareable 4:5 Lyric Quote Cards offline.",
      f5Title: "Wrapped Stats & Timezones",
      f5Body: "Track listening time, streaks, and play counts in your exact timezone (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) with 9:16, 4:5, and 1:1 PNG cards.",
      f6Title: "Playlists & Desktop Parity",
      f6Body: "Auto-mosaic 2x2 playlist covers, 5-band EQ, Light/Dark themes, EN/ID switching, and optional Discord Rich Presence IPC on Desktop.",
      shotsTitle: "Inside Sonora",
      shotsSub: "Desktop captured on Linux (v0.0.22); mobile captured on a real Android device (v0.0.10).",
      shotDesktopCap: "Sonora Desktop · Home (Linux, Rust + iced)",
      benchTitle: "Measured footprint",
      benchSub: "Measured on a budget Realme RMX2195 and official Linux x86_64 release — both running Sonora v0.0.22.",
      benchApk: "Android arm64 APK (835 ms start)",
      benchRam: "Android RAM (TOTAL PSS, 0 crashes)",
      benchDeskBin: "Linux Desktop cold start (9.9 MiB .deb)",
      benchDeskRam: "Desktop RAM (PSS, <1% idle CPU)",
      downloadTitle: "Download Sonora",
      downloadSub: "Native builds for Android and Desktop with SHA-256 checksums on every GitHub release.",
      dlAndroidSub: "Requires Android 8.0+ (API 26). Choose the APK matching your device architecture.",
      dlArm64: "Download arm64-v8a",
      dlDesktopSub: "Pure Rust + iced native binaries — zero Electron, WebView, Python, or FFmpeg.",
      dlDesktopPending: "Desktop packages ship starting with v0.0.22 — links currently open GitHub Releases.",
      installUnix: "One-line installer · Linux / macOS",
      installWin: "One-line installer · Windows (PowerShell)",
      releaseNotes: "View release notes & SHA256SUMS.txt on GitHub",
      totalDownloads: "total downloads",
      verifyTitle: "Security & Verification",
      sec1: "Encrypted .sonora backups (PBKDF2 210k + AES-256-GCM AAD).",
      sec2: "Android in-app updates verify HTTPS host, versionCode, and SHA-256 signing certificate pin.",
      sec3: "Desktop installers verify SHA-256 checksums (DESKTOP_SHA256SUMS.txt / MACOS_SHA256SUMS.txt).",
      sec4: "No trackers, no ads, and zero cloud accounts required.",
      copy: "Copy",
      copied: "Copied"
    },
    id: {
      navFeatures: "Fitur",
      navDownload: "Unduh",
      navSecurity: "Keamanan",
      heroTitle: "Musik tanpa aplikasi berat.",
      heroSubtitle: "Pemutar musik native ringan untuk Android dan Desktop (Windows, Linux, macOS) dari MuaraAI. Streaming YouTube, simpan audio offline tanpa FFmpeg, dan putar folder lokal di satu tampilan rapi.",
      ctaDownload: "Unduh Sonora",
      ctaApk: "Unduh APK",
      ctaDesktop: "Unduh Desktop",
      ctaWindows: "Unduh untuk Windows (.exe)",
      ctaLinux: "Unduh untuk Linux (.deb)",
      ctaMac: "Unduh untuk macOS",
      yourDevice: "Perangkatmu",
      iosNote: "iOS belum tersedia — saat ini hadir di Android, Windows, Linux & macOS.",
      starGithub: "Star di GitHub",
      metaDesktop: "~31 MB Desktop Rust + iced",
      metaNoBloat: "Tanpa Electron · Tanpa Python · Tanpa FFmpeg",
      featuresTitle: "Dirancang buat dengar setiap hari",
      featuresSub: "Ringan di HP spek rendah dan laptop harian, hemat penyimpanan dan RAM.",
      f1Title: "Library Terpadu",
      f1Body: "Gabungkan stream YouTube, unduhan offline, MediaStore / SAF di Android, dan folder lokal di Desktop dengan filter durasi dan ukuran file.",
      f2Title: "Download Offline Asli",
      f2Body: "Simpan stream asli .m4a atau .opus langsung ke penyimpanan aplikasi lengkap dengan progress bar, swap atomik, dan resume. Tanpa FFmpeg.",
      f3Title: "Cache Streaming 256 MB",
      f3Body: "Cache LRU dengan garis buffer di seek bar, prefetch lagu berikutnya di 70%, dan pilihan kualitas audio (64 / 128 / Best).",
      f4Title: "Lirik & Quote Card",
      f4Body: "Ambil lirik sinkron atau biasa dari LRCLIB, ketuk baris untuk lompat waktu, dan ekspor Lyric Quote Card 4:5 offline.",
      f5Title: "Statistik & Zona Waktu",
      f5Body: "Catat durasi dengar, streak, dan jumlah putar sesuai zona waktu pilihan (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) dengan kartu PNG 9:16, 4:5, dan 1:1.",
      f6Title: "Playlist & Parity Desktop",
      f6Body: "Cover playlist auto-mosaic 2x2, EQ 5-band, tema Terang/Gelap, bahasa EN/ID, dan Discord Rich Presence IPC opsional di Desktop.",
      shotsTitle: "Tampilan Sonora",
      shotsSub: "Desktop diambil di Linux (v0.0.22); mobile diambil langsung dari HP Android (v0.0.10).",
      shotDesktopCap: "Sonora Desktop · Beranda (Linux, Rust + iced)",
      benchTitle: "Performa & ukuran asli",
      benchSub: "Diukur di HP entry-level Realme RMX2195 dan rilis resmi Linux x86_64 — keduanya menjalankan Sonora v0.0.22.",
      benchApk: "APK arm64 Android (start 835 ms)",
      benchRam: "RAM Android (TOTAL PSS, 0 crash)",
      benchDeskBin: "Cold start Linux Desktop (.deb 9.9 MiB)",
      benchDeskRam: "RAM Desktop (PSS, CPU idle <1%)",
      downloadTitle: "Unduh Sonora",
      downloadSub: "Build native untuk Android dan Desktop lengkap dengan checksum SHA-256 di setiap rilis GitHub.",
      dlAndroidSub: "Minimal Android 8.0+ (API 26). Pilih APK sesuai arsitektur perangkatmu.",
      dlArm64: "Unduh arm64-v8a",
      dlDesktopSub: "Binary native murni Rust + iced — tanpa Electron, WebView, Python, atau FFmpeg.",
      dlDesktopPending: "Paket Desktop mulai hadir di v0.0.22 — link sementara membuka halaman GitHub Releases.",
      installUnix: "Installer satu baris · Linux / macOS",
      installWin: "Installer satu baris · Windows (PowerShell)",
      releaseNotes: "Lihat catatan rilis & SHA256SUMS.txt di GitHub",
      totalDownloads: "total unduhan",
      verifyTitle: "Keamanan & Verifikasi",
      sec1: "Backup .sonora terenkripsi (PBKDF2 210k + AES-256-GCM AAD).",
      sec2: "Update in-app Android memverifikasi host HTTPS, versionCode, dan sertifikat signing SHA-256.",
      sec3: "Installer Desktop memverifikasi checksum SHA-256 (DESKTOP_SHA256SUMS.txt / MACOS_SHA256SUMS.txt).",
      sec4: "Tanpa tracker, tanpa iklan, dan tanpa wajib bikin akun.",
      copy: "Salin",
      copied: "Disalin"
    }
  };

  let lang = localStorage.getItem("sonora_lang") === "id" ? "id" : "en";
  let totalDownloadsCount = null;
  let desktopAssetsLive = false;
  let releaseTag = "";
  const resolvedUrls = {};
  const toggleBtn = document.getElementById("langToggle");

  function detectPlatform() {
    const ua = (navigator.userAgent || "").toLowerCase();
    const platform = (
      (navigator.userAgentData && navigator.userAgentData.platform) ||
      navigator.platform ||
      ""
    ).toLowerCase();
    const hay = `${platform} ${ua}`;
    const isIpadOs = platform.includes("mac") && navigator.maxTouchPoints > 1;
    if (hay.includes("android")) return "android";
    if (hay.includes("iphone") || hay.includes("ipad") || hay.includes("ipod") || isIpadOs) return "ios";
    if (hay.includes("win")) return "windows";
    if (hay.includes("mac")) return "macos";
    if (hay.includes("linux") || hay.includes("x11") || hay.includes("cros")) return "linux";
    return "other";
  }

  const detectedOs = detectPlatform();

  function setBtnVariant(id, isPrimary) {
    const el = document.getElementById(id);
    if (!el) return;
    el.classList.toggle("btn-primary", isPrimary);
    el.classList.toggle("btn-secondary", !isPrimary);
  }

  function renderDetectedOs() {
    const dict = I18N[lang];
    const heroBtn = document.getElementById("heroDownloadBtn");
    const heroAlt = document.getElementById("heroAltDownloadBtn");
    const installWrap = document.getElementById("heroInstallWrap");
    const installLbl = document.getElementById("heroInstallLbl");
    const installCmd = document.getElementById("heroInstallCmd");
    const androidBadge = document.getElementById("androidDetectedBadge");
    const desktopBadge = document.getElementById("desktopDetectedBadge");
    const androidCard = document.getElementById("androidDlCard");
    const desktopCard = document.getElementById("desktopDlCard");
    const iosNote = document.getElementById("heroIosNote");

    const isDesktop = detectedOs === "windows" || detectedOs === "linux" || detectedOs === "macos";
    if (iosNote) iosNote.hidden = detectedOs !== "ios";
    if (androidBadge) androidBadge.hidden = detectedOs !== "android";
    if (desktopBadge) desktopBadge.hidden = !isDesktop;
    if (androidCard) androidCard.classList.toggle("dl-card-detected", detectedOs === "android");
    if (desktopCard) desktopCard.classList.toggle("dl-card-detected", isDesktop);

    if (isDesktop) {
      setBtnVariant("deskWinExe", detectedOs === "windows");
      setBtnVariant("deskLinuxDeb", detectedOs === "linux");
      setBtnVariant("deskMacTar", detectedOs === "macos");
    }

    if (heroBtn) {
      if (detectedOs === "android") {
        heroBtn.textContent = dict.ctaApk;
        heroBtn.href = resolvedUrls.apkArm64 || "#download";
      } else if (detectedOs === "windows") {
        heroBtn.textContent = dict.ctaWindows;
        heroBtn.href = resolvedUrls.deskWinExe || "#download";
      } else if (detectedOs === "linux") {
        heroBtn.textContent = dict.ctaLinux;
        heroBtn.href = resolvedUrls.deskLinuxDeb || "#download";
      } else if (detectedOs === "macos") {
        heroBtn.textContent = dict.ctaMac;
        heroBtn.href = resolvedUrls.deskMacTar || "#download";
      } else {
        heroBtn.textContent = dict.ctaDownload;
        heroBtn.href = "#download";
      }
    }

    if (heroAlt) {
      if (isDesktop) {
        heroAlt.textContent = dict.ctaApk;
        heroAlt.href = resolvedUrls.apkArm64 || "#download";
        heroAlt.hidden = false;
      } else if (detectedOs === "android") {
        heroAlt.textContent = dict.ctaDesktop;
        heroAlt.href = "#download";
        heroAlt.hidden = false;
      } else {
        heroAlt.hidden = true;
      }
    }

    if (installWrap && installLbl && installCmd) {
      if (detectedOs === "windows") {
        installLbl.textContent = dict.installWin;
        installCmd.textContent = "irm https://sonora.muaraai.com/install.ps1 | iex";
        installWrap.hidden = false;
      } else if (detectedOs === "linux" || detectedOs === "macos") {
        installLbl.textContent = dict.installUnix;
        installCmd.textContent = "curl -fsSL https://sonora.muaraai.com/install.sh | sh";
        installWrap.hidden = false;
      } else {
        installWrap.hidden = true;
      }
    }
  }

  function renderDownloadCount() {
    const el = document.getElementById("releaseDownloads");
    if (!el || typeof totalDownloadsCount !== "number") return;
    const formatted = totalDownloadsCount.toLocaleString(lang === "id" ? "id-ID" : "en-US");
    el.textContent = ` · ${formatted} ${I18N[lang].totalDownloads}`;
    el.hidden = false;
  }

  function renderDesktopNote() {
    const note = document.getElementById("desktopReleaseNote");
    if (!note) return;
    note.textContent = desktopAssetsLive
      ? I18N[lang].dlDesktopSub
      : I18N[lang].dlDesktopPending;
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
    renderDesktopNote();
    renderDetectedOs();
    if (releaseTag) {
      const badge = document.getElementById("versionBadge");
      if (badge) badge.textContent = `Android · Desktop · ${releaseTag} · Apache-2.0`;
    }
    if (toggleBtn) toggleBtn.textContent = lang === "en" ? "ID" : "EN";
  }

  if (toggleBtn) {
    toggleBtn.addEventListener("click", () => {
      applyLang(lang === "en" ? "id" : "en");
    });
  }

  document.querySelectorAll(".copy-btn[data-copy-target]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const targetId = btn.getAttribute("data-copy-target");
      const target = targetId ? document.getElementById(targetId) : null;
      if (!target) return;
      try {
        await navigator.clipboard.writeText(target.textContent || "");
        btn.textContent = I18N[lang].copied;
        setTimeout(() => {
          btn.textContent = I18N[lang].copy;
        }, 1600);
      } catch (_) {
        btn.textContent = I18N[lang].copy;
      }
    });
  });

  function isTrustedReleaseUrl(url) {
    try {
      const parsed = new URL(url);
      return (
        parsed.protocol === "https:" &&
        parsed.hostname === "github.com" &&
        parsed.pathname.startsWith("/MuaraAI/Sonora/releases/")
      );
    } catch (_) {
      return false;
    }
  }

  function formatMb(bytes) {
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }

  function bindAsset(assets, assetName, linkId, labelId, baseLabel) {
    const found = assets.find((a) => a && a.name === assetName);
    if (!found || !isTrustedReleaseUrl(found.browser_download_url)) return false;
    const link = document.getElementById(linkId);
    const label = document.getElementById(labelId);
    if (link) link.href = found.browser_download_url;
    resolvedUrls[linkId] = found.browser_download_url;
    if (label && typeof found.size === "number" && found.size > 0) {
      label.textContent = `${baseLabel} (${formatMb(found.size)})`;
    }
    return true;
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
        releaseTag = tag;
        const badge = document.getElementById("versionBadge");
        if (badge) badge.textContent = `Android · Desktop · ${tag} · Apache-2.0`;
      }
      if (typeof data.html_url === "string" && isTrustedReleaseUrl(data.html_url)) {
        const notes = document.getElementById("releaseNotesLink");
        if (notes) notes.href = data.html_url;
      }
      const assets = Array.isArray(data.assets) ? data.assets : [];

      bindAsset(assets, "app-arm64-v8a-release.apk", "apkArm64", "arm64Label", I18N[lang].dlArm64);
      bindAsset(assets, "app-x86_64-release.apk", "apkX86", "x86Label", "x86_64");

      const hasWinExe = bindAsset(assets, "sonora-desktop-windows-x86_64.exe", "deskWinExe", "winExeLabel", "Windows .exe");
      const hasWinZip = bindAsset(assets, "sonora-desktop-windows-x86_64.zip", "deskWinZip", "winZipLabel", "Windows .zip");
      const hasLinuxDeb = bindAsset(assets, "sonora-desktop-linux-x86_64.deb", "deskLinuxDeb", "linuxDebLabel", "Linux .deb");
      const hasLinuxTar = bindAsset(assets, "sonora-desktop-linux-x86_64.tar.gz", "deskLinuxTar", "linuxTarLabel", "Linux .tar.gz");
      const hasMacTar = bindAsset(assets, "sonora-desktop-macos-arm64.tar.gz", "deskMacTar", "macTarLabel", "macOS arm64");

      desktopAssetsLive = hasWinExe || hasWinZip || hasLinuxDeb || hasLinuxTar || hasMacTar;
      renderDesktopNote();
      renderDetectedOs();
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

  const COUNTED_EXTS = [".apk", ".exe", ".deb", ".tar.gz", ".zip"];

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
            COUNTED_EXTS.some((ext) => asset.name.endsWith(ext)) &&
            typeof asset.download_count === "number" &&
            asset.download_count > 0
          ) {
            total += asset.download_count;
          }
        }
      }
      totalDownloadsCount = total;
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
