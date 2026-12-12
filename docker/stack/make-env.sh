#!/usr/bin/env bash
# The local stack's .env, from .env.example: every key, each *_PASSWORD with a fresh random value (openssl rand -hex 16),
# every other key with the example's value.
#   make-env.sh                   prints a new .env (`make .env`, which never overwrites an existing file)
#   make-env.sh --complete FILE   appends to FILE the keys it lacks, printing their names (never a value); it never
#                                 changes a line already there
set -eu
example="$(cd "$(dirname "$0")/../.." && pwd)/.env.example"

# Prints KEY=VALUE for every key of .env.example whose name is not in the space-separated list $1
entries() {
	local skip=" $1 " line key value
	while IFS= read -r line || [ -n "$line" ]; do
		case "$line" in '' | '#'*) continue ;; esac
		key=${line%%=*}
		case "$skip" in *" $key "*) continue ;; esac
		case "$key" in
		*_PASSWORD) value=$(openssl rand -hex 16) ;;
		*) value=${line#*=} ;;
		esac
		printf '%s=%s\n' "$key" "$value"
	done <"$example"
}

if [ "${1:-}" = "--complete" ]; then
	file=${2:?usage: make-env.sh --complete FILE}
	present=""
	while IFS= read -r line || [ -n "$line" ]; do
		case "$line" in *=*) present="$present ${line%%=*}" ;; esac
	done <"$file"
	missing=$(entries "$present")
	[ -n "$missing" ] || exit 0
	# A file whose last line has no newline gets one first
	if [ -s "$file" ] && [ "$(tail -c 1 "$file" | od -An -c | tr -d ' ')" != '\n' ]; then echo >>"$file"; fi
	printf '%s\n' "$missing" >>"$file"
	printf '%s\n' "$missing" | while IFS= read -r line; do echo "added ${line%%=*} to $file"; done
else
	entries ""
fi
