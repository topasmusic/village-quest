# Village Quest Version Support

Village Quest uses a single-active-line development policy.

## 2.7.0 — Old Ferry Road and the Forgotten Kingdom

Village Quest **2.7.0** is available for Minecraft **26.4, 26.3, 26.2 and 1.21.11**.
Minecraft 26.3 remains the reference line for content development. Use the
[2.7.0 installation matrix](docs/release-2.7.0/INSTALL.md) for target-specific
Fabric Loader, Fabric API and Java requirements, and choose the matching
[GitHub release](https://github.com/topasmusic/village-quest/releases).
## 2.6.5 — Living Kingdoms

Village Quest **2.6.5** supports Minecraft **1.21.11, 26.2 and 26.3**. It fixes the
Making amends desk and mine illustration, and adds optional gameplay statistics
and feedback. See the [installation table](README.md#installation) for matching
client and server downloads.

## 2.6.4 — Living Kingdoms

Village Quest **2.6.4** is available for Minecraft **1.21.11, 26.2 and 26.3**.
Living Kingdoms is new to Minecraft 1.21.11, with village buildings and staff,
diplomacy, visiting traders, guild projects and roadside quests. This update
also fixes writing-supply progress and keeps honey harvests counting with
campfire smoke.

Minecraft 26.1.2 remains on **2.1.1**. Use the [installation table](README.md#installation)
to choose the correct file and dependencies. Keep client and server on the same
Village Quest version and back up your world before updating.

## 2.6.3 release

`Village Quest 2.6.3 — Living Kingdoms` is released for Minecraft `26.3` and
`26.2`. It adds roadside quests, parallel Core and Kingdom story progress,
personal restart, clearer quest rules and more reliable village services.
Both lines contain the same intended content with their native APIs and dependencies.
Older supported lines remain unchanged.

## 2.6.2 release

`Village Quest 2.6.2 — Living Kingdoms` is released for Minecraft `26.3` and
`26.2`, with illustrated Friends quests, tracker pins, village-story guidance,
updated optional quest rewards and the Minecraft 26.3 world-loading fix.
Both lines retain native APIs and dependencies; older supported lines remain unchanged.

## 2.6.1 release

`Village Quest 2.6.1 — Living Kingdoms` is released for Minecraft `26.3` and
`26.2` with matching mod content and target-native APIs/dependencies. The 26.2
port includes the complete 2.6 adventure plus 2.6.1 fixes and EN/DE/ES revisions.
Native Vanilla block availability follows each Minecraft version. The 26.2 port
and release were explicitly authorized; future content development remains on
26.3 and later backports require a new decision.

## 2.6.0 release

`Village Quest 2.6.0 — Living Kingdoms` is the content release for Minecraft
`26.3`. It adds settlement buildings, named staff, markets, diplomacy and travelling
NPC adventures. Its 26.3 release remains available; the later 2.6.1 release
adds fixes and brings the complete content to 26.2.

## 2.5.0 release

`Village Quest 2.5.0 — Bonds & Bounty` is released on 2026-10-12 for Minecraft `26.3` and `26.2` with matching content and native APIs/dependencies. The 26.2 port and release were explicitly authorized; future content is still developed only on 26.3. The earlier Roads of Concord publication was withdrawn on 2026-10-04 and is retained only as historical context.

## 2.4.2 release

`Village Quest 2.4.2` is the published caravan route reliability hotfix for Minecraft `26.3` and `26.2`. It preserves the 2.4.1 gameplay content. This does not change the single-active-line policy.

## 2.4.1 release

`Village Quest 2.4.1 - The Guild Comes to Town` is released for Minecraft `26.3` and `26.2` with the same gameplay content and guided Guild Notice Post journey. Minecraft `26.3` is the active content-development line. Minecraft `26.2` is the previous maintenance line.

## 2.4.0 content release

`Village Quest 2.4.0 - The Guild Comes to Town` was released for Minecraft `26.2`. It added Village Contacts, Guild Corners, local stories, identity-pair commissions, shared projects, and the Chronicle while preserving 2.3.1 saves.

## 2.3.1 maintenance release

`Village Quest 2.3.1 - Living Village Network Reliability Hotfix` is released exclusively for Minecraft `26.2`. It preserves the complete 2.3.0 content release while fixing shared-turn-in eligibility, historical village identity beyond eight records, and Notice Board payload bounds.

## 2.3.0 content release

`Village Quest 2.3.0 - Living Village Network` introduced the current content line exclusively for Minecraft `26.2`. It includes the complete save-compatible `2.2.1` quality and balance pass and is not backported to the two older Minecraft targets.

## 2.1.1 parity release

By explicit maintainer decision, `Village Quest 2.1.1 - Homesteads & Wayfinding` was published as an additional feature-parity release for:

- Minecraft `26.2`
- Minecraft `26.1.2`
- Minecraft `1.21.11`

The release contains the same intended features, fixes, documentation, and resources on all three targets with target-appropriate Mojang or Yarn APIs.

## Current support policy

- Minecraft `26.3` is the only active content-development line.
- Minecraft `26.4`, `26.2` and `1.21.11` have target-native Stable 2.7.0 builds. Minecraft `26.3` remains the reference line for active content development; other lines receive only deliberately scoped maintenance releases.
- New quests, systems, items, interfaces, balancing passes, visual redesigns, and other content updates are not automatically backported to previous lines.
- The released `2.1.x` builds for older Minecraft versions remain available for download.
- Older lines may receive deliberately scoped maintenance releases for confirmed bug fixes, crash prevention, save-safety fixes, severe exploits, and meaningful performance improvements.
- Every maintenance change is ported against the target line's own mappings and APIs, tested independently, and released separately from the active content line.
- Compatibility improvements, presentation changes, balance adjustments, and new content do not by themselves create a backport commitment.
- A new `26.3` content release does not require empty parity releases for maintenance lines. They remain on their latest stable build until a real maintenance batch is worth publishing.

When a later stable Minecraft version becomes the chosen Village Quest development target, it replaces `26.3` as the single active line. The previous line then moves to maintenance/archive status rather than creating another permanently active branch.

Exceptions require an explicit maintainer decision. Community demand and a very low-risk port may be considered, but neither guarantees a backport.
