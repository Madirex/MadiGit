param([string]$Destination = (Join-Path $PSScriptRoot 'MadiGit-portable'))

$ErrorActionPreference = 'Stop'
$Destination = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Destination)
$shortcutPath = Join-Path (Split-Path -Parent $Destination) ((Split-Path -Leaf $Destination) -replace '-portable$', '')
$shortcutPath += '.lnk'
if (Test-Path -LiteralPath $Destination) {
    throw "La carpeta ya existe: $Destination. Elige otra ruta con -Destination."
}

$work = Join-Path ([IO.Path]::GetTempPath()) ('madigit-' + [guid]::NewGuid())
$null = New-Item -ItemType Directory -Path $work
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Download-ArchiveFile($Url, $Path) {
    & curl.exe --fail --location --silent --show-error --retry 2 --output $Path $Url
    if ($LASTEXITCODE -ne 0) { throw "No se pudo descargar $Url" }
}

try {
    Write-Host 'Descargando el runtime y las bibliotecas de la aplicación...'
    $base = Join-Path $work 'gitnuro.zip'
    Download-ArchiveFile 'https://github.com/JetpackDuba/Gitnuro/releases/download/2.2.0/Gitnuro_Windows_Portable_2.2.0.zip' $base
    if ((Get-FileHash -LiteralPath $base -Algorithm SHA256).Hash -ne '613FFC9759DF0AE71C0F31ABEF8C36F2DD3552D0F81DF387B3E0665234FC2291') {
        throw 'El ZIP de Gitnuro no coincide con su SHA-256.'
    }
    $bundle = Join-Path $work 'bundle'
    Expand-Archive -LiteralPath $base -DestinationPath $bundle
    $appDir = Join-Path $bundle 'app'

    Write-Host 'Descargando el compilador de Kotlin y un JDK temporal...'
    $jdk = Join-Path $work 'jdk.zip'
    Download-ArchiveFile 'https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.1%2B8/OpenJDK25U-jdk_x64_windows_hotspot_25.0.1_8.zip' $jdk
    Expand-Archive -LiteralPath $jdk -DestinationPath (Join-Path $work 'jdk')
    $java = (Get-ChildItem (Join-Path $work 'jdk/*/bin/java.exe') | Select-Object -First 1).FullName
    if (!$java) { throw 'No se encontró el ejecutable del JDK temporal.' }
    $compiler = Join-Path $work 'compiler'
    $null = New-Item -ItemType Directory -Path $compiler
    $kotlinVersion = '2.4.10'
    foreach ($artifact in 'kotlin-compiler-embeddable', 'kotlin-compose-compiler-plugin-embeddable', 'kotlin-reflect', 'kotlin-script-runtime') {
        $url = "https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/$artifact/$kotlinVersion/$artifact-$kotlinVersion.jar"
        Download-ArchiveFile $url (Join-Path $compiler "$artifact.jar")
    }

    Write-Host 'Compilando los cambios de MadiGit...'
    $source = Join-Path $PSScriptRoot 'app/src/main/kotlin/com/jetpackduba/gitnuro'
    $stringsPath = Join-Path $PSScriptRoot 'app/src/main/composeResources/values/strings.xml'
    $strings = [xml][IO.File]::ReadAllText($stringsPath)
    $welcome = [IO.File]::ReadAllText((Join-Path $source 'ui/WelcomePage.kt')).Replace("`r`n", "`n")
    # The binary base predates these three Compose resource IDs.
    foreach ($key in 'home_open_folder', 'home_no_repositories', 'home_scanning_repositories') {
        $value = ($strings.resources.string | Where-Object name -eq $key).'#text'
        if (!$value) { throw "Falta el recurso $key." }
        $welcome = $welcome.Replace("Res.string.$key", '"' + $value + '"')
    }
    $welcome = $welcome.Replace('title = stringResource(when {', 'title = when {').Replace("        }),`n        painter", "        },`n        painter")
    $welcome = $welcome.Replace('AppConstants.APP_NAME', '"MadiGit"')
    $welcomeFile = Join-Path $work 'WelcomePage.kt'
    [IO.File]::WriteAllText($welcomeFile, $welcome, $utf8)

    # Use the language behavior already provided by the binary base.
    $app = [IO.File]::ReadAllText((Join-Path $source 'App.kt')).Replace('AppConstants.APP_NAME', '"MadiGit"')
    $app = $app -replace '(?m)^.*(?:import .*toLocaleValue|val systemDefaultLocale|val appLanguageInitial|val appLanguage =|updateAppLanguageChanges\(appLanguage,).*$', ''
    $app = $app -replace '(?s)    @Composable\s+private fun updateAppLanguageChanges.*?\n    }', ''
    $appFile = Join-Path $work 'App.kt'
    [IO.File]::WriteAllText($appFile, $app, $utf8)

    $domain = Join-Path $PSScriptRoot 'domain/src/main/kotlin/com/jetpackduba/gitnuro/domain'
    $historySources = @(
        'GitHistory.kt'
        'GitSnapshot.kt'
        'UseCaseExecutor.kt'
        'usecases/OpenRepositoryUseCase.kt'
        'usecases/ResetBranchUseCase.kt'
        'usecases/DiscardEntriesUseCase.kt'
        'usecases/DeleteFileUseCase.kt'
        'usecases/DiscardHunkLineUseCase.kt'
        'usecases/ResetHunkUseCase.kt'
    ).ForEach({ Join-Path $domain $_ })
    $sources = @($appFile, $welcomeFile) + $historySources + @(
        'ui/Menu.kt'
        'ui/components/RepositoriesTabPanel.kt'
        'ui/components/TabLayout.kt'
        'ui/components/TabImage.kt'
        'ui/components/RepositoryTabs.kt'
        'system/FindRepositories.kt'
        'keybindings/Keybinding.kt'
        'ui/ClosedTabHistory.kt'
        'ui/AppViewModel.kt'
        'viewmodels/RepositoryTabViewModel.kt'
    ).ForEach({ Join-Path $source $_ })
    $classpath = (Get-ChildItem -LiteralPath $appDir -Filter '*.jar').FullName -join ';'
    $original = (Get-ChildItem -LiteralPath $appDir -Filter 'app-*.jar' | Select-Object -First 1).FullName
    $plugin = Join-Path $compiler 'kotlin-compose-compiler-plugin-embeddable.jar'
    & $java -cp "$compiler/*;$appDir/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler "-Xfriend-paths=$original" -no-stdlib -no-reflect -jvm-target 25 -cp $classpath "-Xplugin=$plugin" -d (Join-Path $appDir 'madigit.jar') @sources
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar MadiGit.' }

    $cfg = [IO.File]::ReadAllText((Join-Path $appDir 'Gitnuro.cfg'))
    $cfg = $cfg.Replace('[Application]', "[Application]`r`n" + 'app.classpath=$APPDIR\madigit.jar')
    [IO.File]::WriteAllText((Join-Path $appDir 'MadiGit.cfg'), $cfg, $utf8)
    Rename-Item -LiteralPath (Join-Path $bundle 'Gitnuro.exe') -NewName 'MadiGit.exe'
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'LICENSE') -Destination $bundle
    Move-Item -LiteralPath $bundle -Destination $Destination

    $exe = Join-Path $Destination 'MadiGit.exe'
    $shell = New-Object -ComObject WScript.Shell
    $shortcut = $shell.CreateShortcut($shortcutPath)
    $shortcut.TargetPath = $exe
    $shortcut.WorkingDirectory = $Destination
    $shortcut.IconLocation = "$exe,0"
    $shortcut.Save()
    Write-Host "Ya puedes abrir MadiGit con $shortcutPath"
} finally {
    $resolvedWork = (Resolve-Path -LiteralPath $work).Path
    $tempDirectory = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\')
    if ((Split-Path -Parent $resolvedWork) -eq $tempDirectory -and (Split-Path -Leaf $resolvedWork) -match '^madigit-[0-9a-f-]{36}$') {
        Remove-Item -LiteralPath $resolvedWork -Recurse -Force
    }
}
