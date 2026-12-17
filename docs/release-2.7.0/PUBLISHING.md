# Publishing Village Quest 2.7.0

Preparation status and the release recommendation are in the final audit.
Wait for the maintainer's explicit publishing approval.

| Minecraft | Planned GitHub tag | Platform changelog |
| --- | --- | --- |
| 26.4 | v2.7.0-mc26.4 | [26.4](../../26.4/releases/2.7.0-platforms.md) |
| 26.3 | v2.7.0-mc26.3 | [26.3](../../26.3/releases/2.7.0-platforms.md) |
| 26.2 | v2.7.0-mc26.2 | [26.2](../../26.2/releases/2.7.0-platforms.md) |
| 1.21.11 | v2.7.0-mc1.21.11 | [1.21.11](../../1.21.11/releases/2.7.0-platforms.md) |

Use the single source commit from the audit for all four release tags. For
each GitHub release use the line's `2.7.0-github.md` and attach the matching
runtime and sources archives. Use the SHA-256 list in the audit to verify the
exact files. The existing shared Topas publisher reads each platform changelog
from the tagged tree. Use its preview for every tag before dispatching that
publisher. This keeps the Modrinth and CurseForge runs tied to the same runtime
hash and avoids a second publisher dispatch.

The [description draft](PROJECT-DESCRIPTION.md) applies to both mod pages.
The [release highlights](FEATURES.md) and [full changelog](CHANGELOG.md) go
with the tagged repository. For gallery updates, capture the in-game Journey
Journal, ferry expedition, Crown Council and Great Hall with the final build.
The 2.6 screenshots are suitable as historical illustrations of 2.6.
