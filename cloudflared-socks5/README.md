# cloudflared SOCKS5 build

This directory carries a small patch for upstream Cloudflare `cloudflared` **2026.11.2**.

## Goal

Only `cloudflared` outbound traffic is sent through a SOCKS5 proxy. The local origin remains direct.

- Quick Tunnel provisioning: SOCKS5
- Cloudflare Edge HTTP/2 TCP: SOCKS5
- Local origin such as `http://127.0.0.1:7676`: direct
- No TUN
- No proxychains / DYLD interposition
- No local relay wrapper

## Build

GitHub Actions builds a native macOS Apple Silicon binary:

```text
GOOS=darwin
GOARCH=arm64
CGO_ENABLED=0
```

The workflow checks out upstream `cloudflare/cloudflared@2026.11.2`, applies
`cloudflared-socks5-2026.11.2.patch`, and uploads
`cloudflared-socks5-darwin-arm64` as an artifact.

## Usage

```bash
CLOUDFLARED_SOCKS5_PROXY='socks5://127.0.0.1:7891' \
./cloudflared-socks5-darwin-arm64 tunnel \
  --url http://127.0.0.1:7676
```

Authenticated SOCKS5 is also accepted:

```bash
CLOUDFLARED_SOCKS5_PROXY='socks5://user:password@127.0.0.1:7891' ...
```

When the environment variable is unset, the patched binary uses the normal direct
dial path.

## Notes

When SOCKS5 is enabled, Quick Tunnel startup forces:

- `--protocol http2`
- `--edge-ip-version 4`
- `--no-prechecks`

This is intentional: SOCKS5 here carries TCP, not cloudflared QUIC/UDP.
