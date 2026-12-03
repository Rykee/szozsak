#!/usr/bin/env bash
# Sets up the fresh Nexus for the deploy pipeline. Run on the server, interactively:
#   ssh -t szozsak 'bash ~/nexus/setup.sh'
# It asks for the admin password and a new password for the github-ci user, and never prints them.
# Safe to run again: it creates what is missing and leaves the rest alone.
set -euo pipefail

NEXUS=http://127.0.0.1:9991
REPO=docker-hosted
ROLE=szozsak-ci
CI_USER=github-ci

read -rsp "Nexus admin password: " ADMIN_PASSWORD; echo
api() {  # api METHOD PATH [JSON] -> prints the HTTP status, body goes to /tmp/nexus-api.out
	curl -sS -o /tmp/nexus-api.out -w "%{http_code}" -u "admin:$ADMIN_PASSWORD" -X "$1" \
		-H "Content-Type: application/json" ${3:+--data "$3"} "$NEXUS/service/rest$2"
}

[ "$(api GET /v1/status/check)" = 200 ] || { echo "Admin login failed. Check the password." >&2; exit 1; }

if [ "$(api GET /v1/repositories/docker/hosted/$REPO)" = 200 ]; then
	echo "Repository $REPO exists."
else
	status=$(api POST /v1/repositories/docker/hosted '{
		"name": "'"$REPO"'", "online": true,
		"storage": {"blobStoreName": "default", "strictContentTypeValidation": true, "writePolicy": "allow"},
		"docker": {"v1Enabled": false, "forceBasicAuth": false, "httpPort": 5000}
	}')
	[ "$status" = 201 ] && echo "Created repository $REPO on port 5000." || { echo "Creating $REPO failed: HTTP $status $(cat /tmp/nexus-api.out)" >&2; exit 1; }
fi

api GET /v1/security/realms/active >/dev/null
realms=$(python3 -c 'import json; r = json.load(open("/tmp/nexus-api.out")); print(json.dumps(r if "DockerToken" in r else r + ["DockerToken"]))')
[ "$(api PUT /v1/security/realms/active "$realms")" = 204 ] && echo "Active realms: $realms"

if [ "$(api GET /v1/security/roles/$ROLE)" = 200 ]; then
	echo "Role $ROLE exists."
else
	status=$(api POST /v1/security/roles '{
		"id": "'"$ROLE"'", "name": "'"$ROLE"'", "description": "Push and pull Szózsák images",
		"privileges": ["nx-repository-view-docker-'"$REPO"'-*"], "roles": []
	}')
	[ "$status" = 200 ] && echo "Created role $ROLE." || { echo "Creating $ROLE failed: HTTP $status $(cat /tmp/nexus-api.out)" >&2; exit 1; }
fi

if [ "$(api GET "/v1/security/users?userId=$CI_USER")" = 200 ] && grep -q "\"userId\" *: *\"$CI_USER\"" /tmp/nexus-api.out; then
	echo "User $CI_USER exists."
else
	read -rsp "New password for $CI_USER: " CI_PASSWORD; echo
	read -rsp "Repeat it: " CI_REPEAT; echo
	[ "$CI_PASSWORD" = "$CI_REPEAT" ] || { echo "The passwords differ." >&2; exit 1; }
	body=$(CI_PASSWORD="$CI_PASSWORD" python3 -c 'import json, os; print(json.dumps({
		"userId": "'"$CI_USER"'", "firstName": "GitHub", "lastName": "CI", "emailAddress": "ci@szozsak.invalid",
		"password": os.environ["CI_PASSWORD"], "status": "active", "roles": ["'"$ROLE"'"]}))')
	status=$(api POST /v1/security/users "$body")
	[ "$status" = 200 ] && echo "Created user $CI_USER." || { echo "Creating $CI_USER failed: HTTP $status $(cat /tmp/nexus-api.out)" >&2; exit 1; }
fi

rm -f /tmp/nexus-api.out
echo "Done. Registry check: $(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:5000/v2/) (401 or 200 means it answers)."
