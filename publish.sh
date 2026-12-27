#!/usr/bin/env bash
# يرفع المشروع على GitHub، ينتظر البناء، وينزّل الـAPK. يحتاج git و gh (بعد gh auth login)
set -e
cd "$(dirname "$0")"
[ -d .git ] || git init -q -b main
# كلمة سر تشفير مفتاح التوقيع (المفتاح نفسه هو القديم من كاش GitHub)
PASSF="$HOME/.arabizer-key.pass"
[ -s "$PASSF" ] || (umask 077; head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' > "$PASSF")
command -v openssl >/dev/null || pkg install -y openssl-tool
gh secret set KEY_PASS < "$PASSF"
git add -A
git commit -qm "build" || true
git push -q origin main
SHA=$(git rev-parse HEAD); ID=""
for i in $(seq 30); do
  ID=$(gh run list --commit "$SHA" --limit 1 --json databaseId -q '.[0].databaseId')
  [ -n "$ID" ] && break; sleep 4
done
gh run watch "$ID" --exit-status || { LOG="$HOME/storage/downloads/arabizer-errors.txt"; [ -d "$HOME/storage/downloads" ] || LOG=errors.txt
  gh run view "$ID" --log-failed | grep -E -A3 "error:|error |FAILED|went wrong|Exception:|CMake Error" | head -120 > "$LOG" || true
  cat "$LOG"; echo "فشل البناء. دز هذا الملف: $LOG"; exit 1; }
if rm -rf keytmp && gh run download "$ID" -n keybox -D keytmp 2>/dev/null; then
  BK="$HOME/.arabizer-signing.keystore"
  openssl enc -d -aes-256-cbc -pbkdf2 -pass "file:$PASSF" -in keytmp/keybox.enc -out "$BK"
  base64 "$BK" | gh secret set KEY_B64
  cp "$BK" "$HOME/storage/downloads/arabizer-key-BACKUP.keystore" 2>/dev/null || true
  rm -rf keytmp; echo "تم تثبيت مفتاح التوقيع"
fi
rm -rf out && gh run download "$ID" -n arabizer-apk -D out
APK=$(ls out/*arm64*.apk)
[ -d "$HOME/storage/downloads" ] && cp "$APK" "$HOME/storage/downloads/arabizer.apk" && echo "انتسخ للتنزيلات: arabizer.apk"
URL=$(gh release view --json url -q .url 2>/dev/null || true)
[ -n "$URL" ] && echo "نُشر تلقائياً على Releases: $URL"
echo "تم: $(pwd)/$APK (للأجهزة القديمة 32-bit استعمل ملف armeabi-v7a)"
