# ticket-queue-service

Support ticket API with SLA tracking. Spring Boot 4.2, Java 25, Postgres.

| Endpoint | Does |
| --- | --- |
| `POST /tickets` | Create: `{"subject", "body", "priority"}` |
| `GET /tickets?status=&priority=` | List, soonest due first. Both filters are optional |
| `PATCH /tickets/{id}` | Change status: `{"status"}`. Only `OPEN` → `IN_PROGRESS` → `RESOLVED` |
| `GET /tickets/sla-breaches` | Every ticket that missed its SLA, including ones resolved late |

Tickets are due 4 h (P1), 8 h (P2), 24 h (P3) or 72 h (P4) after creation. A job checks for breaches every minute.

## Web pages

Server-rendered pages (Thymeleaf) over the same data, under `/app`:

| Page | Shows |
| --- | --- |
| `/app/tickets` | Every ticket, soonest due first, with a flag on SLA breaches |
| `/app/breaches` | Breached tickets only |
| `/app/tickets/new` | Create form; the SLA comes from the priority |
| `/app/tickets/{id}` | One ticket, with a single button for its next status |

## Test

With Java 25, Maven and Docker: `mvn -B verify`. With only Docker, in PowerShell:

```powershell
docker run --rm -v "${PWD}:/src" -v maven-cache:/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /src maven:3.9-eclipse-temurin-25 mvn -B verify
```

The build fails if line or branch coverage drops below 90%. The report is in `target/site/jacoco`.

### End-to-end

Needs Node 22, Java 25, Maven and a Postgres database named `tickets_e2e` (user and password `postgres`):

```bash
docker run -d --name tickets-e2e -e POSTGRES_DB=tickets_e2e -e POSTGRES_PASSWORD=postgres -p 5432:5432 postgres:17-alpine
npm ci
npx playwright install chromium
npm run test:e2e
```

`npm run test:e2e` boots the app, runs the Newman API checks (`e2e/api.postman_collection.json`) and stops
if any fail, then runs the Playwright suite (`e2e/tests`). `npm run test:api` runs only the API checks
against an app that's already running. Stop any app you already have on port 8080 first. The suite starts its own,
with the SLA check running every second so breach tests don't wait a minute. Every test empties the
`ticket` table, so don't point it at a database you care about.

### Security scanning

CI runs CodeQL and the OWASP dependency check, which fails on any dependency at CVSS 7 or higher.
Run it locally with an [NVD API key](https://nvd.nist.gov/developers/request-an-api-key) in `NVD_API_KEY`:
`mvn dependency-check:check`. Findings that don't apply go in `dependency-check-suppressions.xml` with the
reason, reviewer and date.

## Deploy locally (kind)

[`k8s/`](k8s) runs the service on a one-node Kubernetes cluster on your machine, with its own PostgreSQL. You need Docker, [kind](https://kind.sigs.k8s.io/) and kubectl.

```bash
kind create cluster --config k8s/kind-config.yaml
docker build -t ticket-queue-service:local .
kind load docker-image ticket-queue-service:local --name ticket-queue
kubectl apply -f k8s/postgres.yaml -f k8s/app.yaml
kubectl rollout status deployment/ticket-queue --timeout=300s
curl http://localhost:8080/actuator/health
```

The app is then on http://localhost:8080 (the pages are at `/app/tickets`). `kind delete cluster --name ticket-queue` removes everything.

- **`k8s/kind-config.yaml`** publishes the node's port 30080 to `localhost:8080`, where the app's NodePort service listens.
- **`k8s/app.yaml`** runs the image kind loaded (`imagePullPolicy: Never`), reads database credentials from a Secret, and uses `/actuator/health` for startup, readiness and liveness probes. The startup probe allows three minutes, so the app can wait for the database instead of failing.
- **`k8s/postgres.yaml`** is local-only. Its data is in an `emptyDir` and disappears with the pod, and its password is a throwaway. Production uses RDS (below).

The `kind` CI job does exactly these steps on every push and smoke-tests the API through the NodePort.

## Deploy to ECS

Setup, once:

1. Push this folder to the `main` branch of a GitHub repo.
2. Find the repo's IDs at `https://api.github.com/repos/OWNER/REPO` (`owner.id` and `id`; for a private repo, use `gh api repos/OWNER/REPO`).
3. In the AWS console, create a CloudFormation stack named `ticket-queue-service` from `deploy/aws-setup.yml`.
   Set GitHubRepo to `OWNER@OWNER-ID/REPO@REPO-ID`, for example `octo-org@123456/octo-repo@456789`.
   GitHub uses this format for repos created after July 15, 2026.
4. In the GitHub repo's Settings → Secrets and variables → Actions → Variables, add `AWS_ROLE_ARN`
   (the stack's `DEPLOYROLE` output) and `AWS_REGION`.

Then run the **Deploy** workflow from the Actions tab. It finishes when the task is healthy.
Run **Teardown** to stop paying for the task. Deleting the stack removes everything else.

Postgres runs inside the task, so its data is lost whenever the task stops. The API has no login, so it accepts no traffic from the internet.

## License

MIT. See [LICENSE](LICENSE).
