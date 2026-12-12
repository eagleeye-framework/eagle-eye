#!/usr/bin/env bash
set -euo pipefail

: "${GITHUB_SHA:?A verified commit SHA is required}"
env_file="${EAGLE_EYE_ENV_FILE:-/etc/eagle-eye/eagle-eye.env}"
if [[ ! -r "$env_file" ]]; then
  # A socket-mounted runner can access the daemon while lacking host file mounts.
  # Read the host file into a private, short-lived directory; never print it.
  umask 077
  env_dir=$(mktemp -d "${TMPDIR:-/tmp}/eagle-eye-deploy.XXXXXXXX")
  trap 'rm -rf -- "$env_dir"' EXIT
  host_env_file="$env_file"
  env_file="$env_dir/eagle-eye.env"
  reader_image='eclipse-temurin:27.0.1.1_4-jre-resolute'
  if ! docker run --rm --network none --read-only --log-driver none --user 0:0 \
    --mount "type=bind,src=$host_env_file,dst=/run/eagle-eye.env,readonly" \
    --entrypoint /bin/cat "$reader_image" /run/eagle-eye.env > "$env_file"; then
    printf 'Cannot read server env file through Docker: %s. Check that it exists on the Docker host.\n' "$host_env_file" >&2
    exit 1
  fi
fi

# Shell values override Compose interpolation from the shared env file.
export EAGLE_EYE_IMAGE="eagle-eye:$GITHUB_SHA"
compose=(docker compose --env-file "$env_file" --file compose.eagle-eye.yaml --project-name eagle-eye)
"${compose[@]}" config --quiet
docker network inspect backbone > /dev/null
shopt -s nullglob
jars=(target/eagle-eye-*.jar)
if (( ${#jars[@]} != 1 )); then
  printf 'Expected exactly one verified target/eagle-eye-*.jar artifact.\n' >&2
  exit 1
fi
build_dir=$(mktemp -d "${TMPDIR:-/tmp}/eagle-eye-image.XXXXXXXX")
trap 'rm -rf -- "$build_dir" "${env_dir:-}"' EXIT
cp -- "${jars[0]}" "$build_dir/eagle-eye.jar"
docker build --file .github/docker/Dockerfile.runtime --tag "$EAGLE_EYE_IMAGE" "$build_dir"
"${compose[@]}" up --detach --no-build --pull never --no-deps \
  --wait --wait-timeout 60 eagle-eye
