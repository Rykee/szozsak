#!/usr/bin/env bash
# Deploys the committed HEAD to the server and rebuilds the containers.
#   SZOZSAK_SSH      SSH target, default "szozsak" (an ~/.ssh/config alias)
#   SZOZSAK_SSH_KEY  optional private key file
# The server keeps its secrets in ~/szozsak/deploy/.env. The first deploy generates them.
set -euo pipefail

target="${SZOZSAK_SSH:-szozsak}"
ssh_opts=(-o BatchMode=yes -o ServerAliveInterval=30)
if [ -n "${SZOZSAK_SSH_KEY:-}" ]; then ssh_opts+=(-i "$SZOZSAK_SSH_KEY"); fi

cd "$(git rev-parse --show-toplevel)"
paths=(backend deploy)
if [ -d activity ]; then paths+=(activity); fi
if [ -n "$(git status --porcelain -- "${paths[@]}")" ]; then
	echo "Uncommitted changes under ${paths[*]}. Commit them first: the deploy ships HEAD." >&2
	exit 1
fi

echo "Deploying $(git log -1 --format='%h %s') to $target"
git archive --format=tar HEAD "${paths[@]}" | ssh "${ssh_opts[@]}" "$target" '
	set -euo pipefail
	mkdir -p ~/szozsak
	rm -rf ~/szozsak/backend ~/szozsak/activity
	tar -x -C ~/szozsak
	cd ~/szozsak/deploy
	if [ ! -f .env ]; then
		umask 077
		printf "POSTGRES_PASSWORD=%s\nSZOZSAK_ADMIN_KEY=%s\nDISCORD_CLIENT_ID=\nDISCORD_CLIENT_SECRET=\nBACKEND_MEMORY=512m\n" \
			"$(openssl rand -hex 24)" "$(openssl rand -hex 24)" > .env
		echo "Created ~/szozsak/deploy/.env with new secrets."
	fi
	# A manual deploy builds on the server and records the "local" tag for later restarts.
	if grep -q "^SZOZSAK_TAG=" .env; then sed -i "s/^SZOZSAK_TAG=.*/SZOZSAK_TAG=local/" .env; else echo "SZOZSAK_TAG=local" >> .env; fi
	sudo docker compose --env-file .env up -d --build --remove-orphans
	sudo docker image prune -f --filter label=com.docker.compose.project=szozsak > /dev/null
'

echo "Waiting for the health check"
curl -fsS --retry 30 --retry-delay 2 --retry-all-errors https://szozsak.deaths-coffer.com/actuator/health
echo
