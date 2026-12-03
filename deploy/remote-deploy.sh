#!/usr/bin/env bash
# The only command the GitHub Actions deploy key may run (a forced command in ~/.ssh/authorized_keys).
# The workflow connects with:  ssh ubuntu@server <commit-hash>
# It deploys the images that commit's workflow pushed to Nexus, using that commit's compose.yaml.
set -euo pipefail

SHA=${SSH_ORIGINAL_COMMAND:-${1:-}}
if [[ ! $SHA =~ ^[0-9a-f]{40}$ ]]; then
	echo "Expected a 40-character commit hash, got: ${SHA:0:60}" >&2
	exit 2
fi
REPO_RAW=https://raw.githubusercontent.com/Rykee/szozsak
KEEP_TAGS=3

cd ~/szozsak/deploy
curl -fsSL "$REPO_RAW/$SHA/deploy/compose.yaml" -o compose.yaml.new
mv compose.yaml.new compose.yaml
if grep -q "^SZOZSAK_TAG=" .env; then sed -i "s/^SZOZSAK_TAG=.*/SZOZSAK_TAG=$SHA/" .env; else echo "SZOZSAK_TAG=$SHA" >> .env; fi

echo "Deploying $SHA"
sudo docker compose --env-file .env pull backend frontend
sudo docker compose --env-file .env up -d --no-build --remove-orphans

for _ in $(seq 1 45); do
	if curl -fsS http://127.0.0.1:18080/actuator/health 2>/dev/null | grep -q '"UP"'; then
		echo "Healthy: $SHA"
		# Keep the newest few tags of each image for rollbacks, and remove the rest.
		for image in backend frontend; do
			sudo docker images "nexus.deaths-coffer.com/szozsak/$image" --format '{{.Tag}}' | tail -n +$((KEEP_TAGS + 1)) |
				xargs -r -I{} sudo docker rmi "nexus.deaths-coffer.com/szozsak/$image:{}" > /dev/null || true
		done
		exit 0
	fi
	sleep 2
done
echo "The backend did not become healthy within 90 s." >&2
sudo docker compose --env-file .env ps >&2
exit 1
