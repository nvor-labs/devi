#!/bin/sh
# Validates docker-compose.yml, with a dummy value for every variable it reads, and checks that what the server serves
# without a token stays on the host: Caddy may only proxy to port 8080, and no other port is published beyond the loopback.
set -eu
cd "$(dirname "$0")/.."

for name in $(grep -o '\${[A-Za-z_][A-Za-z0-9_]*' docker-compose.yml | cut -c3- | sort -u); do
    export "$name=dummy"
done

config=$(docker compose --env-file /dev/null --file docker-compose.yml config --format json)

# Prints an error unless the jq filter $1 is true of the file.
check() {
    printf '%s' "$config" | jq --exit-status "$1" >/dev/null || { echo "docker-compose.yml: $2" >&2; exit 1; }
}

check '[.services[].labels // {} | to_entries[] | select(.key | startswith("caddy"))]
    | any(.key | contains("reverse_proxy"))
    and all(.[]; (.key | contains("reverse_proxy") | not) or .value == "{{upstreams 8080}}")
    and all(.[]; .value | contains("8081") | not)' \
    'Caddy may only proxy to port 8080, as 8081 takes notifications without a token'

# 172.17.0.1 is the host's address on Docker's own network, for Traefik.
check '[.services[].ports // [] | .[]]
    | all(.host_ip == "127.0.0.1" or (.host_ip == "172.17.0.1" and .target == 8080))' \
    'ports may only be published on 127.0.0.1, and 8080 on 172.17.0.1, as 8081 takes notifications without a token'
