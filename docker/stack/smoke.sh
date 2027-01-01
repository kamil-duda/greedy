#!/bin/bash
# `make smoke`: the app of `make up`, image and all, as people meet it. An admin makes a user, who uploads a file, looks for
# rules and saves them; the rules have to be those of the golden corpus. The user is deleted at the end.
# Needs the admin's password: GREEDY_ADMIN_USERNAME and GREEDY_ADMIN_PASSWORD, admin and admin unless given.
cd "$(dirname "$0")/../.." || exit 1
U=http://localhost:8081
D=$(mktemp -d "${TMPDIR:-/tmp}/smoke.XXXXXX")
trap 'rm -rf "$D"' EXIT
name=smoke-$(date +%s)
admin=${GREEDY_ADMIN_USERNAME:-admin}
fail() { echo "FAILED: $*"; exit 1; }
ok() { echo "ok: $*"; }
page_has() { case "$(cat "$D/page")" in *"$1"*) return 0 ;; esac; return 1; }
# get JAR PATH: the page, its token kept for the next form
get() { curl -s -b "$D/$1" -c "$D/$1" -H 'Accept: text/html' "$U$2" -o "$D/page"; token=$(sed -n 's/.*name="csrf-token" content="\([^"]*\)".*/\1/p' "$D/page"); }
# post JAR PATH FIELDS...: status and where it leads
post() { local jar=$1 path=$2; shift 2; local fields=(); for f in "$@"; do fields+=(--data-urlencode "$f"); done
	curl -s -b "$D/$jar" -c "$D/$jar" -H 'Accept: text/html' -o "$D/page" -w '%{http_code} %{redirect_url}' --data-urlencode "_csrf=$token" "${fields[@]}" "$U$path"; }
login() { get "$1" /login; post "$1" /login "username=$2" "password=$3"; }

[ "$(curl -s -o /dev/null -w '%{http_code}' -H 'Host: evil.example' "$U/login")" = 400 ] && ok "a foreign host name is refused" || fail host
[ "$(curl -s -o /dev/null -w '%{http_code}' "$U/")" = 302 ] && ok "a stranger is sent to the login" || fail stranger
[ "$(login admin "$admin" "${GREEDY_ADMIN_PASSWORD:-admin}")" = "302 $U/" ] || fail "$admin does not sign in; is GREEDY_ADMIN_PASSWORD right?"
ok "admin signs in"
get admin /admin/users
post admin /admin/users "username=$name" role=USER >/dev/null
get admin /admin/users
temporary=$(sed -n 's/.*<code[^>]*>\([A-Za-z0-9]\{16\}\)<\/code>.*/\1/p' "$D/page")
id=$(sed -n 's/.*<tr id="user-\([0-9]*\)">.*/\1/p' "$D/page" | sort -n | tail -1)
[ -n "$temporary" ] || fail "no temporary password on the page"
login user "$name" "$temporary" >/dev/null
[ "$(curl -s -b "$D/user" -o /dev/null -w '%{redirect_url}' "$U/")" = "$U/account/password" ] && ok "a temporary password has to be changed" || fail temporary
get user /account/password
[ "$(post user /account/password "current=$temporary" "new=smoke test password" "repeated=smoke test password")" = "302 $U/" ] || fail "changing the password"
get user /
for file in $(sed -nE 's/.*(href|src)="(\/assets\/[^"]*)".*/\2/p' "$D/page"); do
	[ "$(curl -s -b "$D/user" -o /dev/null -w '%{http_code}' "$U$file")" = 200 ] || fail "$file"
	assets=$((assets + 1))
done
[ "${assets:-0}" -ge 5 ] && ok "the page's styles and scripts are in the image" || fail "styles and scripts: ${assets:-0}"
csv=golden/inputs/public/lenses.csv
size=$(wc -c <"$csv" | tr -d ' ')
curl -s -b "$D/user" -D "$D/head" -o /dev/null -X POST -H "X-CSRF-TOKEN: $token" -H 'Tus-Resumable: 1.0.0' -H "Upload-Length: $size" \
	-H "Upload-Metadata: filename $(printf 'próbka.csv' | base64)" "$U/uploads"
upload=$(tr -d '\r' <"$D/head" | sed -n 's/^[Ll]ocation: *\(http:\/\/[^\/]*\)\{0,1\}//p')
key=$(tr -d '\r' <"$D/head" | sed -n 's/^[Gg]reedy-[Ff]ile: *//p')
[ "$(curl -s -b "$D/user" -o /dev/null -w '%{http_code}' -X PATCH -H "X-CSRF-TOKEN: $token" -H 'Tus-Resumable: 1.0.0' -H 'Upload-Offset: 0' \
	-H 'Content-Type: application/offset+octet-stream' --data-binary "@$csv" "$U$upload")" = 204 ] && ok uploaded || fail upload
get user "/files/$key"
page_has "$(date '+%Y-%m-%d %H')" && ok "the page shows this machine's time" || fail "time zone: $(sed -n 's/.*id="state"[^>]*>\([^<]*\)<.*/\1/p' "$D/page")"
answer=$(post user "/files/$key/results" mode=dt heuristic=m)
result=${answer#303 $U}
for _ in $(seq 1 60); do
	get user "$result"
	state=$(sed -n 's/.*id="state"[^>]*>\([^<]*\)<.*/\1/p' "$D/page")
	case "$state" in Done* | Something* | The*) break ;; esac
	sleep 1
done
echo "result: $state"
for format in csv:.csv csvm:-wmetadata.csv rses:.rul; do
	curl -s -b "$D/user" -o "$D/rules" "$U$result/download?format=${format%%:*}"
	cmp "$D/rules" "golden/outputs/public/lenses/dt-m${format#*:}" && ok "${format%%:*} is the golden file" || fail "$format"
done
curl -s -b "$D/user" -o "$D/rules" "$U$result/download?format=rul"
[ "$(sed -n '/^RULES /,$p' "$D/rules" | sed 1d)" = "$(cat golden/outputs/public/lenses/dt-m.rul)" ] && [ "$(head -c 9 "$D/rules")" = "RULE_SET " ] && ok "rul is a rule set with the golden rules" || fail rul
[ "$(curl -s -b "$D/admin" -o /dev/null -w '%{http_code}' "$U$result")" = 404 ] && ok "the admin does not see the result" || fail admin-sees
# the way back in from docs/operations.md, on this user
sed -n '/^update users set/,/;$/p' docs/operations.md | sed "s/username = 'admin'/username = '$name'/" >"$D/reset.sql"
$COMPOSE exec -T postgres psql -q -U greedy -d greedy <"$D/reset.sql" || fail reset
[ "$(curl -s -b "$D/user" -o /dev/null -w '%{redirect_url}' "$U/")" = "$U/login" ] && ok "the reset ended the session" || fail session
login user "$name" admin >/dev/null
[ "$(curl -s -b "$D/user" -o /dev/null -w '%{redirect_url}' "$U/")" = "$U/account/password" ] && ok "the reset password works, and has to be changed" || fail reset-login
get admin /admin/users
post admin "/admin/users/$id/delete" "confirmation=$name" >/dev/null
for _ in $(seq 1 30); do get admin /admin/users; page_has "$name" || break; sleep 1; done
page_has "$name" && fail "the user is still there" || ok "the user is gone"
