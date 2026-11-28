#!/usr/bin/env bash
# JVM harness: compiles the PURE-JVM subset of the real sources with kotlinc and runs the real tests
# with the real JUnit 4 runner. This is a FALLBACK for environments where Gradle/Android cannot be used.
# It is NOT a substitute for `./gradlew test`. Android-dependent code is excluded (see docs/TESTING.md).
#
# Usage: KOTLINC_HOME=/path/to/kotlinc JUNIT_JAR=... HAMCREST_JAR=... COROUTINES_JAR=... tools/jvm-harness/run.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KC="${KOTLINC_HOME:-/tmp/kotlinc/package}"
JUNIT="${JUNIT_JAR:-/opt/gradle-8.14.3/lib/junit-4.13.2.jar}"
HAM="${HAMCREST_JAR:-/opt/gradle-8.14.3/lib/hamcrest-core-1.3.jar}"
COR="${COROUTINES_JAR:-$KC/lib/kotlinx-coroutines-core-jvm.jar}"
OUT="${OUT_DIR:-$ROOT/build/jvm-harness}"
rm -rf "$OUT" && mkdir -p "$OUT/stubs" "$OUT/classes" "$OUT/reports"

javac -d "$OUT/stubs" $(find "$ROOT/tools/jvm-harness/stubs" -name '*.java')

C=$ROOT/core
FS=$C/filesystem/src/main/kotlin/com/patronhubdevs/filemanager/core/filesystem
SEC=$C/security/src/main/kotlin/com/patronhubdevs/filemanager/core/security
MAIN=(
  $C/common/src/main/kotlin/com/patronhubdevs/filemanager/core/common/*.kt
  $FS/Models.kt $FS/SafTreeIds.kt $FS/fullaccess/StoragePolicy.kt $FS/MimeCategories.kt $FS/StorageBackend.kt $FS/LocalBackend.kt $FS/DirectoryRepository.kt
  $ROOT/feature/home/src/main/kotlin/com/patronhubdevs/filemanager/feature/home/HowToHintPolicy.kt $ROOT/feature/settings/src/main/kotlin/com/patronhubdevs/filemanager/feature/settings/HowToContent.kt $FS/ops/OperationModels.kt $FS/ops/SingleFlight.kt $FS/StaleFiles.kt $FS/SearchRefinement.kt $FS/ops/FileOperations.kt $FS/archive/*.kt
  $ROOT/feature/browser/src/main/kotlin/com/patronhubdevs/filemanager/feature/browser/SelectionModel.kt
  $ROOT/feature/browser/src/main/kotlin/com/patronhubdevs/filemanager/feature/browser/install/InstallStatus.kt
  $ROOT/feature/settings/src/main/kotlin/com/patronhubdevs/filemanager/feature/settings/AboutModels.kt
  $ROOT/feature/settings/src/main/kotlin/com/patronhubdevs/filemanager/feature/settings/ReleaseNotesCatalog.kt
  $SEC/CredentialCipher.kt $SEC/CredentialStore.kt $SEC/PinManager.kt $SEC/LockPolicy.kt $SEC/RecoveryCodeManager.kt $SEC/PinReset.kt $SEC/AppLockState.kt $SEC/AtomicFiles.kt $SEC/PrivateVault.kt
)
TESTS=(
  $C/common/src/test/kotlin/com/patronhubdevs/filemanager/core/common/*.kt
  $C/filesystem/src/test/kotlin/com/patronhubdevs/filemanager/core/filesystem/*.kt
  $C/security/src/test/kotlin/com/patronhubdevs/filemanager/core/security/*.kt
  $ROOT/feature/browser/src/test/kotlin/com/patronhubdevs/filemanager/feature/browser/SelectionModelTest.kt
  $ROOT/feature/browser/src/test/kotlin/com/patronhubdevs/filemanager/feature/browser/InstallStatusTest.kt
  $ROOT/feature/settings/src/test/kotlin/com/patronhubdevs/filemanager/feature/settings/AboutModelsTest.kt
  $ROOT/feature/settings/src/test/kotlin/com/patronhubdevs/filemanager/feature/settings/HowToContentTest.kt
  $ROOT/feature/home/src/test/kotlin/com/patronhubdevs/filemanager/feature/home/HowToHintPolicyTest.kt
)
CP="$OUT/stubs:$JUNIT:$HAM:$COR"
"$KC/bin/kotlinc-jvm" -nowarn -jvm-target 17 -cp "$CP" -d "$OUT/classes" "${MAIN[@]}" "${TESTS[@]}" 2>&1 | tee "$OUT/reports/compile.log"

CLASSES=$(cd "$OUT/classes" && find . -name '*Test.class' | sed 's|^\./||; s|\.class$||; s|/|.|g' | grep -v '\$' | sort | tr '\n' ' ')
echo "Running: $CLASSES"
java -Xmx128m -cp "$OUT/classes:$CP:$KC/lib/kotlin-stdlib.jar" org.junit.runner.JUnitCore $CLASSES 2>&1 | grep -v "Picked up" | tee "$OUT/reports/junit.txt"
