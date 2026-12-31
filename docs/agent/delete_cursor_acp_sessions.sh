#!/usr/bin/env bash
set -euo pipefail

SESSIONS_DIR="$HOME/.cursor/acp-sessions"
DRY_RUN=false

if [[ "${1:-}" == "--dry-run" || "${1:-}" == "-n" ]]; then
  DRY_RUN=true
fi

if [[ ! -d "$SESSIONS_DIR" ]]; then
  echo "Sessions directory not found: $SESSIONS_DIR"
  exit 1
fi

if pgrep -x "idea" >/dev/null 2>&1; then
  echo "Warning: IntelliJ IDEA appears to be running. Quit IntelliJ IDEA first so it does not rewrite session state."
  exit 1
fi

# grep -l 'Gateway Connection Issue' ~/.cursor/acp-sessions/*/meta.json 2>/dev/null
# rm -rf ~/.cursor/acp-sessions/a13e9107-4e1c-4d48-9394-a284006838ed

read -r -d '' PATTERNS << 'EOF' || true
Gateway Connection Issue
Config Read Issue
String Index Error
Fix Post Request
Kafka Configuration Refresh
Reformat AssertJ Instructions
Hibernate Error Log
Spring Boot OAuth
Login Redirect Issue
Sonar Accessibility Fix
Log Configuration
URL Prefix Adjustment
Concurrent Delete Lock
Logout Exception Fix
Access Denied Handler
EOF

deleted_count=0

while IFS= read -r file; do
  [[ -z "$file" ]] && continue
  uuid=$(basename "$(dirname "$file")")
  target="$SESSIONS_DIR/$uuid"

  if [[ "$DRY_RUN" == true ]]; then
    echo "[DRY RUN] Would delete: $target"
  else
    echo "Deleting: $target"
    rm -rf "$target"
  fi
  ((deleted_count++))
done < <(printf '%s\n' "$PATTERNS" | grep -Fl -f - "$SESSIONS_DIR"/*/meta.json 2>/dev/null || true)

if [[ "$DRY_RUN" == true ]]; then
  echo "Dry run complete. $deleted_count matching session(s) found."
else
  echo "Done. Deleted $deleted_count matching session(s)."
fi
