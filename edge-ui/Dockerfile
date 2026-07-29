# ─── Stage 1: Build ───────────────────────────────────────────────────────────
# EDG-16 AC1 specifies Node 20, but Angular CLI 22 (pinned in package.json)
# requires Node >=22.22.3/>=24.15.0/>=26.0.0 and refuses to run on Node 20
# at all. Using Node 22 here to match what the Angular toolchain actually
# needs, not what the ticket assumed before this Angular version was chosen.
FROM node:22-alpine AS builder

WORKDIR /build

# Copy manifests first to leverage Docker layer caching
COPY package.json package-lock.json ./
RUN npm ci

# Copy source and produce the production bundle
COPY . .
RUN npx ng build --configuration=production


# ─── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM nginx:1.27-alpine

LABEL application="snn-edge-ui"
LABEL owner="Smith+Nephew"
LABEL component="edge-ui"

# Replace the stock nginx config/content with our own
RUN rm -f /etc/nginx/conf.d/default.conf && \
    rm -rf /usr/share/nginx/html/* && \
    mkdir -p /var/log/edge-snn

# Custom server block: TLS termination, SPA fallback, /v1 + /api reverse proxy
COPY nginx.conf /etc/nginx/conf.d/edge-ui.conf

# Built Angular static assets (esbuild application builder output path)
COPY --from=builder /build/dist/edge-ui/browser/ /usr/share/nginx/html/

# TLS certs are generated at install time and bind-mounted here
# (see edge-installer/lib/generate-certs.sh) - never baked into the image.
EXPOSE 443

HEALTHCHECK --interval=30s --timeout=10s --retries=3 \
  CMD pgrep -x nginx || exit 1
