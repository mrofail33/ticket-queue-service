# ticket-queue-service

Support ticket API with SLA tracking. Spring Boot 4.2, Java 25, Postgres.

| Endpoint | Does |
| --- | --- |
| `POST /tickets` | Create: `{"subject", "body", "priority"}` |
| `GET /tickets?status=&priority=` | List, soonest due first. Both filters are optional |
| `PATCH /tickets/{id}` | Change status: `{"status"}`. Only `OPEN` → `IN_PROGRESS` → `RESOLVED` |
| `GET /tickets/sla-breaches` | Every ticket that missed its SLA, including ones resolved late |

Tickets are due 4 h (P1), 8 h (P2), 24 h (P3) or 72 h (P4) after creation. A job checks for breaches every minute.

## Test

With Java 25, Maven and Docker: `mvn -B verify`. With only Docker, in PowerShell:

```powershell
docker run --rm -v "${PWD}:/src" -v maven-cache:/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /src maven:3.9-eclipse-temurin-25 mvn -B verify
```

The build fails if line or branch coverage drops below 90%. The report is in `target/site/jacoco`.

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
