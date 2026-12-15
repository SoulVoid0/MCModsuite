# Terra Vasta

## Target version (principal, 2026-12-15)

Build, test and release Terra Vasta for **Minecraft 1.21.1 only** from now on. Do not build, fix or port the other
targets (1.18.2 to 26.3) unless the principal asks for a specific one.

- Build just 1.21.1: `./gradlew -Dtv.only=1.21.1-neoforge,1.21.1-fabric,1.21.1-forge assemble` from `1.1.0/source`.
- Gradle needs Java 25 as JAVA_HOME (`A:/Claude Workplace/jdk25/extracted/jdk-25.0.5.1+2`) and the Java 21 toolchain
  passed explicitly: `-Porg.gradle.java.installations.paths=A:/Minecraft Data/PrismLauncher/java/java-runtime-delta`
  with `-Porg.gradle.java.installations.auto-detect=false` (the Program Files JDK 21 is broken).
- Release jars go in the repo root at `1.21.1/<loader>/terra-vasta/<version>/`, committed with `git add -f`.
- Push to GitHub without asking (principal, 2026-12-15): once a 1.21.1 build passes, commit, push the feature branch
  and merge it into `main`, then push. Say in the commit whether it was tested in game.
- Everything Minecraft lives on A: (principal, 2026-12-15). Gradle home is `A:/Minecraft Data/gradle-home`
  (GRADLE_USER_HOME, plus a junction at `~/.gradle`); never put caches, test runs or downloads on C:.
