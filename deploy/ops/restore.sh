#!/bin/sh
# Puts a copy back into the database. ERASES the current data.
#   restore.sh tribal-battle-2026-12-19_0400.dump[.enc]   (a file in /backups)
#   restore.sh nuvem                                      (lists the copies in the cloud)
#   restore.sh nuvem tribal-battle-2026-12-19_0400.dump   (fetches it from the cloud first)
set -eu
DIR=${BACKUP_DIR:-/backups}
if [ "${1:-}" = nuvem ]; then
  [ -n "${BACKUP_REMOTE:-}" ] || { echo "BACKUP_REMOTE não está configurado."; exit 1; }
  if [ -z "${2:-}" ]; then
    rclone lsl "$BACKUP_REMOTE" --include 'tribal-battle-*'
    exit 0
  fi
  rclone copy "$BACKUP_REMOTE/$2" "$DIR"
  set -- "$2"
fi
file="$DIR/${1:?Diga qual arquivo restaurar (ls /backups)}"
[ -f "$file" ] || { echo "Arquivo não encontrado: $file"; exit 1; }
case "$file" in
  *.enc)
    plain="${file%.enc}"
    openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:BACKUP_PASSPHRASE -in "$file" -out "$plain"
    file="$plain"
    ;;
esac
pg_restore --list "$file" >/dev/null
echo "Restaurando $(basename "$file")..."
PGPASSWORD="$PGPASSWORD" pg_restore -h "${PGHOST:-postgres}" -U "${PGUSER:-tribal_battle}" -d "${PGDATABASE:-tribal_battle}" --clean --if-exists --no-owner "$file"
echo "Pronto. Agora rode: docker compose start api"
