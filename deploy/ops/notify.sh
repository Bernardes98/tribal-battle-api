#!/bin/sh
# Sends one alert line to Telegram and/or a chat webhook (Discord, Slack, Google Chat...).
#   notify.sh "texto"
# Needs TELEGRAM_BOT_TOKEN + TELEGRAM_CHAT_ID, or ALERT_WEBHOOK_URL. With neither, only logs.
text="[${ALERT_NAME:-Tribal Battle}] $1"
echo "$(date '+%F %T') ALERTA: $1"
sent=0
if [ -n "$TELEGRAM_BOT_TOKEN" ] && [ -n "$TELEGRAM_CHAT_ID" ]; then
  if curl -fsS -m 15 "https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendMessage" \
      --data-urlencode "chat_id=${TELEGRAM_CHAT_ID}" --data-urlencode "text=${text}" >/dev/null; then
    sent=1
  else
    echo "Telegram não respondeu" >&2
  fi
fi
if [ -n "$ALERT_WEBHOOK_URL" ]; then
  # "content" is what Discord reads, "text" what Slack and Google Chat read.
  body=$(printf '%s' "$text" | sed 's/\\/\\\\/g; s/"/\\"/g')
  if curl -fsS -m 15 -H 'Content-Type: application/json' -d "{\"content\":\"${body}\",\"text\":\"${body}\"}" "$ALERT_WEBHOOK_URL" >/dev/null; then
    sent=1
  else
    echo "O webhook de alerta não respondeu" >&2
  fi
fi
[ "$sent" = 1 ] || [ -z "$TELEGRAM_BOT_TOKEN$ALERT_WEBHOOK_URL" ]
