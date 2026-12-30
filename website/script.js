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
      ctaLinux: "Download for Linux",
      ctaMac: "Download for macOS",
      yourDevice: "Your device",
      iosNote: "iOS isn't supported yet — available on Android, Windows, Linux & macOS.",
      starGithub: "Star on GitHub",
      metaDesktop: "~31 MB Rust + iced Desktop",
      metaNoBloat: "No Electron · No Python · No FFmpeg",
      demoReady: "Interactive Demo",
      demoPlaying: "Playing · Web Audio",
      demoPaused: "Paused · Web Audio",
      featuresTitle: "Built for everyday listening",
      featuresSub: "Fast on low-end phones and everyday laptops, respectful of your storage and RAM.",
      f1Title: "Unified Library",
      f1Body: "Combine YouTube streams, offline downloads, MediaStore / SAF on Android, and local folders on Desktop with smart duration and file-size filters.",
      f2Title: "Native Offline Downloads",
      f2Body: "Save native .m4a or .opus streams directly to app storage with live progress, atomic swap, and resume support. Zero FFmpeg bundled.",
      f3Title: "256 MB Stream Cache",
      f3Body: "LRU caching with a buffered seek bar, next-track prefetch at 70% progress, and audio quality selection (64 / 128 / Best).",
      f4Title: "Lyrics, Romanization & Cards",
      f4Body: "Synced LRCLIB lyrics with offline KR/JP romanization (Rom toggle), tap any line to seek, and export 4:5 Quote Cards offline.",
      f5Title: "Wrapped Stats & Timezones",
      f5Body: "Track listening time, streaks, and play counts in your exact timezone (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) with 9:16, 4:5, and 1:1 PNG cards.",
      f6Title: "LAN Sync, Migrator & MCP",
      f6Body: "Zero-cloud AES-256-GCM LAN sync with QR + auto-discovery, zero-login playlist migrator, Discord IPC, plus opt-in CLI & MCP server.",
      shotsTitle: "Inside Sonora",
      shotsSub: "Captured on Linux Desktop and a real Android device — both running Sonora v0.0.22.",
      shotDesktopCap: "Sonora Desktop · Home (Linux, Rust + iced)",
      benchTitle: "Measured footprint",
      benchSub: "Measured on a budget Realme RMX2195 and official Linux x86_64 release — both running Sonora v0.0.24.",
      benchApk: "Android arm64 APK (921 ms start)",
      benchRam: "Android RAM (TOTAL PSS, 0 crashes)",
      benchDeskBin: "Linux Desktop cold start (10.1 MiB .deb)",
      benchDeskRam: "Desktop RAM (PSS, 0.33% idle CPU)",
      downloadTitle: "Download Sonora",
      downloadSub: "Native builds for Android and Desktop with SHA-256 checksums on every GitHub release.",
      dlAndroidSub: "Requires Android 8.0+ (API 26). Choose the APK matching your device architecture.",
      dlArm64: "Download arm64-v8a",
      dlDesktopSub: "Pure Rust + iced native binaries — zero Electron, WebView, Python, or FFmpeg.",
      dlDesktopPending: "Desktop packages ship starting with v0.0.22 — links currently open GitHub Releases.",
      installBrew: "Homebrew · macOS",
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
      ctaLinux: "Unduh untuk Linux",
      ctaMac: "Unduh untuk macOS",
      yourDevice: "Perangkatmu",
      iosNote: "iOS belum tersedia — saat ini hadir di Android, Windows, Linux & macOS.",
      starGithub: "Star di GitHub",
      metaDesktop: "~31 MB Desktop Rust + iced",
      metaNoBloat: "Tanpa Electron · Tanpa Python · Tanpa FFmpeg",
      demoReady: "Demo Interaktif",
      demoPlaying: "Diputar · Web Audio",
      demoPaused: "Dijeda · Web Audio",
      featuresTitle: "Dirancang buat dengar setiap hari",
      featuresSub: "Ringan di HP spek rendah dan laptop harian, hemat penyimpanan dan RAM.",
      f1Title: "Library Terpadu",
      f1Body: "Gabungkan stream YouTube, unduhan offline, MediaStore / SAF di Android, dan folder lokal di Desktop dengan filter durasi dan ukuran file.",
      f2Title: "Download Offline Asli",
      f2Body: "Simpan stream asli .m4a atau .opus langsung ke penyimpanan aplikasi lengkap dengan progress bar, swap atomik, dan resume. Tanpa FFmpeg.",
      f3Title: "Cache Streaming 256 MB",
      f3Body: "Cache LRU dengan garis buffer di seek bar, prefetch lagu berikutnya di 70%, dan pilihan kualitas audio (64 / 128 / Best).",
      f4Title: "Lirik, Romanisasi & Kartu",
      f4Body: "Lirik sinkron LRCLIB dengan romanisasi KR/JP offline (tombol Rom), ketuk baris untuk seek, dan ekspor Lyric Quote Card 4:5 offline.",
      f5Title: "Statistik & Zona Waktu",
      f5Body: "Catat durasi dengar, streak, dan jumlah putar sesuai zona waktu pilihan (WIB, WITA, WIT, MYT, SGT, JST, US, UTC) dengan kartu PNG 9:16, 4:5, dan 1:1.",
      f6Title: "LAN Sync, Migrator & MCP",
      f6Body: "Sinkronisasi LAN AES-256-GCM tanpa cloud + QR & auto-discovery, migrator playlist tanpa login, Discord IPC, serta CLI & server MCP opsional.",
      shotsTitle: "Tampilan Sonora",
      shotsSub: "Diambil di Linux Desktop dan HP Android asli — keduanya menjalankan Sonora v0.0.22.",
      shotDesktopCap: "Sonora Desktop · Beranda (Linux, Rust + iced)",
      benchTitle: "Performa & ukuran asli",
      benchSub: "Diukur di HP entry-level Realme RMX2195 dan rilis resmi Linux x86_64 — keduanya menjalankan Sonora v0.0.24.",
      benchApk: "APK arm64 Android (start 921 ms)",
      benchRam: "RAM Android (TOTAL PSS, 0 crash)",
      benchDeskBin: "Cold start Linux Desktop (.deb 10.1 MiB)",
      benchDeskRam: "RAM Desktop (PSS, CPU idle 0.33%)",
      downloadTitle: "Unduh Sonora",
      downloadSub: "Build native untuk Android dan Desktop lengkap dengan checksum SHA-256 di setiap rilis GitHub.",
      dlAndroidSub: "Minimal Android 8.0+ (API 26). Pilih APK sesuai arsitektur perangkatmu.",
      dlArm64: "Unduh arm64-v8a",
      dlDesktopSub: "Binary native murni Rust + iced — tanpa Electron, WebView, Python, atau FFmpeg.",
      dlDesktopPending: "Paket Desktop mulai hadir di v0.0.22 — link sementara membuka halaman GitHub Releases.",
      installBrew: "Homebrew · macOS",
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
  let updateHeroStatus = () => {};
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
      setBtnVariant("deskLinuxDeb", false);
      setBtnVariant("deskLinuxTar", detectedOs === "linux");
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
        heroBtn.href = "#download";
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
      } else if (detectedOs === "macos") {
        installLbl.textContent = dict.installBrew;
        installCmd.textContent = "brew install muaraai/tap/sonora";
        installWrap.hidden = false;
      } else if (detectedOs === "linux") {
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
    updateHeroStatus();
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

  function initHeroPlayer() {
    const card = document.getElementById("heroPlayer");
    const vizEl = document.getElementById("demoViz");
    const statusEl = document.getElementById("demoStatus");
    const titleEl = document.getElementById("demoTitle");
    const subEl = document.getElementById("demoSub");
    const seekEl = document.getElementById("demoSeek");
    const fillEl = document.getElementById("demoProgress");
    const curEl = document.getElementById("demoCurTime");
    const durEl = document.getElementById("demoDurTime");
    const playBtn = document.getElementById("demoPlay");
    const playIcon = document.getElementById("demoPlayIcon");
    const pauseIcon = document.getElementById("demoPauseIcon");
    const prevBtn = document.getElementById("demoPrev");
    const nextBtn = document.getElementById("demoNext");
    const dots = [...document.querySelectorAll(".demo-dot[data-track]")];
    if (!card || !vizEl || !playBtn) return;

    const BAR_COUNT = 18;
    const bars = [];
    for (let i = 0; i < BAR_COUNT; i++) {
      const s = document.createElement("span");
      vizEl.appendChild(s);
      bars.push(s);
    }

    const TRACKS = [
      {
        title: "Pop Pulse",
        sub: "Original Synth · 122 BPM",
        duration: 16,
        bpm: 122,
        // Original upbeat bouncy "tu-tu-tu" staccato hook (F major)
        chords: [
          [174.61, 220.0, 261.63, 329.63],
          [196.0, 246.94, 293.66, 392.0],
          [220.0, 261.63, 329.63, 392.0],
          [130.81, 196.0, 261.63, 329.63]
        ],
        lead: [
          523.25, 0, 523.25, 587.33, 659.25, 0, 523.25, 0,
          587.33, 0, 587.33, 659.25, 783.99, 0, 659.25, 0,
          659.25, 0, 659.25, 587.33, 523.25, 0, 440.0, 0,
          523.25, 587.33, 659.25, 0, 523.25, 0, 0, 0
        ],
        leadWave: "triangle",
        padWave: "sine",
        kickEvery: 1
      },
      {
        title: "Warm Lo-Fi",
        sub: "Original Chords · 82 BPM",
        duration: 18,
        bpm: 82,
        chords: [
          [146.83, 220.0, 277.18, 369.99],
          [123.47, 185.0, 220.0, 293.66],
          [196.0, 246.94, 293.66, 369.99],
          [110.0, 164.81, 220.0, 277.18]
        ],
        lead: [
          554.37, 0, 0, 440.0, 0, 369.99, 0, 0,
          440.0, 0, 493.88, 0, 440.0, 0, 0, 0,
          587.33, 0, 0, 493.88, 0, 440.0, 0, 0,
          554.37, 0, 493.88, 440.0, 369.99, 0, 0, 0
        ],
        leadWave: "sine",
        padWave: "triangle",
        kickEvery: 2
      },
      {
        title: "Midnight Drive",
        sub: "Original Ambient · 96 BPM",
        duration: 16,
        bpm: 96,
        chords: [
          [110.0, 164.81, 220.0, 261.63],
          [174.61, 220.0, 261.63, 329.63],
          [130.81, 196.0, 246.94, 329.63],
          [196.0, 246.94, 293.66, 392.0]
        ],
        lead: [
          329.63, 392.0, 440.0, 523.25, 440.0, 392.0, 329.63, 0,
          349.23, 440.0, 523.25, 659.25, 523.25, 440.0, 349.23, 0,
          392.0, 493.88, 523.25, 659.25, 523.25, 493.88, 392.0, 0,
          392.0, 440.0, 493.88, 587.33, 493.88, 440.0, 392.0, 0
        ],
        leadWave: "triangle",
        padWave: "sine",
        kickEvery: 2
      }
    ];

    const reducedMotion =
      window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let idx = 0;
    let playing = false;
    let hasPlayed = false;
    let offsetSec = 0;
    let startedAt = 0;
    let ctx = null;
    let masterGain = null;
    let analyser = null;
    let schedTimer = null;
    let schedStep = 0;
    let nextStepTime = 0;
    let rafId = null;
    let freqBuf = null;

    function fmt(sec) {
      const s = Math.max(0, Math.floor(sec));
      return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
    }

    updateHeroStatus = () => {
      if (!statusEl) return;
      const dict = I18N[lang];
      statusEl.textContent = playing
        ? dict.demoPlaying
        : hasPlayed
          ? dict.demoPaused
          : dict.demoReady;
    };

    function renderMeta() {
      const t = TRACKS[idx];
      if (titleEl) titleEl.textContent = t.title;
      if (subEl) subEl.textContent = t.sub;
      if (durEl) durEl.textContent = fmt(t.duration);
      if (seekEl) seekEl.setAttribute("aria-valuemax", String(t.duration));
      dots.forEach((d, i) => d.classList.toggle("is-active", i === idx));
      updateHeroStatus();
    }

    function renderProgress(sec) {
      const t = TRACKS[idx];
      const clamped = Math.max(0, Math.min(t.duration, sec));
      const pct = (clamped / t.duration) * 100;
      if (fillEl) fillEl.style.width = `${pct.toFixed(2)}%`;
      if (curEl) curEl.textContent = fmt(clamped);
      if (seekEl) seekEl.setAttribute("aria-valuenow", String(Math.floor(clamped)));
    }

    function resetBars() {
      bars.forEach((b, i) => {
        const rest = 6 + Math.round(Math.sin((i + 0.5) / BAR_COUNT * Math.PI) * 6);
        b.style.height = `${rest}px`;
      });
    }

    function ensureAudio() {
      if (!ctx) {
        const AC = window.AudioContext || window.webkitAudioContext;
        if (!AC) return false;
        ctx = new AC();
        const comp = ctx.createDynamicsCompressor();
        masterGain = ctx.createGain();
        masterGain.gain.value = 0.28;
        analyser = ctx.createAnalyser();
        analyser.fftSize = 128;
        analyser.smoothingTimeConstant = 0.78;
        masterGain.connect(comp);
        comp.connect(analyser);
        analyser.connect(ctx.destination);
        freqBuf = new Uint8Array(analyser.frequencyBinCount);
      }
      if (ctx.state === "suspended") ctx.resume().catch(() => {});
      return true;
    }

    function playNote(freq, time, dur, wave, gainPeak, cutoff) {
      if (!ctx || !masterGain || !freq) return;
      const osc = ctx.createOscillator();
      const filter = ctx.createBiquadFilter();
      const g = ctx.createGain();
      osc.type = wave;
      osc.frequency.setValueAtTime(freq, time);
      filter.type = "lowpass";
      filter.frequency.setValueAtTime(cutoff, time);
      g.gain.setValueAtTime(0.0001, time);
      g.gain.linearRampToValueAtTime(gainPeak, time + 0.015);
      g.gain.exponentialRampToValueAtTime(0.0001, time + dur);
      osc.connect(filter);
      filter.connect(g);
      g.connect(masterGain);
      osc.start(time);
      osc.stop(time + dur + 0.03);
    }

    function playKick(time) {
      if (!ctx || !masterGain) return;
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(125, time);
      osc.frequency.exponentialRampToValueAtTime(44, time + 0.13);
      g.gain.setValueAtTime(0.32, time);
      g.gain.exponentialRampToValueAtTime(0.0001, time + 0.16);
      osc.connect(g);
      g.connect(masterGain);
      osc.start(time);
      osc.stop(time + 0.18);
    }

    function scheduleTick() {
      if (!playing || !ctx) return;
      const t = TRACKS[idx];
      const stepSec = 60 / t.bpm / 2;
      while (nextStepTime < ctx.currentTime + 0.16) {
        const s = schedStep % t.lead.length;
        const note = t.lead[s];
        if (note) {
          playNote(note, nextStepTime, stepSec * 0.82, t.leadWave, 0.24, 2400);
        }
        if (s % 8 === 0) {
          const chord = t.chords[Math.floor(s / 8) % t.chords.length];
          for (const hz of chord) {
            playNote(hz, nextStepTime, stepSec * 7.4, t.padWave, 0.09, 1100);
          }
        }
        if (s % (2 * t.kickEvery) === 0) {
          playKick(nextStepTime);
        }
        nextStepTime += stepSec;
        schedStep += 1;
      }
    }

    function frame() {
      if (!playing) return;
      const t = TRACKS[idx];
      const elapsed = offsetSec + (ctx ? ctx.currentTime - startedAt : 0);
      const loopPos = elapsed % t.duration;
      renderProgress(loopPos);

      if (!reducedMotion && analyser && freqBuf) {
        analyser.getByteFrequencyData(freqBuf);
        for (let i = 0; i < BAR_COUNT; i++) {
          const bin = Math.min(freqBuf.length - 1, Math.floor((i / BAR_COUNT) * 28));
          const env = Math.sin(((i + 0.5) / BAR_COUNT) * Math.PI);
          const v = (freqBuf[bin] / 255) * (0.55 + 0.45 * env);
          bars[i].style.height = `${Math.round(5 + v * 31)}px`;
        }
      }
      rafId = requestAnimationFrame(frame);
    }

    function stopLoop() {
      if (schedTimer) {
        clearInterval(schedTimer);
        schedTimer = null;
      }
      if (rafId) {
        cancelAnimationFrame(rafId);
        rafId = null;
      }
    }

    function startPlayback() {
      if (!ensureAudio()) return;
      stopLoop();
      const t = TRACKS[idx];
      const stepSec = 60 / t.bpm / 2;
      schedStep = Math.floor(offsetSec / stepSec) % t.lead.length;
      startedAt = ctx.currentTime;
      nextStepTime = ctx.currentTime + 0.02;
      playing = true;
      hasPlayed = true;
      card.classList.add("is-playing");
      playBtn.setAttribute("aria-pressed", "true");
      playBtn.setAttribute("aria-label", "Pause demo track");
      if (playIcon) playIcon.hidden = true;
      if (pauseIcon) pauseIcon.hidden = false;
      updateHeroStatus();
      scheduleTick();
      schedTimer = setInterval(scheduleTick, 60);
      rafId = requestAnimationFrame(frame);
    }

    function pausePlayback() {
      if (playing && ctx) {
        offsetSec = (offsetSec + (ctx.currentTime - startedAt)) % TRACKS[idx].duration;
      }
      playing = false;
      stopLoop();
      card.classList.remove("is-playing");
      playBtn.setAttribute("aria-pressed", "false");
      playBtn.setAttribute("aria-label", "Play demo track");
      if (playIcon) playIcon.hidden = false;
      if (pauseIcon) pauseIcon.hidden = true;
      updateHeroStatus();
      resetBars();
    }

    function selectTrack(nextIdx, autoPlay) {
      idx = (nextIdx + TRACKS.length) % TRACKS.length;
      offsetSec = 0;
      renderMeta();
      renderProgress(0);
      if (autoPlay) startPlayback();
      else if (playing) startPlayback();
    }

    function seekTo(sec) {
      const t = TRACKS[idx];
      offsetSec = Math.max(0, Math.min(t.duration - 0.05, sec));
      renderProgress(offsetSec);
      if (playing) startPlayback();
    }

    playBtn.addEventListener("click", () => (playing ? pausePlayback() : startPlayback()));
    if (prevBtn) prevBtn.addEventListener("click", () => selectTrack(idx - 1, playing));
    if (nextBtn) nextBtn.addEventListener("click", () => selectTrack(idx + 1, playing));
    dots.forEach((d, i) => d.addEventListener("click", () => selectTrack(i, playing)));

    if (seekEl) {
      seekEl.addEventListener("click", (e) => {
        const rect = seekEl.getBoundingClientRect();
        if (rect.width <= 0) return;
        const frac = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
        seekTo(frac * TRACKS[idx].duration);
      });
      seekEl.addEventListener("keydown", (e) => {
        if (e.key === "ArrowRight") {
          e.preventDefault();
          seekTo(offsetSec + 2);
        } else if (e.key === "ArrowLeft") {
          e.preventDefault();
          seekTo(offsetSec - 2);
        } else if (e.key === " " || e.key === "Enter") {
          e.preventDefault();
          playing ? pausePlayback() : startPlayback();
        }
      });
    }

    renderMeta();
    renderProgress(0);
    resetBars();
  }

  applyLang(lang);
  initHeroPlayer();
  hydrateLatestRelease();
  hydrateRepoStars();
  hydrateTotalDownloads();
})();
