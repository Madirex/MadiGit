# MadiGit - Multiplatform Git Client

## MadiGit portátil para Windows x64

Descarga el ZIP de la [última versión de MadiGit](https://github.com/Madirex/MadiGit/releases/latest), extrae la carpeta completa y abre **MadiGit.exe**. El paquete incluye Java. Para crear un acceso directo, haz clic derecho en el ejecutable y selecciona **Mostrar más opciones → Enviar a → Escritorio (crear acceso directo)**.

### Actualizar desde MadiGit

En las versiones del portátil de Windows x64 que incluyen el actualizador, pulsa el aviso de nueva versión de la barra inferior. Termina primero las operaciones de Git y los comandos de la terminal. Al confirmar **Actualizar y reiniciar**, MadiGit descarga el ZIP de la versión oficial, comprueba su SHA-256 y vuelve a abrirse en la misma ubicación.

Los grupos, iconos, pestañas y preferencias permanecen en `%APPDATA%\gitnuro`. El reinicio cierra las sesiones de la terminal. La versión anterior se guarda en `.madigit-update-…\previous` dentro de la carpeta portátil. Cuando compruebes que todo funciona, puedes eliminar esa carpeta de actualización para recuperar espacio.

Si el botón abre GitHub, descarga el ZIP de Windows, extrae la carpeta completa y abre el nuevo ejecutable después de cerrar la versión anterior. Usa el mismo usuario de Windows para recuperar tus preferencias.

### Preparar el portátil desde el código fuente

1. Abre PowerShell en la carpeta donde quieras guardar MadiGit. Clona el repositorio y entra en él.

   ```powershell
   git clone --branch develop https://github.com/Madirex/MadiGit.git
   cd MadiGit
   ```

2. Ejecuta este comando y espera a que termine.

   ```powershell
   powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Preparar-MadiGit.ps1
   ```

3. Haz doble clic en **MadiGit.lnk**, que aparecerá en esa misma carpeta. También puedes abrir `MadiGit-portable\MadiGit.exe`.

La preparación se hace una vez y requiere conexión a Internet. El script descarga la base portátil de Gitnuro, compila los cambios de MadiGit y crea el acceso directo. El paquete incluye Java y funciona sin instalar herramientas de desarrollo. Las descargas de compilación se eliminan al terminar.

## Actualizaciones

La barra inferior muestra la versión instalada de MadiGit. El aviso de actualización abre la release de **MadiGit** en GitHub. Si Gitnuro publica una versión superior a la última de MadiGit, aparece un icono de información junto a la versión. Púlsalo para comparar la instalación local y las dos versiones publicadas.

## Terminal integrada

Pulsa **Terminal** en la barra superior para abrir una sesión en la carpeta del repositorio. Cada pestaña conserva su propia sesión.

En Windows se abre PowerShell dentro de MadiGit. Las compilaciones para Linux y macOS usan la shell indicada en `$SHELL` (por ejemplo, Bash o Zsh) o `/bin/sh` si no está disponible. El paquete portátil de la sección anterior es exclusivo de Windows.

- Arrastra el borde superior del panel para ajustar su altura.
- Pulsa **Terminal** otra vez o la flecha hacia abajo para ocultar el panel sin detener los comandos.
- La **X** termina la sesión. Si escribes `exit`, puedes iniciarla de nuevo con la flecha circular.
- El icono de abrir en otra ventana sigue disponible para usar la terminal externa configurada en los ajustes.

MadiGit recuerda por repositorio si el panel estaba visible. Al volver a abrir la pestaña se inicia una sesión nueva si el panel estaba abierto. Al salir de la aplicación terminan los procesos y se pierde la salida anterior.

Los comandos de Git que escribas en la terminal quedan fuera del historial de **Undo** y **Redo**.

## Deshacer y rehacer en MadiGit

En la barra superior, pasa el ratón sobre **Undo** para ver qué acción se puede deshacer. Pulsa **Redo** para repetirla. Cada pestaña guarda una sola operación en memoria. Al cerrar la pestaña se pierde ese historial.

- **Commit** y **Amend** recuperan la posición anterior de la rama y conservan los cambios en tus archivos.
- **Reset** recupera la posición anterior y los cambios preparados. Para un reset duro y para los descartes, MadiGit guarda también el contenido de los archivos afectados.
- Puedes recuperar ramas locales eliminadas, deshacer la creación de una rama, volver de un checkout y restaurar la configuración de un remoto eliminado. También se admiten rebase simple, cherry-pick y revert completados sin conflictos.

Si han cambiado los archivos que habría que sobrescribir, MadiGit bloquea la restauración. Las copias de archivos admiten hasta 32 MiB en total por estado y 10 000 rutas de archivos normales. Si no puede guardar el estado, la operación de Git sigue adelante sin opción de deshacer.

**Un push no se deshace.** Para revertir un commit publicado, usa **Revert Commit**. MadiGit comprueba las referencias remotas disponibles en tu equipo.

## Gitnuro (proyecto original)

[![Gitnuro release](https://img.shields.io/github/v/release/JetpackDuba/Gitnuro?color=blue&label=Gitnuro)](https://github.com/JetpackDuba/Gitnuro/releases/latest)

![Icon](res/img/cover.png)

MadiGit is a GPL-3.0 fork of [Gitnuro](https://github.com/JetpackDuba/Gitnuro), created by JetpackDuba. It uses JetBrains Compose and JGit. The links and development instructions below refer to the upstream project.

The main goal of Gitnuro is to provide a multiplatform open source Git client without any kind of constraint to how you
can use it nor relying on web technologies.

### Download/Install Gitnuro

Linux:

- Available as Flatpak [here](https://flathub.org/apps/details/com.jetpackduba.Gitnuro) or by
  running `flatpak install com.jetpackduba.Gitnuro` if you have Flatpak & Flathub already setup.
    - If Flathub is not set up, you can add the source with the following
      command `flatpak remote-add --if-not-exists flathub https://dl.flathub.org/repo/flathub.flatpakrepo`.
- JAR file can be executed as a portable version (Requires JRE 17).

Windows:

- [Installable & portable version](https://github.com/JetpackDuba/Gitnuro/releases/latest).

MacOS:

- [DMG](https://github.com/JetpackDuba/Gitnuro/releases/latest).
- Using hombrew: `brew install jetpackduba/apps/gitnuro`

## Features

Gitnuro has support for the following features:

- View diffs for text based files.
- View your history log and all its branches.
- Add (stage) & reset (unstage) files.
- Stage & unstage of hunks.
- Checkout files (revert changes of uncommitted files).
- Clone.
- Commit.
- Reset commits.
- Revert commits.
- Amend previous commit.
- Merge.
- Rebase.
- Create and delete branches locally.
- Create and delete tags locally.
- View remote branches.
- Pull and push.
- Stash and pop stash.
- Checkout a commit (detached HEAD).
- View changes/diff in images (side to side comparison).
- Force push.
- Remove branches from remote.
- Manage remotes.
- Start a new local repository.
- Search by commit message/author/commit id.
- Rebase interactive.
- Blame file.
- View file history.
- Theming.
- Side by side diff in text files.
- Stage/Unstage specific lines.
- Submodules support.
- Change the tracking of a specific branch.
- View stashes in the log tree.
- Syntax highlighting for diff.
- Customizations settings.

<details>
  <summary><b>Features planned</b></summary>

- Create/Apply patches
- Remove tags from remote.
- Various log options like showing the author, filtering by current branch o hide remote branches.

</details>

## Contributing

If you find a bug or you would like to suggest a new feature, feel free to open an issue.

Pull requests are also welcome but please create an issue first if it's a new feature. If you want to work on an
existing issue, please comment so I'm aware of it and discuss the changes if required.
See [this page](DEVELOPMENT.md) for how to set up your development environment.

## LLM / AI Policy

This project does not use any AI/LLM generated code or code written with assistance of such tools, and as project 
creator and maintainer, it is my wish to keep things that way. Any pull request that does not satisfy this requirement
is going to be rejected.

## FAQ

> Is Gitnuro completly free?

Yes, free in both meanings of the word (in money and freedom).

> Does Gitnuro keep track of my data?

Gitnuro does not track data in any way, don't worry.

> I don't like the built-in themes, can I create a custom one?

Gitnuro includes the option to set custom themes in a JSON format. Keep in mind that themes may break with new releases,
making the default theme the fallback option.

For the latest stable version, you can use this JSON as an example:

```
{
    "primary": "FF456b00",
    "primaryVariant": "FF456b00",
    "onPrimary": "FFFFFFFFF",
    "secondary": "FF9c27b0",
    "onBackground": "FF141f00",
    "onBackgroundSecondary": "FF595858",
    "error": "FFc93838",
    "onError": "FFFFFFFF",
    "background": "FFe7f2d3",
    "backgroundSelected": "C0cee1f2",
    "surface": "FFc5f078",
    "secondarySurface": "FFedeef2",
    "tertiarySurface": "FFF4F6FA",
    "addFile": "FF32A852",
    "deletedFile": "FFc93838",
    "modifiedFile": "FF0070D8",
    "conflictingFile": "FFFFB638",
    "dialogOverlay": "AA000000",
    "normalScrollbar": "FFCCCCCC",
    "hoverScrollbar": "FF0070D8",
    "diffLineAdded": "FF0070D8",
    "diffLineRemoved": "FF0070D8",
    "onSecondary": "FF000000",
    "diffContentAdded": "FF000000",
    "diffContentRemoved": "FF000000",
    "diffKeyword": "FF000000", 
    "diffAnnotation": "FF000000",
    "diffComment": "FF000000",
    "isLight": true
}
```

Colors are in ARGB Hex format.

> Why isn't the Mac version signed?

~~The cost of the Apple Developer Program is quite high with a platform that currently has very few users. I may pay for
it if it's a very requested feature but not for now.~~
The current versions are signed but only available for Apple Silicon devices.

> Authentication has failed. What's wrong?

Currently there are some limitations regarding this topic. Here are some known problematic setups:

- Multicast DNS remote URL (https://github.com/JetpackDuba/Gitnuro/issues/19) with this
  workaround (https://github.com/JetpackDuba/Gitnuro/issues/19#issuecomment-1374431720).
- Self signed server certificate (https://github.com/JetpackDuba/Gitnuro/issues/48)

If the authentication fails and you think its due to a different reason, please open a new issue.


> Does it support Git credentials manager (aka manager-core)?

Yes, it should work out of the box. If it's not, try specifying the full path of the binary in your `.gitconfig`.

Example for linux:

```
[credential]
   helper = /usr/share/git-credential-manager-core/git-credential-manager-core
```

Example for windows (you may want to edit `C:\Program Files\Git\etc\gitconfig`):

```
[credential]
   helper = C:/Program Files/Git/mingw64/bin/git-credential-manager-core.exe
```

## Sponsors

Thank you to all the sponsors for helping improve Gitnuro and JetBrains for providing the necessary tooling.

