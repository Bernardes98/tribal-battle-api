#!/bin/sh
# Checks the game every CHECK_INTERVAL seconds and warns when it goes down and when it comes back.
# Also warns when the disk is almost full and when the last database copy is too old.
# It runs on the same server, so a dead server cannot warn about itself: pair it with an
# outside monitor (UptimeRobot, Better Stack...) pointed at https://SEU-DOMINIO/healthz.
set -u
INTERVAL=${CHECK_INTERVAL:-60}
FAILS=${FAILS_BEFORE_ALERT:-3}
API=${API_HEALTH_URL:-http://api:8080/actuator/health/readiness}
WEB=${WEB_HEALTH_URL:-http://web/healthz}
DIR=${BACKUP_DIR:-/backups}
OPS=$(dirname "$0")
bad=0
down_since=0
last_disk_alert=0
last_backup_alert=0

check() {
  curl -fsS -m 10 -o /dev/null "$API" || { echo "api"; return; }
  curl -fsS -m 10 -o /dev/null "$WEB" || { echo "site"; return; }
  echo ok
}

"$OPS/notify.sh" "Vigia ligado: confere o jogo a cada ${INTERVAL}s." || true
while true; do
  result=$(check)
  now=$(date +%s)
  if [ "$result" = ok ]; then
    if [ "$down_since" -gt 0 ]; then
      minutes=$(( (now - down_since + 59) / 60 ))
      "$OPS/notify.sh" "O jogo VOLTOU ao ar depois de cerca de $minutes min fora." || true
    fi
    bad=0
    down_since=0
  else
    bad=$((bad + 1))
    if [ "$bad" -eq "$FAILS" ]; then
      down_since=$((now - INTERVAL * (FAILS - 1)))
      if [ "$result" = api ]; then
        "$OPS/notify.sh" "O jogo está FORA DO AR: a API não responde (ou perdeu o banco). Veja: docker compose ps; docker compose logs --tail 100 api" || true
      else
        "$OPS/notify.sh" "O site está FORA DO AR (nginx não responde). Veja: docker compose ps; docker compose logs --tail 100 web" || true
      fi
    fi
  fi

  # Disk: once a day while above 90%.
  used=$(df -P "$DIR" 2>/dev/null | awk 'NR==2 {gsub("%","",$5); print $5}')
  if [ -n "$used" ] && [ "$used" -ge "${DISK_ALERT_PERCENT:-90}" ] && [ $((now - last_disk_alert)) -ge 86400 ]; then
    "$OPS/notify.sh" "O disco do servidor está ${used}% cheio. Apague cópias antigas ou aumente o disco." || true
    last_disk_alert=$now
  fi

  # Database copies: once a day while the newest is older than 26 hours.
  if [ -f "$DIR/.last-success" ]; then
    last=$(cat "$DIR/.last-success")
    if [ $((now - last)) -ge $((26 * 3600)) ] && [ $((now - last_backup_alert)) -ge 86400 ]; then
      "$OPS/notify.sh" "A última cópia de segurança do banco tem mais de 26 horas. Veja: docker compose logs backup" || true
      last_backup_alert=$now
    fi
  fi
  sleep "$INTERVAL"
done
