#!/usr/bin/env bash
# Phonoscope: sblocca le temperature e i dettagli della batteria che Android nasconde alle app.
# Da incollare in un terminale Linux o macOS:
#   curl -fsSL https://raw.githubusercontent.com/andreiculeva/phonoscope/main/unlock/unlock.sh | bash
# Concede a Phonoscope tre permessi e non cambia altro.
main() {
  local app=io.github.andreiculeva.phonoscope wait=${PHONOSCOPE_WAIT:-600}
  local permissions="android.permission.DUMP android.permission.BATTERY_STATS android.permission.PACKAGE_USAGE_STATS"
  local adb dir=${XDG_CACHE_HOME:-$HOME/.cache}/phonoscope as="" last="" state d p out dump model missing done_=0

  # 1. adb: the one that is there, otherwise Google's own
  adb=$(command -v adb || true)
  if [ -z "$adb" ]; then
    adb=$dir/platform-tools/adb
    if [ ! -x "$adb" ]; then
      local os=linux; [ "$(uname)" = Darwin ] && os=darwin
      echo "Scarico adb da Google (circa 8 MB)..."
      mkdir -p "$dir" && curl -fsSL -o "$dir/pt.zip" "https://dl.google.com/android/repository/platform-tools-latest-$os.zip" || { echo "Download non riuscito."; return 1; }
      if command -v unzip >/dev/null; then unzip -qo "$dir/pt.zip" -d "$dir"; else python3 -m zipfile -e "$dir/pt.zip" "$dir"; fi
      rm -f "$dir/pt.zip"; chmod +x "$adb"
    fi
  fi
  "$adb" start-server >/dev/null 2>&1

  # 2. the phone or tablet
  echo "Collega il telefono o il tablet con il cavo USB e sblocca lo schermo."
  local until=$((SECONDS + wait))
  while :; do
    out=$($as "$adb" devices 2>/dev/null | tail -n +2)
    grep -qE '[[:space:]]device$' <<<"$out" && break
    case "$out" in *unauthorized*) state=unauthorized;; *"no permissions"*) state=denied;; *offline*) state=offline;; *) state=none;; esac
    if [ "$state" != "$last" ]; then
      case $state in
        unauthorized) echo 'Guarda lo schermo del dispositivo: accetta "Consentire debug USB?".';;
        denied) [ -z "$as" ] && { echo "Linux non lascia usare il cavo a questo utente: riavvio adb con sudo."; "$adb" kill-server >/dev/null 2>&1; as=sudo; sudo "$adb" start-server </dev/tty >/dev/null 2>&1; };;
        offline) echo "Dispositivo visto, ma non risponde. Scollega e ricollega il cavo.";;
        none) echo "In attesa... Il Debug USB deve essere attivo.";;
      esac
      last=$state
    fi
    [ $SECONDS -gt $until ] && { echo "Nessun dispositivo trovato. Controlla cavo e Debug USB, poi riprova."; return 1; }
    sleep 2
  done

  # 3. the command, on every device that has the app
  for d in $(grep -E '[[:space:]]device$' <<<"$out" | cut -f1); do
    model=$($as "$adb" -s "$d" shell getprop ro.product.model </dev/null | tr -d '\r')
    $as "$adb" -s "$d" shell pm path $app </dev/null 2>/dev/null | grep -q package: || { echo "$model: Phonoscope non è installato."; continue; }
    for p in $permissions; do $as "$adb" -s "$d" shell pm grant $app "$p" </dev/null 2>&1 | head -3; done
    # Asked back, not assumed
    dump=$($as "$adb" -s "$d" shell dumpsys package $app </dev/null); missing=""
    for p in $permissions; do grep -q "$p: granted=true" <<<"$dump" || missing="$missing $p"; done
    if [ -n "$missing" ]; then echo "$model: rifiutato:$missing"; echo 'Su Xiaomi attiva anche "Debug USB (Impostazioni di sicurezza)".'; continue; fi
    $as "$adb" -s "$d" shell am start -n $app/.MainActivity --es route section:HEAT </dev/null >/dev/null 2>&1
    echo "$model: Phonoscope è sbloccato, e resta sbloccato anche dopo i riavvii."
    done_=$((done_ + 1))
  done
  [ $done_ -gt 0 ] && echo "Fatto. Ora puoi disattivare il Debug USB e scollegare il cavo."
}
main
