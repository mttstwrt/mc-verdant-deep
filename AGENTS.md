# Verdant Deep

Follow the kit's `../../AGENTS.md`. Read `../../mc-kit-planning/projects/verdant-deep/backlog.md` for goals, owner decisions and the seed-11 generation check. Check pinned versions in `gradle.properties`.

## World generation

- Derive randomness from the world seed, coordinates and project salt. Keep shared data immutable or safely concurrent. Use worldgen-safe accessors and avoid global mutable caches.
- Patch terrain at runtime. Leave vanilla terrain files intact. Use vanilla blocks and target new chunks. Preserve server-only use where supported.
- Keep codecs beside their data records. Expose tuning through the existing live operator settings. Avoid tests that freeze artistic settings.

## Minecraft integration

Use official mappings and verify unstable internals against the pinned sources. Isolate version differences. Keep shared logic and shared mixins in common, free of loader imports. Register through the platform layer and access objects after registration. Keep loader hooks, conditional loading and loader-specific data in the loader modules.

Pin versions and document why each library is needed beside its version. Shared libraries must support both loaders. Keep other content, terrain and biome mods optional. Follow the kit approval rules for new dependencies.
