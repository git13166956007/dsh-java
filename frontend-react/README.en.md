# Aster Studio frontend

[简体中文](README.md) | **English**

The Aster Studio interface is built with React, TypeScript, and Vite. See the [project README](../README.en.md) for full requirements and database and backend setup.

## Development

Node.js 22.12 or later is required. Start the backend from the project root, then run in this directory:

```bash
npm ci
npm run dev
```

Visit <http://localhost:5174>. The development server proxies `/api` to `http://localhost:18080` by default; set `VITE_API_TARGET` to use a different backend.

## Check and build

```bash
npm run lint
npm run build
npm run preview
```

Build output is in `dist/`; `preview` serves that output locally.
