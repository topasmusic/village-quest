# Build Village Quest 2.7.0 locally

Use the source commit in the final audit manifest. The release tree pins the
Gradle wrapper, Loom, Minecraft, Fabric Loader and Fabric API per line. The four
lines default to `build_channel=stable` and `mod_version=2.7.0`.

On a Topas workstation, run these commands from the shared Topas Mods root.
The starter obtains Java, Gradle and the build mirror from the current PC's
local runtime configuration.

```powershell
foreach ($line in @('26.3', '26.4', 'backports/26.2', 'backports/1.21.11')) {
    & './tools/Invoke-TopasProject.ps1' -Project "MC MODS/Topas Mods/Village Quest 2.7/$line" `
        -Task verifyQuality -TaskArguments @('build', '--offline', '--continue')
    if ($LASTEXITCODE) { throw "Stable build failed for $line" }
}
```

Use the PC-local setup described in the Topas starter documentation to prepare
dependencies before an offline build. On a standalone build host, the GitHub
build workflow documents the checked-in wrapper and its Java matrix. It uses
Java 25 for Minecraft 26.4, 26.3 and 26.2, and Java 21 for Minecraft 1.21.11.

Match the runtime and sources files to their Minecraft suffix. Verify the
packaged metadata, resources and hash list before using the artifacts for a
release. Archive timestamps and entry order are fixed by Gradle. Cross-host
byte-for-byte rebuild equivalence requires the same environment and remains
a separate verification.
