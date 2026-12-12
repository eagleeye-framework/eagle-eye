#!/usr/bin/env bash
set -euo pipefail
# Never trace registration secrets, even when invoked with bash -x.
set +x

if [[ "${1:-}" == --help ]]; then
  cat <<'HELP'
Usage: bash setup-runner.sh
Run interactively on the Linux Docker host. The host Bash prompt reads a
short-lived token from Organization Settings > Actions > Runners > New runner.
Optional environment variables:
  EAGLE_EYE_RUNNER_NAME    Container/runner name (default: eagle-eye-runner)
  EAGLE_EYE_RUNNER_URL     Organization URL (default: https://github.com/eagleeye-framework)
  EAGLE_EYE_RUNNER_GROUP   Organization runner group (default: Default)
  EAGLE_EYE_RUNNER_WORK    Absolute shared workspace (default: /opt/eagle-eye-runner/_work)
The runner controls the host Docker daemon. Use trusted repository workflows.
HELP
  exit 0
fi
if (( $# != 0 )); then
  printf 'Unknown argument; use --help.\n' >&2
  exit 1
fi

runner_name="${EAGLE_EYE_RUNNER_NAME:-eagle-eye-runner}"
registration_url="${EAGLE_EYE_RUNNER_URL:-${EAGLE_EYE_RUNNER_REPO:-https://github.com/eagleeye-framework}}"
runner_group="${EAGLE_EYE_RUNNER_GROUP:-Default}"
work_dir="${EAGLE_EYE_RUNNER_WORK:-/opt/eagle-eye-runner/_work}"
docker_socket="${EAGLE_EYE_RUNNER_DOCKER_SOCKET:-/var/run/docker.sock}"
state_volume="${runner_name}-state"
image="eagle-eye-actions-runner:2.339.0"

[[ "$(uname -s)" == Linux ]] || { printf 'A Linux Docker host is required.\n' >&2; exit 1; }
[[ "$work_dir" == /* && "$work_dir" != *[[:space:],]* ]] || {
  printf 'Workspace must be an absolute path without whitespace or commas.\n' >&2; exit 1;
}
[[ "$(stat -c '%F' "$docker_socket")" == socket ]] || { printf 'Local Docker socket /var/run/docker.sock is required.\n' >&2; exit 1; }
export DOCKER_HOST="unix://$docker_socket"
unset DOCKER_CONTEXT
[[ "$(docker info --format '{{.OSType}}')" == linux ]] || { printf 'A Linux Docker daemon is required.\n' >&2; exit 1; }

# Retain the legacy label name for existing runners; its value is the registration URL.
if docker container inspect "$runner_name" > /dev/null 2>&1; then
  registered_url=$(docker inspect --format '{{ index .Config.Labels "com.osint.runner.repository" }}' "$runner_name")
  [[ "$registered_url" == "$registration_url" ]] || {
    printf 'Container name is already in use by another registration scope; choose EAGLE_EYE_RUNNER_NAME.\n' >&2; exit 1;
  }
  docker start "$runner_name"
  printf 'Existing runner started. Inspect with: docker logs -f %s\n' "$runner_name"
  exit 0
fi

build_dir=$(mktemp -d "${TMPDIR:-/tmp}/eagle-eye-runner-build.XXXXXXXX")
trap 'rm -rf -- "$build_dir"' EXIT
cat > "$build_dir/Dockerfile" <<'DOCKERFILE'
FROM ghcr.io/actions/actions-runner:2.339.0
USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 gh libatomic1 \
    && rm -rf /var/lib/apt/lists/*
USER runner
WORKDIR /home/runner
DOCKERFILE
docker build --tag "$image" "$build_dir"
runner_uid=$(docker run --rm --entrypoint id "$image" -u)
runner_gid=$(docker run --rm --entrypoint id "$image" -g)
if (( EUID == 0 )); then
  install -d -o "$runner_uid" -g "$runner_gid" "$work_dir"
else
  sudo install -d -o "$runner_uid" -g "$runner_gid" "$work_dir"
fi
docker volume create "$state_volume" > /dev/null
mounts=(--mount "type=volume,src=$state_volume,dst=/home/runner"
        --mount "type=bind,src=$work_dir,dst=$work_dir")

if docker run --rm "${mounts[@]}" --entrypoint test "$image" -f /home/runner/.runner; then
  docker run --rm "${mounts[@]}" --entrypoint python3 "$image" -c \
    'import json,sys; data=json.load(open("/home/runner/.runner")); sys.exit(0 if data.get("gitHubUrl", "").rstrip("/") == sys.argv[1].rstrip("/") else "Runner state belongs to another organization/repository; choose a different runner name.")' "$registration_url"
else
  printf 'Paste the short-lived GitHub registration token and press Enter.\n'
  if ! IFS= read -r -s -p 'Registration token (hidden): ' runner_token; then
    printf '\nNo complete token line received; registration was not attempted.\n' >&2
    exit 1
  fi
  printf '\n' >&2
  runner_token="${runner_token%$'\r'}"
  if [[ -z "$runner_token" || "$runner_token" == *[[:space:]]* ]]; then
    printf 'Enter only the token, without spaces or the config.sh command.\n' >&2
    exit 1
  fi
  printf 'Read %s characters; registering runner.\n' "${#runner_token}"
  printf '%s\n' "$runner_token" | docker run --rm -i "${mounts[@]}" \
    --entrypoint bash "$image" -c \
    'set -euo pipefail; IFS= read -r ACTIONS_RUNNER_INPUT_TOKEN; export ACTIONS_RUNNER_INPUT_TOKEN; exec "$@"' \
    -- ./config.sh --unattended \
    --url "$registration_url" --name "$runner_name" --labels eagle-eye --runnergroup "$runner_group" --work "$work_dir"
  unset runner_token
fi

docker run --detach --name "$runner_name" --restart unless-stopped --init \
  --network host --group-add "$(stat -c '%g' "$docker_socket")" \
  --label "com.osint.runner.repository=$registration_url" \
  --mount "type=bind,src=$docker_socket,dst=/var/run/docker.sock" \
  "${mounts[@]}" "$image" ./run.sh
printf 'Runner container started. Inspect with: docker logs -f %s\n' "$runner_name"
printf 'GitHub Settings > Actions > Runners should show it as Idle once connected.\n'
