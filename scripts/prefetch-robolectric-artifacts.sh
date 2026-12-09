#!/usr/bin/env bash
set -euo pipefail

# Reliable Robolectric Runtime Artifact Prefetch & Integrity Verifier
# For UTV Android (Robolectric 4.16.1 • Test SDKs: API 34 and API 36)
# Canonical Maven Central repository: https://repo.maven.apache.org/maven2

MAVEN_REPO_URL="${ROBOLECTRIC_REPO_URL:-https://repo.maven.apache.org/maven2}"
M2_ROOT="${HOME}/.m2/repository/org/robolectric/android-all-instrumented"

# Exact android-all-instrumented versions required by Robolectric 4.16.1 for @Config(sdk = [34]) and @Config(sdk = [36])
declare -A ARTIFACT_SHA512=(
  ["14-robolectric-10818077-i7.jar"]="7cdc0b1306e7865f1acd25a363073149654caee5b8e278c5ae37ff4724185724eff39f0b0111800b521e640bb28698d9d2e655134a801569a0f07470e7b5f455"
  ["14-robolectric-10818077-i7.pom"]="fb97a3028bb1eb4c4b3d1ab9c23c8b6b245842139f76194afc16afe002a212c2f93baff400a83cb6f35e525d0753e5b13aeda172fbdf0f628b25d21aa4a065d6"
  ["16-robolectric-13921718-i7.jar"]="0576318b89abb0a1c9a760a61bb68ccd2d509b33164b8265d6b1fb587a4b7629e1e805b6c7f8fbefab94fc03c8db8100b1d4856a32728803c242d2677aa7ec76"
  ["16-robolectric-13921718-i7.pom"]="1638998c677480fb21c074cc66ce286123f581b6c6a9c7b82fdc13f2b1f3ae806bcadb790c8fb73c2606e63bcef71ef9e26c75e874bf94a02caf028a098333d6"
)

VERSIONS=(
  "14-robolectric-10818077-i7"
  "16-robolectric-13921718-i7"
)

verify_sha512() {
  local file_path="$1"
  local expected_hash="$2"
  if [ ! -s "$file_path" ]; then
    return 1
  fi
  local actual_hash
  actual_hash="$(sha512sum "$file_path" | awk '{print $1}')"
  [ "$actual_hash" = "$expected_hash" ]
}

download_with_retry() {
  local url="$1"
  local dest="$2"
  local expected_sha="$3"
  local tmp_file="${dest}.tmp.$$"

  rm -f "$tmp_file"
  echo "Downloading: $url"
  if ! curl --fail --location --silent --show-error \
    --retry 5 --retry-delay 3 --retry-all-errors \
    --connect-timeout 20 --max-time 600 \
    --output "$tmp_file" "$url"; then
    rm -f "$tmp_file"
    echo "ERROR: Failed to download $url from Maven Central." >&2
    return 1
  fi

  if [ -n "$expected_sha" ]; then
    if ! verify_sha512 "$tmp_file" "$expected_sha"; then
      rm -f "$tmp_file"
      echo "ERROR: SHA-512 checksum mismatch for downloaded artifact $url" >&2
      return 1
    fi
  fi

  mv -f "$tmp_file" "$dest"
}

echo "=== Verifying Robolectric 4.16.1 Runtime Artifacts in ${M2_ROOT} ==="
mkdir -p "$M2_ROOT"

for version in "${VERSIONS[@]}"; do
  version_dir="${M2_ROOT}/${version}"
  mkdir -p "$version_dir"
  # Remove any leftover partial temp files from interrupted runs
  rm -f "${version_dir}"/*.tmp.* "${version_dir}"/*.part

  for ext in "pom" "jar"; do
    artifact_file="android-all-instrumented-${version}.${ext}"
    sha_file="${artifact_file}.sha512"
    target_path="${version_dir}/${artifact_file}"
    sha_path="${version_dir}/${sha_file}"
    expected_sha="${ARTIFACT_SHA512["${version}.${ext}"]}"
    remote_url="${MAVEN_REPO_URL}/org/robolectric/android-all-instrumented/${version}/${artifact_file}"

    if verify_sha512 "$target_path" "$expected_sha"; then
      size_bytes="$(stat -c "%s" "$target_path" 2>/dev/null || wc -c < "$target_path")"
      echo "[CACHE HIT] ${artifact_file} (${size_bytes} bytes, SHA-512 verified)"
    else
      echo "[CACHE MISS / INVALID] Fetching ${artifact_file} from ${MAVEN_REPO_URL}..."
      rm -f "$target_path"
      download_with_retry "$remote_url" "$target_path" "$expected_sha"
      size_bytes="$(stat -c "%s" "$target_path" 2>/dev/null || wc -c < "$target_path")"
      echo "[DOWNLOADED & VERIFIED] ${artifact_file} (${size_bytes} bytes)"
    fi

    # Ensure matching .sha512 file exists for Robolectric's MavenArtifactFetcher
    printf '%s' "$expected_sha" > "$sha_path"
  done
done

FLAT_JARS_DIR="${HOME}/.m2/repository/org/robolectric/flat-jars"
mkdir -p "$FLAT_JARS_DIR"
for version in "${VERSIONS[@]}"; do
  jar_file="android-all-instrumented-${version}.jar"
  ln -sf "${M2_ROOT}/${version}/${jar_file}" "${FLAT_JARS_DIR}/${jar_file}"
done

echo "=== All required Robolectric runtime artifacts (SDK 34 & SDK 36) are verified and ready ==="
