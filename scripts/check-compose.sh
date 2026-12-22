#!/bin/sh
# Validates docker-compose.yml, with a dummy value for every variable it reads.
set -eu
cd "$(dirname "$0")/.."

for name in $(grep -o '\${[A-Za-z_][A-Za-z0-9_]*' docker-compose.yml | cut -c3- | sort -u); do
    export "$name=dummy"
done

exec docker compose --env-file /dev/null --file docker-compose.yml config --quiet
