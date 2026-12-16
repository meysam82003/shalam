#!/usr/bin/env bash
# Uses the exact previous GameStore source with unchanged game models and score engines.
# Run after :app:testBazaarReleaseUnitTest with JDK 21, SDK 35 and the Gradle dependency cache.
set -eu
cd "$(dirname "$0")/.."
base=1a6992db6aba81555627411975c02fcffd522d9c
k=app/src/main/java/com/meysam/divanemtiaz
git diff --exit-code "$base" -- "$k"/{GameModels,GameEngines,RulePresets}.kt
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git show "$base:$k/GameStore.kt" > "$tmp/GameStore.kt"
cache=${DIVAN_TEST_DEPS:-${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1}
deps=$(find "$cache" -name '*.jar' | grep -E '/(kotlin-(compiler-embeddable|stdlib|script-runtime|daemon-embeddable)/2.1.20|kotlin-stdlib/2.1.[0-9]+|kotlin-reflect/1.6.10|trove4j|annotations|kotlinx-coroutines-core-jvm|json/20240303)/' | paste -sd :)
jar=$(find app/build/intermediates/compile_app_classes_jar/bazaarRelease -name classes.jar | head -1)
cp="$deps:$jar:$ANDROID_HOME/platforms/android-35/android.jar"
compile() {
    java -Xmx800m -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$jar" "$@"
}
compile -d "$tmp/old.jar" "$tmp/GameStore.kt"
compile -d "$tmp/probe.jar" tools/SaveUpgrade5621.kt
probe=com.meysam.divanemtiaz.SaveUpgrade5621Kt
java -cp "$tmp/old.jar:$tmp/probe.jar:$cp" "$probe" write "$tmp/seed.json"
java -cp "$tmp/probe.jar:$cp" "$probe" read "$tmp/seed.json"
