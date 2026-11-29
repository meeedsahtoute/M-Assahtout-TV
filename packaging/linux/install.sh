#!/bin/sh
# Installs M. ASSAHTOUT TV for the current user (no root needed).
# Usage: ./install.sh            install
#        ./install.sh --uninstall remove
set -e
here="$(cd "$(dirname "$0")" && pwd)"
bin="$HOME/.local/bin"
apps="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
icons="${XDG_DATA_HOME:-$HOME/.local/share}/icons/hicolor/256x256/apps"

if [ "$1" = "--uninstall" ]; then
    rm -f "$bin/m-assahtout-tv" "$apps/m-assahtout-tv.desktop" "$icons/m-assahtout-tv.png"
    echo "M. ASSAHTOUT TV removed. Your local data is preserved."
    exit 0
fi

mkdir -p "$bin" "$apps" "$icons"
install -m 755 "$here/m-assahtout-tv" "$bin/m-assahtout-tv"
install -m 644 "$here/m-assahtout-tv.png" "$icons/m-assahtout-tv.png"
sed "s|^Exec=m-assahtout-tv|Exec=$bin/m-assahtout-tv|" "$here/m-assahtout-tv.desktop" > "$apps/m-assahtout-tv.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$apps" >/dev/null 2>&1 || true
# m-assahtout-tv:// links (the browser userscript) open the app
command -v xdg-mime >/dev/null 2>&1 && xdg-mime default m-assahtout-tv.desktop x-scheme-handler/m-assahtout-tv >/dev/null 2>&1 || true

echo "M. ASSAHTOUT TV installed to $bin/m-assahtout-tv"
if ! ldconfig -p 2>/dev/null | grep -q "libmpv\.so"; then
    echo
    echo "M. ASSAHTOUT TV plays video through libmpv, which isn't installed yet:"
    echo "  Debian/Ubuntu:  sudo apt install libmpv2   (Ubuntu 22.04: libmpv1)"
    echo "  Fedora:         sudo dnf install mpv-libs"
    echo "  Arch:           sudo pacman -S mpv"
fi
echo "Downloads above 360p use yt-dlp and FFmpeg. Install them with your package manager,"
echo "or let M. ASSAHTOUT TV fetch them (Settings -> Downloads)."
