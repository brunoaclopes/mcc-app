# All-in-one image: recipe server + phone upload (no git, no video import)

One container, one port, one folder:

| What | Address |
|---|---|
| The machine and the phone read the recipes | `http://<host>:8088/` (`index.json`, `recipes/`, `images/`) |
| The phone publishes an imported recipe | `http://<host>:8088` with the token (`POST /v1/recipes`) |

It is [`recipe-repo/docker/serve.Dockerfile`](../recipe-repo/docker/serve.Dockerfile) (nginx, validation,
`index.json`) plus the upload service from [`server/`](../server), started in the same container as the owner of
your recipe folder. The upload service checks a new recipe with the same `build_index.py`, then writes its two files
(`<key>-pt.json` and `<key>-en.json`) and its photo straight into the folder. The recipe server shows it at its next
check (every `MCC_REINDEX_SECONDS`, 60 by default).

There is no git repository, no deploy key, and no `yt-dlp`, `ffmpeg` or Whisper, so **video import is off**:
`POST /v1/transcript` answers `501`, and the phone imports from web pages and pasted text only. For video import or
a recipe repository in git, use the two separate images instead ([docs/SERVER-SETUP.md](../docs/SERVER-SETUP.md)).

## Run it

1. Make a folder on the host with `recipes/` and `images/` inside. `recipe-repo/recipes` and `recipe-repo/images`
   are a start.
2. Copy [`docker-compose.yml`](docker-compose.yml) and set the folder path, `MCC_TOKEN` (`openssl rand -base64 32`),
   and `MCC_UID` / `MCC_GID` to the owner of the folder (`ls -ln` on the host). The folder is mounted read-write.
3. `docker compose up -d --build`. The compose file builds from this repository on GitHub, so it works on its own,
   e.g. in a NAS's compose plugin (OpenMediaVault, Portainer). From a clone, build it yourself:

       docker build -f docker/all-in-one.Dockerfile -t mcc-all-in-one .

4. In the phone app, set the upload address to `http://<host>:8088` and the token to `MCC_TOKEN`. The machine's
   recipe address is the same `http://<host>:8088/`.

Without `MCC_TOKEN` the container is only the recipe server (like `serve.Dockerfile`, with a writable folder).

## Good to know

- **Permissions:** the log says `WARNING … not writable` when `MCC_UID:MCC_GID` cannot write to `recipes/` or
  `images/`; uploads then fail with `502`. Set both to the folder's owner, or fix the permissions on the host.
- **Safety:** keep it on your home network. The token protects uploads, but anyone who can reach the port can read
  the recipes. To use the phone away from home, use a VPN (WireGuard, Tailscale), not a port forward.
- **Updates:** `docker compose build --pull && docker compose up -d`.
- **Several uploads at once** are added one at a time. A retried upload (same `Idempotency-Key`) is not added
  twice; the keys are kept in `.mcc-upload-keys.json` in the folder (not served).
- **Settings** of the upload service: `MCC_STORE=folder`, `MCC_TOOLS_DIR`, `MCC_INDEX_FILE`, `MCC_BIND`,
  `MCC_TRANSCRIPTS` ([`server/README.md`](../server/README.md#settings)). The image sets them in
  [`50-mcc-upload.sh`](50-mcc-upload.sh).
