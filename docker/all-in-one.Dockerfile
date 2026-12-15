# One image for both parts: the recipe server (nginx + index.json, as recipe-repo/docker/serve.Dockerfile) and the
# upload service the phone publishes to (server/, without git, ssh or video import). One folder, one port.
#
#   robot / phone recipes:   http://<host>:8088/            (GET index.json, recipes/, images/)
#   phone upload address:    http://<host>:8088             (POST /v1/recipes, with the token)
#
# Build from the repository root:   docker build -f docker/all-in-one.Dockerfile -t mcc-all-in-one .
# Run it with docker/docker-compose.yml. Settings: docker/README.md.
FROM nginx:1.29-alpine
# py3-pillow: blurred photo placeholders in index.json, and the recipe photos; su-exec: run the upload service as the
# folder's owner, so the files it writes belong to you and not to root
RUN apk add --no-cache python3 py3-pillow su-exec
COPY recipe-repo/converters/ /opt/mcc/converters/
COPY recipe-repo/tools/ /opt/mcc/tools/
COPY recipe-repo/docker/40-mcc-index.sh /docker-entrypoint.d/40-mcc-index.sh
COPY docker/50-mcc-upload.sh /docker-entrypoint.d/50-mcc-upload.sh
COPY docker/all-in-one.nginx.conf /etc/nginx/conf.d/default.conf
COPY server/app.py server/common.py server/recipe_text.py server/settings.py server/transcript.py server/upload.py server/wyoming.py /app/
RUN chmod +x /docker-entrypoint.d/40-mcc-index.sh /docker-entrypoint.d/50-mcc-upload.sh \
 && rm -f /usr/share/nginx/html/*.html
# MCC_UID / MCC_GID: the owner of your recipe folder (ls -ln). MCC_TOKEN: the upload token (empty = recipe server only).
ENV MCC_RECIPES=/recipes MCC_REINDEX_SECONDS=60 MCC_UID=1000 MCC_GID=1000
EXPOSE 80
HEALTHCHECK --interval=60s --timeout=5s CMD wget -q -O /dev/null http://127.0.0.1/index.json || exit 1
