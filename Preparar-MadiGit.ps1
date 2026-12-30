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
    Download-ArchiveFile 'https://github.com/JetpackDuba/Gitnuro/releases/download/2.3.0/Gitnuro_Windows_Portable_2.3.0.zip' $base
    if ((Get-FileHash -LiteralPath $base -Algorithm SHA256).Hash -ne '61D22CB71DD2F3A70B8C5AA1880E5087CF1141C9358B87EB192B7DC99D35898C') {
        throw 'El ZIP de Gitnuro no coincide con su SHA-256.'
    }
    $bundle = Join-Path $work 'bundle'
    Expand-Archive -LiteralPath $base -DestinationPath $bundle
    $appDir = Join-Path $bundle 'app'

    Write-Host 'Preparando la terminal integrada...'
    $terminalLibraries = [ordered]@{
        'https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/org/jetbrains/jediterm/jediterm-ui/3.76/jediterm-ui-3.76.jar' = 'C0FF581B985A431F0F66BBAA34CBEEE89084B5533E4FDD3D3615A3B390B3C52F'
        'https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/org/jetbrains/jediterm/jediterm-core/3.76/jediterm-core-3.76.jar' = '3808FFF4FCAF53CB57C411726F52605EF8E3FCF26B40B2902752A722EE178A0B'
        'https://repo.maven.apache.org/maven2/org/jetbrains/pty4j/pty4j/0.14.0/pty4j-0.14.0.jar' = '4190D2A6AFBFAF80B538FB5DFF3978B541C344C07398ED317BB7C87E6D8A6745'
        'https://repo.maven.apache.org/maven2/net/java/dev/jna/jna-platform/5.19.1/jna-platform-5.19.1.jar' = '3B3864F5B449E9C3C24B16861524B622B086563F44E0CD8384C8EFC5A6052F82'
    }
    $terminalClasspath = foreach ($url in $terminalLibraries.Keys) {
        $name = [IO.Path]::GetFileName($url)
        $target = Join-Path $appDir $name
        Download-ArchiveFile $url $target
        if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash -ne $terminalLibraries[$url]) {
            throw "La biblioteca $name no coincide con su SHA-256."
        }
        'app.classpath=$APPDIR\' + $name
    }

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
    # Extend the bundled Layout entry without replacing its version-specific settings.
    $app = $app.Replace('suspend fun start(args: Array<String>) {', 'suspend fun start(args: Array<String>) { com.jetpackduba.gitnuro.ui.dialogs.settings.installPortableTabSettings()')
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
    # This string is present on main but not in the 2.3.0 release resources.
    $diffFile = Join-Path $work 'DiffPane.kt'
    $diff = [IO.File]::ReadAllText((Join-Path $source 'ui/diff/DiffPane.kt'))
    [IO.File]::WriteAllText($diffFile, $diff.Replace('stringResource(Res.string.diff_pane_no_changes)', '"No content changes to display"'), $utf8)
    $constants = Join-Path $PSScriptRoot 'common/src/main/kotlin/com/jetpackduba/gitnuro/common/AppConstants.kt'
    $sources = @($appFile, $welcomeFile, $diffFile, $constants) + $historySources + @(
        'ui/components/TabPreferences.kt'
        'ui/dialogs/settings/TabSettings.kt'
        'ui/diff/DiffImage.kt'
        'ui/diff/DiffSearch.kt'
        'ui/components/BottomInfoBar.kt'
        'updates/Update.kt'
        'updates/UpdatesRepository.kt'
        'updates/PortableUpdater.kt'
        'ui/Menu.kt'
        'terminal/TabTerminal.kt'
        'terminal/TerminalPanel.kt'
        'terminal/TerminalWidget.kt'
        'ui/components/RepositoriesTabPanel.kt'
        'ui/components/PendingWork.kt'
        'ui/components/TabLayout.kt'
        'ui/components/TabImage.kt'
        'ui/components/RepositoryTabs.kt'
        'system/FindRepositories.kt'
        'keybindings/Keybinding.kt'
        'ui/ClosedTabHistory.kt'
        'ui/AppViewModel.kt'
        'viewmodels/RepositoryTabViewModel.kt'
    ).ForEach({ Join-Path $source $_ })
    $sources += Join-Path $PSScriptRoot 'portable/PortableTabSettings.kt'
    $sources += Join-Path $PSScriptRoot 'data/src/main/kotlin/com/jetpackduba/gitnuro/data/git/diff/GetDiffContentGitAction.kt'
    $classpath = (Get-ChildItem -LiteralPath $appDir -Filter '*.jar').FullName -join ';'
    $original = (Get-ChildItem -LiteralPath $appDir -Filter 'app-*.jar' | Select-Object -First 1).FullName
    $plugin = Join-Path $compiler 'kotlin-compose-compiler-plugin-embeddable.jar'
    & $java -cp "$compiler/*;$appDir/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler "-Xfriend-paths=$original" -no-stdlib -no-reflect -jvm-target 25 -cp $classpath "-Xplugin=$plugin" -d (Join-Path $appDir 'madigit.jar') @sources
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar MadiGit.' }

    $bin = Split-Path -Parent $java
    $drawable = Join-Path $work 'branding/composeResources/com.jetpackduba.gitnuro.app.generated.resources/drawable'
    $null = New-Item -ItemType Directory -Path $drawable -Force
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'icons/logo.svg') -Destination $drawable
    & (Join-Path $bin 'jar.exe') --update --file (Join-Path $appDir 'madigit.jar') -C (Join-Path $work 'branding') composeResources -C (Join-Path $PSScriptRoot 'app/src/main/resources') Update-MadiGit.ps1
    if ($LASTEXITCODE) { throw 'No se pudo incluir el logo de MadiGit.' }

    $version = (Get-Content -LiteralPath (Join-Path $PSScriptRoot 'latest.json') -Raw | ConvertFrom-Json).appVersion
    $output = Join-Path $work 'packaged'
    $cfg = [IO.File]::ReadAllText((Join-Path $appDir 'Gitnuro.cfg'))
    $cfg = $cfg -replace '(?m)^java-options=-Djpackage\.app-version=[^\r\n]+', "java-options=-Djpackage.app-version=$version"
    Remove-Item -LiteralPath (Join-Path $appDir 'Gitnuro.cfg')
    & (Join-Path $bin 'jpackage.exe') --type app-image --name MadiGit --vendor Madirex --app-version $version --icon (Join-Path $PSScriptRoot 'icons/icon.ico') --dest $output --input $appDir --main-jar madigit.jar --main-class com.jetpackduba.gitnuro.MainKt --runtime-image (Join-Path $bundle 'runtime')
    if ($LASTEXITCODE) { throw 'No se pudo empaquetar el ejecutable de MadiGit.' }
    $bundle = Join-Path $output 'MadiGit'
    $appDir = Join-Path $bundle 'app'
    $entries = @('[Application]', 'app.classpath=$APPDIR\madigit.jar') + $terminalClasspath
    $cfg = $cfg.Replace('[Application]', ($entries -join "`r`n"))
    [IO.File]::WriteAllText((Join-Path $appDir 'MadiGit.cfg'), $cfg, $utf8)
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
