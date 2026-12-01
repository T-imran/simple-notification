# CI/CD on Azure (Azure DevOps Pipelines)

`azure-pipelines.yml` has four stages:

| Stage | When | What |
|---|---|---|
| Build | every push / PR | installs JDK 25, `./mvnw verify` (embedded PostgreSQL + GreenMail, no external services), publishes JUnit results and the jar |
| Image | push on `main`/`develop` | `docker build` and push to Azure Container Registry, tags `<BuildId>` and `latest` |
| DeployDev | `develop` / `main` | `az containerapp update --image <acr>/global-notificaiton-service:<BuildId>` |
| DeployProd | `main`, after DeployDev | same, against `notification-service-prod`; put an **Approval** check on the `notification-prod` environment |

## One-time Azure setup
1. **ACR**: `az acr create -n <registry> -g <rg> --sku Basic`
2. **PostgreSQL**: Azure Database for PostgreSQL Flexible Server (v16/17), create database `notification`.
3. **Container Apps**: create `notification-service-dev` / `notification-service-prod` (target port `8080`, min replicas 1). Give the app `AcrPull` on the registry.
4. **Environment variables** on each Container App (use Container App *secrets* for passwords):

   | Variable | Example |
   |---|---|
   | `DB_URL` | `jdbc:postgresql://<server>.postgres.database.azure.com:5432/notification?sslmode=require` |
   | `DB_USERNAME` / `DB_PASSWORD` | secret |
   | `MAIL_HOST` / `MAIL_PORT` | `smtp.office365.com` / `587` (until you have the relay: a Mailpit container app, host `mailpit`, port `1025`) |
   | `MAIL_USERNAME` / `MAIL_PASSWORD` | secret |
   | `MAIL_SMTP_AUTH` / `MAIL_STARTTLS` | `true` / `true` |
   | `MAIL_FROM` | `no-reply@yourdomain.com` |
   | `BATCH_GRID_SIZE` / `BATCH_CHUNK_SIZE` | `4` / `50` |

5. **Azure DevOps**: create the Docker-registry and Azure Resource Manager service connections, the two environments (`notification-dev`, `notification-prod`), and edit the variables at the top of `azure-pipelines.yml` (`acrServiceConnection`, `azureServiceConnection`, `acrLoginServer`, `containerAppResourceGroup`).

Probes for the Container App: liveness `/actuator/health/liveness`, readiness `/actuator/health/readiness` (port 8080).

> The service has **no authentication**. Keep ingress *internal* (VNet) or put API Management / an IP restriction in front until security is added.
