#!/usr/bin/env bash
# Gradle avec garde-fou : s'il ne répond plus au bout de GRADLE_TIMEOUT_MIN minutes (20 par défaut),
# on arrête ses démons, on vide les caches Kotlin du projet (souvent abîmés par un arrêt brutal) et on relance une fois.
#   tools/gradle-safe.sh assembleGithubRelease …   (mêmes arguments que gradlew)
cd "$(dirname "$0")/.."
MIN=${GRADLE_TIMEOUT_MIN:-20}
for try in 1 2; do
  timeout $((MIN * 60)) ./gradlew.bat "$@"
  code=$?
  [ $code -ne 124 ] && exit $code          # fini (réussi, ou vraie erreur de compilation : pas de relance)
  echo "⚠️ Gradle bloqué depuis $MIN min : arrêt des démons, caches Kotlin vidés, relance ($try/2)…" >&2
  ./gradlew.bat --stop >/dev/null 2>&1
  rm -rf app/build/kotlin wear/build/kotlin
done
echo "❌ Gradle toujours bloqué après 2 essais." >&2
exit 124
