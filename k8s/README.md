# k8s manifests

Apply order:

1. `01-namespace.yaml`
2. Create the `insight-secrets` Secret in namespace `insight` with:
   - `INSIGHT_DB_HOST`, `INSIGHT_DB_PORT`, `INSIGHT_DB_NAME`, `INSIGHT_DB_USERNAME`, `INSIGHT_DB_PASSWORD`
   - `AS_BASE_URL`, `AS_SERVICE_TOKEN`, `AS_HMAC_SECRET`
3. `02-backend.yaml`
4. `03-frontend.yaml`
5. `04-ingress.yaml`

Replace `registry.example.com/insight/*` image tags with the real registry before deploying.
Do not commit real secrets.
