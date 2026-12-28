# Phonoscope: sblocca le temperature e i dettagli della batteria che Android nasconde alle app.
# Da incollare in PowerShell:
#   irm https://raw.githubusercontent.com/andreiculeva/phonoscope/main/unlock/unlock.ps1 | iex
# Concede a Phonoscope tre permessi e non cambia altro. Funziona con Windows PowerShell 5.1 e successivi.
& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'
    $app = 'io.github.andreiculeva.phonoscope'
    $permissions = 'android.permission.DUMP', 'android.permission.BATTERY_STATS', 'android.permission.PACKAGE_USAGE_STATS'
    $wait = if ($env:PHONOSCOPE_WAIT) { [int]$env:PHONOSCOPE_WAIT } else { 600 }
    $e = [char]0xE8 # Spelled out, so that the text survives any encoding

    function Say($text, $color = 'Gray') { Write-Host $text -ForegroundColor $color }

    # adb writes ordinary messages where PowerShell expects errors, so they are read as text
    function Adb {
        $ErrorActionPreference = 'Continue'
        $out = & $script:adb @args 2>&1 | ForEach-Object { "$_" }
        return ($out -join "`n")
    }

    function Devices {
        foreach ($line in (Adb devices) -split "`r?`n") {
            if ($line -match '^(\S+)\s+(device|unauthorized|offline|no permissions)') { [pscustomobject]@{ Id = $Matches[1]; State = $Matches[2] } }
        }
    }

    function Pair {
        Say ''
        Say 'Sul dispositivo: Opzioni sviluppatore, Debug wireless, Accoppia dispositivo con codice.' 'White'
        $where = (Read-Host 'Indirizzo IP e porta mostrati in quella finestra (es. 192.168.1.20:41235)').Trim()
        $code = (Read-Host 'Codice di 6 cifre').Trim()
        Say (Adb pair $where $code)
        Start-Sleep 4
        if (-not (Devices | Where-Object State -eq 'device')) {
            $where = (Read-Host 'Ora chiudi quella finestra e scrivi IP e porta della pagina Debug wireless').Trim()
            Say (Adb connect $where)
        }
    }

    try {
        # 1. adb: the one that is there, otherwise Google's own
        $found = Get-Command adb -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        $folder = Join-Path $env:LOCALAPPDATA 'Phonoscope'
        $own = Join-Path $folder 'platform-tools\adb.exe'
        if ($found) { $script:adb = $found.Source }
        else {
            if (-not (Test-Path $own)) {
                Say 'Scarico adb da Google (circa 8 MB)...'
                [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
                New-Item -ItemType Directory -Force $folder | Out-Null
                $zip = Join-Path $folder 'platform-tools.zip'
                Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
                Expand-Archive -Force $zip $folder
                Remove-Item $zip
            }
            $signature = Get-AuthenticodeSignature $own
            if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch 'Google') { Say 'adb.exe non ha la firma di Google, quindi mi fermo. Cancella questa cartella e riprova:' 'Red'; Say $folder; return }
            $script:adb = $own
        }
        Adb start-server | Out-Null

        # 2. the phone or tablet
        Say 'Collega il telefono o il tablet al PC con il cavo USB e sblocca lo schermo.' 'White'
        if (-not [Console]::IsInputRedirected) { Say 'Senza cavo: premi W per usare il Wi-Fi.' }
        $last = ''
        $until = (Get-Date).AddSeconds($wait)
        while ($true) {
            $seen = @(Devices)
            if ($seen | Where-Object State -eq 'device') { break }
            $state = if ($seen) { $seen[0].State } else { 'none' }
            if ($state -ne $last) {
                if ($state -eq 'unauthorized') { Say 'Guarda lo schermo del dispositivo: accetta "Consentire debug USB?".' 'Yellow' }
                elseif ($state -eq 'none') { Say 'In attesa... Il Debug USB deve essere attivo.' }
                else { Say "Dispositivo visto, ma non risponde ($state). Scollega e ricollega il cavo." 'Yellow' }
                $last = $state
            }
            if ((Get-Date) -gt $until) { Say 'Nessun dispositivo trovato. Controlla cavo e Debug USB, poi incolla di nuovo la riga.' 'Red'; return }
            if (-not [Console]::IsInputRedirected -and [Console]::KeyAvailable -and [Console]::ReadKey($true).Key -eq 'W') { Pair; $last = '' }
            Start-Sleep 2
        }

        # 3. the command, on every device that has the app
        $done = 0
        foreach ($d in @(Devices | Where-Object State -eq 'device')) {
            $model = (Adb -s $d.Id shell getprop ro.product.model).Trim()
            if ((Adb -s $d.Id shell pm path $app) -notmatch 'package:') { Say "${model}: Phonoscope non $e installato." 'Yellow'; continue }
            $said = foreach ($p in $permissions) { Adb -s $d.Id shell pm grant $app $p }
            # Asked back, not assumed
            $dump = Adb -s $d.Id shell dumpsys package $app
            $missing = $permissions | Where-Object { $dump -notmatch ([regex]::Escape($_) + ': granted=true') }
            if ($missing) {
                Say "${model}: rifiutato." 'Red'
                Say (($said | Where-Object { $_ }) -join "`n")
                Say 'Su Xiaomi attiva anche "Debug USB (Impostazioni di sicurezza)".'
                continue
            }
            Adb -s $d.Id shell am start -n "$app/.MainActivity" --es route section:HEAT | Out-Null
            Say "${model}: Phonoscope $e sbloccato, e resta sbloccato anche dopo i riavvii." 'Green'
            $done++
        }
        if ($done) { Say 'Fatto. Ora puoi disattivare il Debug USB e scollegare il cavo.' }
        if (-not $found) { Adb kill-server | Out-Null }
    } catch { Say "Qualcosa $e andato storto: $($_.Exception.Message)" 'Red' }
}
