# Changelog

## 26.4.11

Compatibility release for Paper/Purpur `1.16.5-26.2`.

- Switched release bytecode to Java 16 / class major 60.
- Kept `plugin.yml` API baseline at `api-version: '1.16'`.
- Kept existing commands, permissions, config files and YAML data formats.
- Uses ArmorStand holograms for Minecraft 1.16.5 compatibility instead of Display Entity API.
- PlaceholderAPI remains optional.
- ProtocolLib remains an optional soft dependency for old environments, but is not required by the current backend.
- Startup logs now report plugin version, server version, Java version, compatibility mode and optional dependency status.
- Release JAR is checked to avoid source files, build folders, logs, runtime-test files, zones/progress data and other temporary files.
