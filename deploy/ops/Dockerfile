# Small helper image: database copies (pg_dump + rclone to the cloud) and the down-alert watchdog.
FROM postgres:17-alpine
RUN apk add --no-cache rclone curl openssl tzdata
ENV TZ=America/Sao_Paulo
COPY *.sh /ops/
RUN chmod +x /ops/*.sh
ENTRYPOINT []
