#!/bin/bash
# Blocks commits that would leak secrets or personal data into this open-source repo.
#   scripts/secret-guard.sh          check staged changes (pre-commit)
#   scripts/secret-guard.sh --all    check every tracked file (CI, audits)
# Install for yourself: ln -s ../../scripts/secret-guard.sh .git/hooks/pre-commit

set -uo pipefail
cd "$(git rev-parse --show-toplevel)" || exit 1

MODE=staged
[ "${1:-}" = "--all" ] && MODE=all

# Files that must never be committed, whatever they contain.
FORBIDDEN_PATHS='(^|/)(local\.properties|google-services\.json|GoogleService-Info\.plist|devices\.json|credentials\.json|\.env(\..*)?)$|\.(jks|keystore|p12|pem|mobileprovision|p8)$'

# Known secret shapes.
SECRET_PATTERNS='AIza[0-9A-Za-z_-]{35}|-----BEGIN [A-Z ]*PRIVATE KEY-----|gh[pousr]_[0-9A-Za-z]{30,}|github_pat_[0-9A-Za-z_]{40,}|sk-ant-[0-9A-Za-z_-]{20,}|xox[abpr]-[0-9A-Za-z-]{10,}|AKIA[0-9A-Z]{16}|api_secret=[0-9A-Za-z_-]{16,}'

# Personal data that has no place in public code: real home folders, plus your own emails/names
# listed one regex per line in the git-ignored .secret-guard-personal.
PERSONAL_PATTERNS='/Users/[a-z][a-z0-9_.-]*/|/home/[a-z][a-z0-9_.-]*/'
if [ -f .secret-guard-personal ]; then
  extra=$(grep -v -E '^\s*(#|$)' .secret-guard-personal | paste -sd '|' -)
  [ -n "$extra" ] && PERSONAL_PATTERNS="$PERSONAL_PATTERNS|$extra"
fi

# The guard's own pattern lists would match themselves.
SELF_EXCLUDE=':(exclude,glob)**/secret-guard.sh'

if [ "$MODE" = staged ]; then
  files=$(git diff --cached --name-only --diff-filter=ACMR)
  added() { git diff --cached -U0 --diff-filter=ACMR -- . "$SELF_EXCLUDE" | grep -E '^\+[^+]' ; }
else
  files=$(git ls-files)
  added() { git ls-files -z -- . "$SELF_EXCLUDE" | xargs -0 grep -I -H -n -E '.' 2>/dev/null ; }
fi

failed=0
report() { echo "secret-guard: $1" >&2; failed=1; }

bad_paths=$(printf '%s\n' "$files" | grep -E "$FORBIDDEN_PATHS" | grep -v -E '\.example$')
[ -n "$bad_paths" ] && report "these files must stay out of git:
$bad_paths"

content=$(added)
hits=$(printf '%s\n' "$content" | grep -E -o "$SECRET_PATTERNS" | sort -u)
[ -n "$hits" ] && report "found something that looks like a key or token (shown masked): $(printf '%s\n' "$hits" | sed -E 's/^(.{6}).*/\1…/' | tr '\n' ' ')"

# Placeholder homes in examples and tests (/Users/me/...) are fine.
personal=$(printf '%s\n' "$content" | sed -E 's#/(Users|home)/(me|you|user|runner)/#/#g' | grep -E "$PERSONAL_PATTERNS" | head -5)
[ -n "$personal" ] && report "found a personal path or email:
$personal"

# Any value from the local, git-ignored config must not appear in tracked code.
if [ -f local.properties ]; then
  while IFS='=' read -r key value; do
    case "$key" in heybuddy.*) ;; *) continue ;; esac
    [ ${#value} -ge 8 ] || continue
    printf '%s\n' "$content" | grep -F -q -- "$value" && report "the value of '$key' from local.properties appears in the change"
  done < local.properties
fi

if [ "$failed" -ne 0 ]; then
  echo "secret-guard: commit blocked. Move secrets to local.properties (git-ignored) and read them at build time." >&2
  exit 1
fi
exit 0
