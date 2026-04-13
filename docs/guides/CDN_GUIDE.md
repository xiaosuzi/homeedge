# CDN Configuration Guide for HomeEdge Remote
# Version: 1.0.0

## Overview

This document describes how to configure CDN (Content Delivery Network) for static asset acceleration.

## CDN Options

### 1. Cloudflare (Recommended for Small-Medium)

```bash
# DNS Configuration
# Point your domain to Cloudflare
# Enable "Proxy" mode for all static assets
```

### 2. AWS CloudFront

```bash
# Create CloudFront Distribution
# Origin: Your Nginx server
# Viewer Protocol Policy: Redirect HTTP to HTTPS
# Cache Policy: CachingOptimized
```

### 3. Self-hosted with Nginx

Use the included nginx-cdn.conf for self-hosted CDN acceleration.

## Nginx CDN Configuration

The `nginx-cdn.conf` provides:
- Browser caching (1 year for static assets)
- Gzip compression
- Brotli compression
- Cache invalidation headers
- SVG/Icon caching

### Static Assets to Cache

| Asset Type | Cache Duration | Examples |
|------------|---------------|----------|
| JavaScript | 1 year | *.js |
| CSS | 1 year | *.css |
| Images | 1 year | *.jpg, *.png, *.svg |
| Fonts | 1 year | *.woff, *.woff2 |
| HTML | 5 minutes | *.html |

## CDN API Endpoints

When using CDN, configure these endpoints:

```
CDN_URL=https://cdn.your-domain.com
ASSETS_URL=https://cdn.your-domain.com/assets
IMAGES_URL=https://cdn.your-domain.com/images
```

## Cache Invalidation

When deploying updates:

```bash
# Cloudflare API
curl -X POST "https://api.cloudflare.com/client/v4/zones/{zone_id}/purge_cache" \
  -H "Authorization: Bearer {api_token}" \
  -H "Content-Type: application/json" \
  --data '{"files":["https://cdn.your-domain.com/assets/*"]}'

# Nginx: Simply remove files from cache directory
rm -rf /var/cache/nginx/*
nginx -s reload
```

## Multi-CDN Strategy

For high availability:

```
[User] --> [Cloudflare] --> [AWS CloudFront] --> [Origin Server]
              (DDoS Protection)   (Global PoP)    (Nginx)
```

## Environment Variables

Add to `.env`:

```env
# CDN Configuration
CDN_ENABLED=true
CDN_URL=https://cdn.your-domain.com
ASSETS_URL=https://cdn.your-domain.com/assets
IMAGES_URL=https://cdn.your-domain.com/images

# Cache TTL (seconds)
CDN_CACHE_TTL_ASSETS=31536000
CDN_CACHE_TTL_HTML=300
```

## Implementation

1. Deploy `nginx-cdn.conf` to your Nginx server
2. Update `config.js` to use CDN URLs
3. Configure your CDN provider
4. Test cache hit rates

## Monitoring CDN Performance

Track these metrics:
- Cache hit ratio (target: >95%)
- Time to first byte (target: <100ms)
- Origin shield hit ratio
- 4xx/5xx error rates