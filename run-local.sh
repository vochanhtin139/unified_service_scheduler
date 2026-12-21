#!/bin/sh
set -eu

docker_cli="${DOCKER_CLI:-}"
if [ -z "$docker_cli" ]; then
  docker_cli="$(command -v docker || true)"
fi
if [ -z "$docker_cli" ] && [ -x /Applications/Docker.app/Contents/Resources/bin/docker ]; then
  docker_cli="/Applications/Docker.app/Contents/Resources/bin/docker"
fi
if [ -z "$docker_cli" ]; then
  printf '%s\n' "Docker CLI not found. Install/start Docker Desktop or set DOCKER_CLI." >&2
  exit 127
fi
case "$docker_cli" in
  */*)
    PATH="$(dirname "$docker_cli"):$PATH"
    export PATH
    ;;
esac

if [ "$#" -eq 0 ]; then
  set -- up --build --wait
fi

exec "$docker_cli" compose "$@"
