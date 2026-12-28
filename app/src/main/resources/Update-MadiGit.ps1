# Launched by PortableUpdater, with the portable directory as working directory.
$ErrorActionPreference = 'Stop'
$root = $PWD.Path
if ($env:MADIGIT_STAGE -notmatch '^\.madigit-update-\d+$') { throw 'Invalid staging folder' }
$stage = Join-Path $root $env:MADIGIT_STAGE
$new = Join-Path $stage 'new'
$old = Join-Path $stage 'previous'
$exe = Join-Path $root 'MadiGit.exe'
$owner = Get-Process -Id ([int]$env:MADIGIT_PID)
$env:MADIGIT_STAGE = $null
$env:MADIGIT_PID = $null
[IO.Directory]::CreateDirectory($old) | Out-Null
[IO.File]::WriteAllText((Join-Path $stage 'ready'), 'ready')
if (!$owner.WaitForExit(90000)) { exit 1 }

function Move-PortableItem($from, $to, $name) {
    $source = Join-Path $from $name
    $target = Join-Path $to $name
    for ($attempt = 0; ; $attempt++) {
        try {
            if ([IO.Directory]::Exists($source)) { [IO.Directory]::Move($source, $target) }
            else { [IO.File]::Move($source, $target) }
            return
        } catch {
            if ($attempt -ge 20) { throw }
            Start-Sleep -Milliseconds 250
        }
    }
}

# Leave shortcuts, icons, settings and any user-created files at the root alone.
$saved = @()
$installed = @()
try {
    foreach ($name in 'MadiGit.exe', 'app', 'runtime', 'LICENSE') {
        if (Test-Path -LiteralPath (Join-Path $root $name)) {
            Move-PortableItem $root $old $name
            $saved += $name
        }
    }
    foreach ($name in 'LICENSE', 'runtime', 'app', 'MadiGit.exe') {
        Move-PortableItem $new $root $name
        $installed += $name
    }
    $app = Start-Process -FilePath $exe -WorkingDirectory $root -PassThru
    if ($app.WaitForExit(8000) -and $app.ExitCode -ne 0) { throw 'Startup failed' }
} catch {
    $reason = $_.Exception.Message
    try {
        foreach ($name in $installed) { Move-PortableItem $root $new $name }
        foreach ($name in $saved) { Move-PortableItem $old $root $name }
        Start-Process -FilePath $exe -WorkingDirectory $root
    } finally {
        $message = "MadiGit update failed. $reason" + [Environment]::NewLine + "Backup: $old"
        (New-Object -ComObject WScript.Shell).Popup($message, 30, 'MadiGit', 16) | Out-Null
    }
    exit 1
}
