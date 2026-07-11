# Development

## Requirements

- Java `16` or newer for building this release.
- Maven wrapper from the repository, or system Maven if the wrapper is unavailable.
- Target server compatibility: Paper/Purpur `1.16.5-26.2`.
- Release bytecode: Java `16` / class major `60`.

## Build

```bat
.\mvnw.cmd clean package
```

Equivalent system Maven command:

```bat
mvn clean package
```

The release JAR is created at:

```text
target\MalinaCollector-26.4.11-paper-1.16.5-26.2.jar
```

## Repository hygiene

Commit source and project files:

- `src/`
- `.mvn/`
- `mvnw`
- `mvnw.cmd`
- `pom.xml`
- `README.md`
- `CHANGELOG.md`
- `DEVELOPMENT.md`
- `LICENSE`
- `.gitignore`

Do not commit generated or local runtime files:

- `target/`
- `runtime-test/`
- `.idea/`
- `.gradle/`
- logs
- `server.jar`
- `world/`, `world_nether/`, `world_the_end/`
- `plugins/MalinaCollector/zones/`
- `plugins/MalinaCollector/progress/`
- `collector.db`

## JAR checks

After building, verify the release artifact:

```bat
jar tf target\MalinaCollector-26.4.11-paper-1.16.5-26.2.jar
```

The JAR must contain:

- `plugin.yml`
- `config.yml`
- `messages.yml`
- `config_default_zones.yml`
- `META-INF/MANIFEST.MF`
- plugin `.class` files

The JAR must not contain:

- `src/`
- `.java`
- `.git`
- `.idea`
- `.gradle`
- `target`
- `runtime-test`
- logs
- server worlds
- `zones/`
- `progress/`
- `collector.db`
- player test data

Check the manifest:

```bat
jar xf target\MalinaCollector-26.4.11-paper-1.16.5-26.2.jar META-INF/MANIFEST.MF
type META-INF\MANIFEST.MF
```

Required manifest entries:

- `Implementation-Title: MalinaCollector`
- `Implementation-Version: 26.4.11`
- `Implementation-Vendor: MEvgeniy`
- `Built-From-Revision: local` or a real git commit hash

Check bytecode with `javap`:

```bat
javap -verbose -classpath target\MalinaCollector-26.4.11-paper-1.16.5-26.2.jar me.giopi.malinacollector.MalinaCollectorPlugin
```

Expected result:

```text
major version: 60
```

## Manual server checks

Minimum smoke test:

- Start Paper/Purpur `1.16.5` with Java 16.
- Confirm startup logs show plugin version, server version, Java version, compatibility mode, PlaceholderAPI status, ProtocolLib status and successful enable.
- Confirm configs are created in `plugins/MalinaCollector`.
- Check `/mc`, `/mc list`, `/mc create global test`, `/mc save`, `/mc info test`, `/mc hologram test on`, `/mc hologram test off`, `/mc reload`.
- Restart the server and confirm zones/progress load without errors.
- Confirm the console has no `ERROR`, `SEVERE` or unexpected `Exception`.

Recommended extra checks:

- One middle server version, for example Paper/Purpur `1.18.2` or `1.20.4`.
- Latest target branch `26.2`.
- PlaceholderAPI installed and absent.
- Bad material, bad zone YAML and bad progress YAML should log warnings and not crash the plugin.
