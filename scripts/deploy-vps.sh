#!/usr/bin/env bash
set -euo pipefail

repo=/home/cevicherias/repositories/cevicheria-plataforma
private=/home/cevicherias/private
jar=/home/cevicherias/public_html/api/cevicheria-api.jar
starter=/home/cevicherias/start.sh
maven=/home/cevicherias/apache-maven-3.10.0/bin/mvn

exec 9>"$private/deploy-runtime.lock"
flock -w 300 9
cd "$repo"
test "$(git branch --show-current)" = development
test -z "$(git status --porcelain --untracked-files=no)"
test -r "$private/application.yaml"
test -x "$starter"

if [ -r "$private/apisperu.env" ]; then
    APISPERU_TOKEN=$(sed -n 's/^APISPERU_TOKEN=//p' "$private/apisperu.env" | head -n 1 | tr -d '\r')
    export APISPERU_TOKEN
fi

"$maven" -B -ntp clean verify
if [ -f "$jar" ]; then
    install -m 600 "$jar" "$private/cevicheria-api.previous.jar"
fi
install -m 600 target/cevicheria-api.jar "$jar.new"
mv -f "$jar.new" "$jar"

ready() {
    for attempt in $(seq 1 45); do
        status=$(curl --silent --output /dev/null --write-out '%{http_code}' --connect-timeout 2 --max-time 3 http://127.0.0.1:2250/api/auth/me || true)
        if [ "$status" = 401 ]; then
            return 0
        fi
        sleep 2
    done
    return 1
}

if "$starter" 9>&- && ready; then
    git rev-parse HEAD > "$private/deployed-backend.commit"
    printf 'Backend iniciado. Verificar login, base de datos y flujo de venta.\n'
else
    printf 'Fallo al iniciar el backend. Revisar /home/cevicherias/api.log.\n' >&2
    if [ -f "$private/cevicheria-api.previous.jar" ]; then
        install -m 600 "$private/cevicheria-api.previous.jar" "$jar.new"
        mv -f "$jar.new" "$jar"
        "$starter" 9>&-
        ready || true
    fi
    exit 1
fi
