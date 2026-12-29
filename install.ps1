$ErrorActionPreference = "Stop"

$Repo = "MuaraAI/Sonora"
$InstallDir = if ($env:SONORA_INSTALL_DIR) { $env:SONORA_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA "Sonora" }
$Version = if ($env:SONORA_VERSION) { $env:SONORA_VERSION } else { "latest" }
$Asset = "sonora-desktop-windows-x86_64"
$Archive = "$Asset.zip"
$SumFile = "DESKTOP_SHA256SUMS.txt"

if ($Version -eq "latest") {
    $BaseUrl = "https://github.com/$Repo/releases/latest/download"
} else {
    $Tag = if ($Version.StartsWith("v")) { $Version } else { "v$Version" }
    $BaseUrl = "https://github.com/$Repo/releases/download/$Tag"
}

$TmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("sonora-install-" + [System.Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $TmpDir | Out-Null

try {
    $ZipPath = Join-Path $TmpDir $Archive
    $SumPath = Join-Path $TmpDir $SumFile

    Write-Host "Downloading $Archive..."
    Invoke-WebRequest -Uri "$BaseUrl/$Archive" -OutFile $ZipPath -UseBasicParsing
    Invoke-WebRequest -Uri "$BaseUrl/$SumFile" -OutFile $SumPath -UseBasicParsing

    $ExpectedLine = Get-Content $SumPath | Where-Object { $_ -match ("\s\*?" + [regex]::Escape($Archive) + "$") } | Select-Object -First 1
    if (-not $ExpectedLine) {
        throw "Checksum for $Archive not found in $SumFile"
    }
    $Expected = ($ExpectedLine -split "\s+")[0].ToLowerInvariant()
    $Actual = (Get-FileHash -Path $ZipPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($Actual -ne $Expected) {
        throw "Checksum mismatch for $Archive (expected $Expected, got $Actual)"
    }
    Write-Host "SHA256 verified."

    Expand-Archive -Path $ZipPath -DestinationPath $TmpDir -Force
    $SrcExe = Join-Path (Join-Path $TmpDir $Asset) "sonora.exe"
    if (-not (Test-Path $SrcExe)) {
        throw "sonora.exe missing inside $Archive"
    }

    New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
    Copy-Item -Path $SrcExe -Destination (Join-Path $InstallDir "sonora.exe") -Force
    foreach ($Doc in @("LICENSE", "NOTICE")) {
        $DocSrc = Join-Path (Join-Path $TmpDir $Asset) $Doc
        if (Test-Path $DocSrc) {
            Copy-Item -Path $DocSrc -Destination (Join-Path $InstallDir $Doc) -Force
        }
    }

    $UserPath = [Environment]::GetEnvironmentVariable("Path", "User")
    $PathParts = if ($UserPath) { $UserPath -split ";" } else { @() }
    if ($PathParts -notcontains $InstallDir) {
        $NewPath = (@($PathParts | Where-Object { $_ }) + $InstallDir) -join ";"
        [Environment]::SetEnvironmentVariable("Path", $NewPath, "User")
        Write-Host "Added $InstallDir to your user PATH."
    }

    try {
        $StartMenu = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs"
        $ShortcutPath = Join-Path $StartMenu "Sonora.lnk"
        $Shell = New-Object -ComObject WScript.Shell
        $Shortcut = $Shell.CreateShortcut($ShortcutPath)
        $Shortcut.TargetPath = Join-Path $InstallDir "sonora.exe"
        $Shortcut.WorkingDirectory = $InstallDir
        $Shortcut.Description = "Lightweight native desktop music player by MuaraAI"
        $Shortcut.Save()
        Write-Host "Created Start Menu shortcut: $ShortcutPath"
    } catch {
        Write-Warning "Could not create Start Menu shortcut: $_"
    }

    Write-Host "Installed Sonora to $(Join-Path $InstallDir 'sonora.exe')"
    Write-Host "Done! Open Sonora from the Start Menu or run 'sonora' in a new terminal."
} finally {
    Remove-Item -Recurse -Force $TmpDir -ErrorAction SilentlyContinue
}
