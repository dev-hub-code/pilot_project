#!/usr/bin/env bash
# Hourly archive of the containers' logs, run on the server by cron (backup-db.cron) and by deploy.sh just before it
# replaces the containers (Docker deletes a container's logs with it). Docker itself keeps only the last 100 MB per
# service; India's DPDP Rules, 2025 (rule 6) require a year. Uploads what each service logged since the last run to
# logs/ in the backups bucket (storage.tf sets how long they are kept), with the add-only key in backup.env.
# Read one: aws s3 cp s3://<bucket>/logs/backend/<file>.log.gz - | gunzip
set -euo pipefail
cd /opt/sealease

# One run at a time: the hourly one and a deploy's may meet.
exec 9> .archive-logs.lock
flock -w 300 9

bucket=$(grep -E '^BACKUP_BUCKET=' backup.env | head -1 | cut -d= -f2-)
state=.archive-logs.since
until=$(date -u +%FT%TZ)
range=(--until "$until")
[[ -s $state ]] && range+=(--since "$(cat "$state")")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

for service in $(docker compose config --services); do
  file="$work/$service/$(date -u -d "$until" +%Y%m%d-%H%M%S).log"
  mkdir "$work/$service"
  docker compose logs --no-color --no-log-prefix --timestamps "${range[@]}" "$service" > "$file"
  if [[ -s $file ]]; then gzip "$file"; else rm -r "${work:?}/$service"; fi
done

if [[ -n $(ls -A "$work") ]]; then
  docker run --rm --env-file backup.env -v "$work:/out:ro" amazon/aws-cli:2.31.0 \
    s3 cp /out "s3://$bucket/logs/" --recursive --only-show-errors
fi
# Only after the upload: a failed run is retried, from the same point, by the next one.
echo "$until" > "$state"
echo "$(date -u +%FT%TZ) archived logs up to $until to s3://$bucket/logs/"
