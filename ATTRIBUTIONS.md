# Attributions and third-party services

NexLauncher is an independent launcher. It is **not** affiliated with, endorsed by or
sponsored by Mojang Studios, Microsoft, Modrinth, CurseForge/Overwolf, FabricMC, the Quilt
project, MinecraftForge or NeoForged.

## Data sources

| Service | Used for | Terms / notes |
| --- | --- | --- |
| `piston-meta.mojang.com`, `resources.download.minecraft.net` | Minecraft version metadata, client jars, libraries, assets | Files are downloaded at install time only; nothing is redistributed. Minecraft is a trademark of Mojang Studios. |
| `launchercontent.mojang.com` | Launcher news / Java patch notes | Public launcher content endpoint. |
| `api.modrinth.com` (v2) | Mod, resource pack, shader and modpack search, project pages, versions, dependencies | Modrinth API is public. NexLauncher sets a descriptive User-Agent and does not exceed documented rate limits intentionally; downloads point at Modrinth's own CDN URLs. Project licensing is shown on each project page where the API returns it. |
| `api.curseforge.com` (v1) | CurseForge search, projects, files and modpacks | Requires a free API key issued by Overwolf/CurseForge. The key is entered by the user and stored only in app-private preferences. Files whose authors disable third-party downloads are reported as unavailable instead of being mirrored. |
| `meta.fabricmc.net` | Fabric loader versions and profiles | Public meta API. |
| `meta.quiltmc.org` | Quilt loader versions and profiles | Public meta API. |
| `maven.minecraftforge.net`, `files.minecraftforge.net` | Forge versions and installers | Public Maven. The official installer is executed locally when a Java runtime is imported. |
| `maven.neoforged.net` | NeoForge versions and installers | Public Maven. Installer executed locally when possible. |
| `login.microsoftonline.com`, `*.auth.xboxlive.com`, `api.minecraftservices.com` | Microsoft/Xbox/Minecraft authentication | Official OAuth 2.0 device-code flow. No password is ever collected. |
| `crafatar.com` (optional avatar rendering) | Account avatar URLs supplied by Mojang profiles | Not used for authentication; only for rendering the skin URL returned by the Minecraft profile API. |
| `github.com/MojoLauncher/android-openjdk-build-multiarch` (rolling releases) | Android OpenJDK packs (`jre8/17/21/25-pojav.zip`) used for the on-device JVM | OpenJDK is GPLv2 with the Classpath Exception. Downloaded at runtime by the user, not redistributed inside the APK. |
| `github.com/MojoLauncher/unilwjgl3-builder` (v3.4.3-r6) | LWJGL 3.4.3 Android jars and `natives-linux-arm64` libraries | LWJGL is BSD-3-Clause; the Android/EGL patches follow the upstream project's licence. Downloaded at runtime, not redistributed inside the APK. |

No third-party launcher source code (PojavLauncher, Amethyst, MojoLauncher application code) is
bundled. The JNI bridge in `app/src/main/cpp/nex_jni.c` is original code written for this
project. If the GLFW/EGL glue from a GPLv3 launcher is ever integrated (see
`docs/NATIVE_RUNTIME.md` §4), this app becomes a GPLv3 derivative work.

## Cosmetics

All skins and capes under `app/src/main/assets/cosmetics/` are drawn by
`tools/gen_cosmetics.py` from colour palettes defined in that script. They are original works
made for NexLauncher, are not copied from any community skin pack, and carry no third-party
licence or credit requirement. Skins the user imports from their device stay on the device and
remain the property of their author.

## Libraries

- AndroidX / Jetpack Compose (Apache License 2.0)
- OkHttp (Apache License 2.0)
- kotlinx.serialization and kotlinx.coroutines (Apache License 2.0)
- Coil image loading (Apache License 2.0)
- JUnit for unit tests (Eclipse Public License 1.0)

## Rendering backends

GL4ES (MIT), Zink/Mesa (MIT and other permissive licenses) and VirGL (MIT) are **not**
distributed with this build. The launcher detects them if their native libraries are
present in the installed package and reports their status honestly; it never advertises a
backend that is not integrated.

## Limit of responsibility

NexLauncher does not bypass Minecraft ownership checks. Online play requires a Microsoft
account that owns Minecraft: Java Edition; the launcher validates this through the official
Minecraft profile endpoint. Offline profiles are for single player/LAN use only.
