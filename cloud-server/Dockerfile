FROM node:18-alpine

LABEL maintainer="HomeEdge Team"
LABEL description="HomeEdge Remote Server"

WORKDIR /app

RUN apk add --no-cache \
    curl \
    dumb-init \
    tini

COPY package*.json ./

RUN npm ci --only=production

COPY . .

RUN mkdir -p data logs ssl backups

RUN chown -R node:node /app

USER node

EXPOSE 3001 3002

ENV NODE_ENV=production
ENV PORT=3001
ENV HTTPS_PORT=3002

HEALTHCHECK --interval=30s --timeout=10s --start-period=40s --retries=3 \
    CMD curl -f http://localhost:3001/api/health || exit 1

ENTRYPOINT ["tini", "--"]
CMD ["node", "server.js"]
