# Part 1 — ScalableLux + FlowSched removal: behaviour spec

Date: 2026-12-26. Scope: removal proof only. No lighting rebuild in this part.

## What the part would do if alive (behaviour reference only)

A replacement chunk lighting engine: block/sky light propagation for loaded
sections, scheduled asynchronously on worker threads, hooked into chunk,
level, and light-engine lifecycle via mixins, with a properties config file.
Inputs: block changes, chunk load/unload, sky/block light queries.
Outputs: updated light data consumed by rendering and gameplay light checks.
FlowSched is its task scheduler; RxJava is FlowSched's reactive dependency.

## Why removal preserves behaviour (verified, see REMOVAL-PROOF.md)

- The mixin config that would hook it into the game
  (`majium-light.mixins.json`, listing 14 mixin classes) is **not registered**
  in `neoforge.mods.toml` — it is the only on-disk mixin config not
  registered. Unregistered mixin configs never apply.
- The entrypoint class has **zero callers** anywhere in the tree.
- **Zero imports** of the two packages from any code outside them.
- FlowSched is referenced only from inside the lighting package (5 imports);
  RxJava is referenced only from inside FlowSched.
- Therefore at runtime none of this code executes: vanilla/NeoForge lighting
  is what the game already uses today. Deleting the files changes no
  gameplay, rendering, or lighting behaviour.

## Two intentional micro-changes (honest exceptions)

1. `neoforge.mods.toml` declares standalone `scalablelux` incompatible.
   Removing that entry (per manifest) means a user could newly install the
   standalone mod alongside. Keeping the entry is also valid; decision for
   the owner. It is metadata, not behaviour of the shipped code.
2. A config-migration pair copies an old properties file to a new name at
   startup. Removing it stops that file copy; the file it produces is read
   only by the dead config class. No gameplay effect.

## Edge cases

- Access-transformer entries widening light-engine fields are standard
  Minecraft terms and at least one is used by other live code; they stay.
- Saved worlds: light data in saves is vanilla-format (the engine never ran),
  so no save migration is needed.
