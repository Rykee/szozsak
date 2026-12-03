#!/usr/bin/env bash
# Sets up the fresh Nexus for the deploy pipeline. Run on the server, interactively:
#   ssh -t szozsak 'bash ~/nexus/setup.sh'
# It asks for passwords and never prints them. Safe to run again: it creates what is missing and
# leaves the rest alone.
#
#   - re-encrypts stored secrets with the custom key in ~/nexus/secrets (key id szozsak-1)
#   - docker-hosted: Docker repository on port 5000, served at https://nexus.deaths-coffer.com/v2/
#   - Docker Bearer Token realm, needed for docker login
#   - szozsak-ci role and github-ci user: push and pull, for GitHub Actions
#   - szozsak-pull role and szozsak-pull user: pull only, for this server
#   - docker login on this server as szozsak-pull, once the /v2/ route answers
set -euo pipefail

NEXUS=http://127.0.0.1:9991
REGISTRY=nexus.deaths-coffer.com
REPO=docker-hosted
KEY_ID=szozsak-1

read -rsp "Nexus admin password: " ADMIN_PASSWORD; echo
api() {  # api METHOD PATH [JSON]: prints the HTTP status; the body goes to $OUT
	curl -sS -o "$OUT" -w "%{http_code}" -u "admin:$ADMIN_PASSWORD" -X "$1" \
		-H "Content-Type: application/json" ${3:+--data "$3"} "$NEXUS/service/rest$2"
}
OUT=$(mktemp); trap 'rm -f "$OUT"' EXIT
fail() { echo "$1: HTTP $2 $(cat "$OUT")" >&2; exit 1; }

[ "$(api GET /v1/status/check)" = 200 ] || { echo "Admin login failed. Check the password." >&2; exit 1; }

status=$(api PUT /v1/secrets/encryption/re-encrypt '{"secretKeyId": "'"$KEY_ID"'"}')
case "$status" in
	200|202|204) echo "Re-encryption with key $KEY_ID started." ;;
	*) echo "Re-encryption request returned HTTP $status: $(cat "$OUT")" ;;
esac

if [ "$(api GET /v1/repositories/docker/hosted/$REPO)" = 200 ]; then
	echo "Repository $REPO exists."
else
	status=$(api POST /v1/repositories/docker/hosted '{
		"name": "'"$REPO"'", "online": true,
		"storage": {"blobStoreName": "default", "strictContentTypeValidation": true, "writePolicy": "allow"},
		"docker": {"v1Enabled": false, "forceBasicAuth": true, "httpPort": 5000}
	}')
	[ "$status" = 201 ] && echo "Created repository $REPO on port 5000." || fail "Creating $REPO failed" "$status"
fi

api GET /v1/security/realms/active >/dev/null
realms=$(python3 -c 'import json, sys; r = json.load(open(sys.argv[1])); print(json.dumps(r if "DockerToken" in r else r + ["DockerToken"]))' "$OUT")
[ "$(api PUT /v1/security/realms/active "$realms")" = 204 ] && echo "Active realms: $realms"

ensure_role() {  # ensure_role ID DESCRIPTION PRIVILEGE...
	local id=$1 description=$2; shift 2
	if [ "$(api GET "/v1/security/roles/$id")" = 200 ]; then echo "Role $id exists."; return; fi
	local privileges; privileges=$(python3 -c 'import json, sys; print(json.dumps(sys.argv[1:]))' "$@")
	local status; status=$(api POST /v1/security/roles '{"id": "'"$id"'", "name": "'"$id"'", "description": "'"$description"'", "privileges": '"$privileges"', "roles": []}')
	[ "$status" = 200 ] && echo "Created role $id." || fail "Creating role $id failed" "$status"
}

ask_password() {  # ask_password USER -> sets PASSWORD
	read -rsp "New password for $1: " PASSWORD; echo
	local repeat; read -rsp "Repeat it: " repeat; echo
	[ "$PASSWORD" = "$repeat" ] || { echo "The passwords differ." >&2; exit 1; }
}

ensure_user() {  # ensure_user ID ROLE: creates the user if missing; sets CREATED_PASSWORD when it does
	CREATED_PASSWORD=
	if [ "$(api GET "/v1/security/users?userId=$1")" = 200 ] && grep -q "\"userId\" *: *\"$1\"" "$OUT"; then echo "User $1 exists."; return; fi
	ask_password "$1"
	local body; body=$(USER_ID="$1" ROLE="$2" PASSWORD="$PASSWORD" python3 -c 'import json, os; print(json.dumps({
		"userId": os.environ["USER_ID"], "firstName": os.environ["USER_ID"], "lastName": "Szozsak",
		"emailAddress": os.environ["USER_ID"] + "@szozsak.invalid", "password": os.environ["PASSWORD"],
		"status": "active", "roles": [os.environ["ROLE"]]}))')
	local status; status=$(api POST /v1/security/users "$body")
	[ "$status" = 200 ] && echo "Created user $1." || fail "Creating user $1 failed" "$status"
	CREATED_PASSWORD=$PASSWORD
}

ensure_role szozsak-ci "Push and pull Szozsak images" "nx-repository-view-docker-$REPO-*"
ensure_role szozsak-pull "Pull Szozsak images" "nx-repository-view-docker-$REPO-read" "nx-repository-view-docker-$REPO-browse"
ensure_user github-ci szozsak-ci
ensure_user szozsak-pull szozsak-pull
PULL_PASSWORD=$CREATED_PASSWORD

if [ "$(curl -s -o /dev/null -w '%{http_code}' "https://$REGISTRY/v2/")" = 401 ]; then
	if sudo docker login "$REGISTRY" --get-login 2>/dev/null | grep -q szozsak-pull; then
		echo "This server is already logged in to $REGISTRY."
	else
		[ -n "$PULL_PASSWORD" ] || { read -rsp "Password of szozsak-pull, for docker login on this server: " PULL_PASSWORD; echo; }
		printf "%s" "$PULL_PASSWORD" | sudo docker login "$REGISTRY" -u szozsak-pull --password-stdin
	fi
else
	echo "https://$REGISTRY/v2/ does not answer yet. Add the nginx /v2/ route, then run this script again for docker login."
fi
echo "Done."
