# Credits

## VEXOR team

- **Ajay Pannu** — owner, final decisions, in-game testing and runtime
  sign-off.
- **ChatGPT** — project lead and architecture reviewer.
- **Muse** — implementer.

No other person or AI system is a member of the VEXOR team or holds a review,
implementation, or approval role in this project.

## Platform and tooling

VEXOR is built on, and depends at runtime only on:

- **Minecraft** (Mojang / Microsoft) — the game VEXOR modifies. Not
  affiliated with or endorsed by Mojang or Microsoft.
- **NeoForge** — the mod loader and API VEXOR targets (Minecraft 1.21.1,
  Java 21).

Build-time tooling (Gradle / ModDevGradle and the JDK) is used to produce
the jar and is not redistributed as part of VEXOR.

Each of the above remains under its own licence and terms. Nothing in this
repository relicenses them, and VEXOR's All Rights Reserved notice covers
only VEXOR's own code, assets, and documentation.

## Third-party code and assets

**None.** As of M0, VEXOR contains no third-party source code, no shaded or
bundled libraries, no jar-in-jar dependencies, and no third-party textures,
models, sounds, or other assets. Its only runtime dependencies are Minecraft
and NeoForge themselves.

If that ever changes, the addition must be recorded here and in
`PROVENANCE.md` — name, version, licence, and exactly what is included —
in the same commit that introduces it. An unrecorded third-party inclusion
is a defect, not a shortcut.

## Majium

Majium is a separate, private project by the same owner. It is **not** a
component of VEXOR, contributes no code or assets to VEXOR, and is not
credited as a source for VEXOR. It is mentioned here only to state that
separation plainly. See `PROVENANCE.md`.
