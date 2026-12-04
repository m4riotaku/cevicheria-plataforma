#!/usr/bin/env bash
set -Eeuo pipefail

private=/home/cevicherias/private
repo=/home/cevicherias/repositories/cevicheria-plataforma

if [[ $# -gt 1 || ( $# -eq 1 && "$1" != --force ) ]]; then
    printf 'Uso: deploy.sh [--force]\n' >&2
    exit 2
fi

exec 8>"$private/deploy.lock"
flock -w 300 8
exec >> "$private/deploy.log" 2>&1
printf '\nInicio de despliegue: %s\n' "$(date -Is)"
cd "$repo"
test "$(git branch --show-current)" = development
test -z "$(git status --porcelain --untracked-files=no)"
git pull --ff-only origin development
/bin/bash scripts/deploy-vps.sh 8>&-
