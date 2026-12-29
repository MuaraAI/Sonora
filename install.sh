#!/usr/bin/env sh
set -eu

REPO="MuaraAI/Sonora"
INSTALL_DIR="${SONORA_INSTALL_DIR:-$HOME/.local/bin}"
VERSION="${SONORA_VERSION:-latest}"

log() {
  printf '%s\n' "$1"
}

die() {
  printf 'error: %s\n' "$1" >&2
  exit 1
}

command -v curl >/dev/null 2>&1 || die "curl is required"
command -v tar >/dev/null 2>&1 || die "tar is required"

OS="$(uname -s)"
ARCH="$(uname -m)"

case "$OS" in
  Linux)
    case "$ARCH" in
      x86_64|amd64)
        ASSET="sonora-desktop-linux-x86_64"
        SUMFILE="DESKTOP_SHA256SUMS.txt"
        ;;
      *)
        die "unsupported Linux architecture: $ARCH (currently x86_64 only)"
        ;;
    esac
    ;;
  Darwin)
    case "$ARCH" in
      arm64|aarch64)
        ASSET="sonora-desktop-macos-arm64"
        SUMFILE="MACOS_SHA256SUMS.txt"
        ;;
      *)
        die "unsupported macOS architecture: $ARCH (currently arm64 only)"
        ;;
    esac
    ;;
  *)
    die "unsupported OS: $OS (use install.ps1 on Windows)"
    ;;
esac

if [ "$VERSION" = "latest" ]; then
  BASE_URL="https://github.com/$REPO/releases/latest/download"
else
  case "$VERSION" in
    v*) TAG="$VERSION" ;;
    *) TAG="v$VERSION" ;;
  esac
  BASE_URL="https://github.com/$REPO/releases/download/$TAG"
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

ARCHIVE="$ASSET.tar.gz"
log "Downloading $ARCHIVE..."
curl -fsSL -o "$TMP_DIR/$ARCHIVE" "$BASE_URL/$ARCHIVE" \
  || die "failed to download $BASE_URL/$ARCHIVE (macOS builds may still be uploading after release)"
curl -fsSL -o "$TMP_DIR/$SUMFILE" "$BASE_URL/$SUMFILE" \
  || die "failed to download $BASE_URL/$SUMFILE"

EXPECTED="$(awk -v f="$ARCHIVE" '$2 == f || $2 == "*"f { print $1; exit }' "$TMP_DIR/$SUMFILE")"
[ -n "$EXPECTED" ] || die "checksum for $ARCHIVE not found in $SUMFILE"

if command -v sha256sum >/dev/null 2>&1; then
  ACTUAL="$(sha256sum "$TMP_DIR/$ARCHIVE" | awk '{ print $1 }')"
elif command -v shasum >/dev/null 2>&1; then
  ACTUAL="$(shasum -a 256 "$TMP_DIR/$ARCHIVE" | awk '{ print $1 }')"
else
  die "sha256sum or shasum is required to verify download integrity"
fi

if [ "$ACTUAL" != "$EXPECTED" ]; then
  die "checksum mismatch for $ARCHIVE (expected $EXPECTED, got $ACTUAL)"
fi
log "SHA256 verified."

tar -xzf "$TMP_DIR/$ARCHIVE" -C "$TMP_DIR"
[ -f "$TMP_DIR/$ASSET/sonora" ] || die "binary missing inside $ARCHIVE"

mkdir -p "$INSTALL_DIR"
cp "$TMP_DIR/$ASSET/sonora" "$INSTALL_DIR/sonora"
chmod 755 "$INSTALL_DIR/sonora"

if [ "$OS" = "Linux" ]; then
  ICON_DIR="$HOME/.local/share/icons/hicolor/scalable/apps"
  APP_DIR="$HOME/.local/share/applications"
  mkdir -p "$ICON_DIR" "$APP_DIR"
  curl -fsSL -o "$ICON_DIR/sonora.svg" "https://raw.githubusercontent.com/$REPO/main/assets/favicon.svg" 2>/dev/null || true
  cat > "$APP_DIR/sonora.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Sonora
Comment=Lightweight native desktop music player by MuaraAI
Exec=$INSTALL_DIR/sonora
Icon=sonora
Terminal=false
Categories=AudioVideo;Audio;Music;Player;
StartupWMClass=sonora
EOF
  log "Installed desktop launcher: $APP_DIR/sonora.desktop"
fi

log "Installed Sonora to $INSTALL_DIR/sonora"
case ":$PATH:" in
  *":$INSTALL_DIR:"*) ;;
  *) log "Note: add $INSTALL_DIR to your PATH to run 'sonora' from any terminal." ;;
esac
log "Done! Run 'sonora' (or open Sonora from your app menu)."
