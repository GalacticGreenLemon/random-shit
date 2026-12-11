# KineticServer notes

- Bump `<version>` in `pom.xml` with every change (patch for fixes, minor for features),
  add a line to the README changelog, rebuild, and replace the jar in `dist/` (delete the
  old `KineticServer-*.jar` so only the current one is there).
- The resource pack under `src/main/resources/pack/` is generated: edit
  `tools/generate_pack.py` and rerun it rather than editing the JSON.
