#!/usr/bin/env bash
# Backs up the blog: the Postgres database and the uploaded images.
#
#   scripts/backup.sh                 # into ./backups
#   BACKUP_DIR=/srv/backups scripts/backup.sh
#
# Settings (environment variables, all optional):
#   DB_HOST (localhost)  DB_PORT (5432)  DB_NAME (casbackend)  DB_USERNAME (admin)
#   PGPASSWORD           the database password; or use a ~/.pgpass file
#   MEDIA_STORAGE_DIR    uploaded images (./uploads), as in application.yaml
#   BACKUP_DIR           where backups go (./backups)
#   KEEP_DAYS            delete backups older than this (30)
#
# Run it daily, e.g. from cron:
#   15 3 * * *  cd /srv/culturaalsur && scripts/backup.sh >> backups/backup.log 2>&1
# and copy BACKUP_DIR to another machine or storage: a backup on the same disk
# does not survive that disk.
#
# Restore the database into an empty database with:
#   pg_restore --no-owner -d casbackend backups/db-<date>.dump
# and the images with:
#   tar -xzf backups/media-<date>.tar.gz -C <parent of MEDIA_STORAGE_DIR>
set -euo pipefail

DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${DB_NAME:-casbackend}"
DB_USERNAME="${DB_USERNAME:-admin}"
MEDIA_STORAGE_DIR="${MEDIA_STORAGE_DIR:-./uploads}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
KEEP_DAYS="${KEEP_DAYS:-30}"

stamp="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"   # dumps contain password hashes and readers' emails

db_file="$BACKUP_DIR/db-$stamp.dump"
pg_dump -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USERNAME" -Fc --no-owner -f "$db_file.partial" "$DB_NAME"
mv "$db_file.partial" "$db_file"
echo "Database → $db_file ($(du -h "$db_file" | cut -f1))"

if [ -d "$MEDIA_STORAGE_DIR" ]; then
  media_file="$BACKUP_DIR/media-$stamp.tar.gz"
  tar -czf "$media_file.partial" -C "$(dirname "$MEDIA_STORAGE_DIR")" "$(basename "$MEDIA_STORAGE_DIR")"
  mv "$media_file.partial" "$media_file"
  echo "Images   → $media_file ($(du -h "$media_file" | cut -f1))"
else
  echo "No image directory at $MEDIA_STORAGE_DIR; skipped."
fi

find "$BACKUP_DIR" -maxdepth 1 \( -name 'db-*.dump' -o -name 'media-*.tar.gz' \) -mtime +"$KEEP_DAYS" -print -delete \
  | sed 's/^/Deleted old backup: /'
