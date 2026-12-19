#!/bin/sh
# Copies the database every day at BACKUP_TIME (default 04:00, Brasília time).
#   backup.sh          keeps running and copies once a day
#   backup.sh agora    one copy now, then exits
# Copies stay in /backups for BACKUP_KEEP_DAYS days; with BACKUP_REMOTE they also go to the
# cloud (any rclone remote, e.g. an S3 bucket) and stay there BACKUP_REMOTE_KEEP_DAYS days.
# With BACKUP_PASSPHRASE the copies are encrypted (AES-256) before they leave the server.
set -u
DIR=${BACKUP_DIR:-/backups}
KEEP=${BACKUP_KEEP_DAYS:-7}
REMOTE_KEEP=${BACKUP_REMOTE_KEEP_DAYS:-30}
AT=${BACKUP_TIME:-04:00}
OPS=$(dirname "$0")
mkdir -p "$DIR"

once() {
  stamp=$(date +%Y-%m-%d_%H%M)
  file="$DIR/tribal-battle-$stamp.dump"
  echo "$(date '+%F %T') copiando o banco para $file"
  if ! PGPASSWORD="$PGPASSWORD" pg_dump -h "${PGHOST:-postgres}" -U "${PGUSER:-tribal_battle}" -d "${PGDATABASE:-tribal_battle}" -Fc -f "$file.part"; then
    rm -f "$file.part"
    "$OPS/notify.sh" "A cópia de segurança do banco FALHOU (pg_dump). Veja: docker compose logs backup"
    return 1
  fi
  # A copy that cannot be read is no copy.
  if ! pg_restore --list "$file.part" >/dev/null 2>&1; then
    rm -f "$file.part"
    "$OPS/notify.sh" "A cópia de segurança saiu corrompida e foi descartada. Veja: docker compose logs backup"
    return 1
  fi
  mv "$file.part" "$file"
  if [ -n "${BACKUP_PASSPHRASE:-}" ]; then
    openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt -pass env:BACKUP_PASSPHRASE -in "$file" -out "$file.enc" && rm -f "$file" && file="$file.enc"
  fi
  size=$(du -h "$file" | cut -f1)
  find "$DIR" -name 'tribal-battle-*.dump*' -type f -mtime +"$KEEP" -delete
  if [ -n "${BACKUP_REMOTE:-}" ]; then
    if ! rclone copy --retries 5 "$file" "$BACKUP_REMOTE"; then
      "$OPS/notify.sh" "A cópia do banco foi feita ($size), mas NÃO subiu para a nuvem ($BACKUP_REMOTE)."
      return 1
    fi
    rclone delete --min-age "${REMOTE_KEEP}d" --include 'tribal-battle-*.dump*' "$BACKUP_REMOTE" || true
    where="no servidor e na nuvem"
  else
    where="só no servidor (configure BACKUP_REMOTE para mandar para a nuvem)"
  fi
  date +%s > "$DIR/.last-success"
  echo "$(date '+%F %T') cópia pronta: $(basename "$file") ($size), $where"
  if [ "${BACKUP_NOTIFY_SUCCESS:-false}" = true ]; then
    "$OPS/notify.sh" "Cópia de segurança feita: $(basename "$file") ($size), $where."
  fi
}

if [ "${1:-}" = agora ]; then
  once
  exit $?
fi

echo "Cópias de segurança todo dia às $AT ($(date +%Z)). Guardando $KEEP dias no servidor."
while true; do
  now=$(date +%s)
  next=$(date -d "$(date +%F) $AT" +%s 2>/dev/null || date -D '%Y-%m-%d %H:%M' -d "$(date +%F) $AT" +%s)
  [ "$next" -le "$now" ] && next=$((next + 86400))
  sleep $((next - now))
  once || true
done
