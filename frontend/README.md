# Healthcare demo frontend

Angular frontend for the synthetic-data healthcare demo. It is not suitable for
real patient information. See the [project README](../README.md) for backend
setup, prerequisites, demo accounts, and limitations.

With the backend running at `http://localhost:8080`:

```bash
npm ci
npm start
```

Open `http://localhost:4200`; the development server proxies API requests to the
backend. Tokens are held only in memory, so a page refresh signs you out.

```bash
npm test -- --watch=false
npm run build
```
