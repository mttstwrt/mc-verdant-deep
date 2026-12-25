# Changelog

## Unreleased

- Runs on Minecraft 26.4 (NeoForge and Fabric) as well as 1.21.1. There is no gas on 26.4: the Volumetrics library, which 1.21.1 still needs, has no renderer for it (VRD-019).
- Removed the flat-topped bamboo mushrooms (`giant_pad`) from jungle and mangrove discs (VRD-064).
- Renamed from Overgrown Abyss to Verdant Deep (mod id `verdant_deep`); worlds made with the old id lose the mod's content; `config/overgrown_abyss.json` is copied to `config/verdant_deep.json` once.
